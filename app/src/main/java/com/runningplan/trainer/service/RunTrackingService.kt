package com.runningplan.trainer.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.pm.ServiceInfo
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.runningplan.trainer.R
import com.runningplan.trainer.RunSessionData
import com.runningplan.trainer.data.RunDatabase
import com.runningplan.trainer.gps.DistanceCalculator
import com.runningplan.trainer.gps.FilterResult
import com.runningplan.trainer.gps.GpsDriftFilter
import com.runningplan.trainer.gps.GpsPoint
import com.runningplan.trainer.LiveRunState
import com.runningplan.trainer.repo.RunRepository
import com.runningplan.trainer.state.RunState
import com.runningplan.trainer.state.RunStateMachine
import com.runningplan.trainer.ui.MainActivity
import com.runningplan.trainer.util.FormatUtils

/**
 * 轨迹记录前台服务。
 *
 * 关键点：
 *   1. 定位更新注册在服务中，并以 startForeground + 常驻通知运行，避免后台被系统杀死；
 *   2. 使用 FusedLocationProviderClient 的高精度模式，1s 间隔、0.5s 最快间隔；
 *   3. 每个定位点先过 [GpsDriftFilter]，只有接受的点才参与分段距离累加；
 *   4. 暂停时移除定位更新并清空锚点，避免暂停期间的位移被计入；
 *   5. 结束时计算配速、写入 SQLite，并停止前台服务。
 */
class RunTrackingService : Service() {

    companion object {
        const val ACTION_START = "com.runningplan.trainer.action.START"
        const val ACTION_PAUSE = "com.runningplan.trainer.action.PAUSE"
        const val ACTION_RESUME = "com.runningplan.trainer.action.RESUME"
        const val ACTION_STOP = "com.runningplan.trainer.action.STOP"

        private const val CHANNEL_ID = "running_tracking"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "RunTrackingService"
    }

    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var locationRequest: LocationRequest

    private val stateMachine = RunStateMachine()
    private val driftFilter = GpsDriftFilter()

    private var lastAcceptedPoint: GpsPoint? = null
    private var totalDistanceMeters: Double = 0.0
    private var acceptedPointCount: Int = 0
    private var lastRejectReason: String = ""

    private val mainHandler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (stateMachine.currentState == RunState.RECORDING) {
                publish()
                mainHandler.postDelayed(this, 1_000L)
            }
        }
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (location in result.locations) handleLocation(location)
        }
    }

    /** 本地绑定（保留扩展口：后续可在 Activity 中直接读取服务内部状态）。 */
    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): RunTrackingService = this@RunTrackingService
    }

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L)
            .setMinUpdateIntervalMillis(500L)
            .setWaitForAccurateLocation(false)
            .build()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTracking()
            ACTION_PAUSE -> pauseTracking()
            ACTION_RESUME -> resumeTracking()
            ACTION_STOP -> stopTracking()
            else -> Log.w(TAG, "onStartCommand: 未识别的 action=${intent?.action}")
        }
        // 被系统回收后按原策略重启；由于状态机在进程内，重启后需重新 START。
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        mainHandler.removeCallbacks(tickRunnable)
        try {
            fusedClient.removeLocationUpdates(locationCallback)
        } catch (_: SecurityException) {
            // 权限被动态撤销时忽略，服务即将销毁。
        }
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun startTracking() {
        if (stateMachine.currentState == RunState.RECORDING || stateMachine.currentState == RunState.PAUSED) return

        stateMachine.start()
        totalDistanceMeters = 0.0
        acceptedPointCount = 0
        lastAcceptedPoint = null
        lastRejectReason = ""

        // Android 29+ 需显式指定前台服务类型，与 Manifest 中的 location 声明保持一致。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }

        fusedClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
        mainHandler.post(tickRunnable)
        publish()
    }

    @SuppressLint("MissingPermission")
    private fun pauseTracking() {
        if (stateMachine.currentState != RunState.RECORDING) return
        stateMachine.pause()
        fusedClient.removeLocationUpdates(locationCallback)
        mainHandler.removeCallbacks(tickRunnable)
        // 暂停后清空锚点：继续后的第一个点只作为新基准，不跨越暂停累计距离。
        lastAcceptedPoint = null
        publish()
    }

    @SuppressLint("MissingPermission")
    private fun resumeTracking() {
        if (stateMachine.currentState != RunState.PAUSED) return
        stateMachine.resume()
        fusedClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
        mainHandler.post(tickRunnable)
        publish()
    }

    @SuppressLint("MissingPermission")
    private fun stopTracking() {
        if (stateMachine.currentState != RunState.RECORDING && stateMachine.currentState != RunState.PAUSED) {
            stopSelf()
            return
        }

        val elapsedMs = stateMachine.stop()
        fusedClient.removeLocationUpdates(locationCallback)
        mainHandler.removeCallbacks(tickRunnable)

        val distanceKm = totalDistanceMeters / 1_000.0
        val avgPaceSecPerKm = if (distanceKm > 0.0) (elapsedMs / 60_000.0) / distanceKm else 0.0
        val session = RunSessionData(
            startTimeMs = System.currentTimeMillis() - elapsedMs,
            durationMs = elapsedMs,
            distanceMeters = totalDistanceMeters,
            avgPaceSecPerKm = avgPaceSecPerKm,
            pointCount = acceptedPointCount
        )
        RunDatabase.getInstance(applicationContext).insert(session)

        RunRepository.post(
            LiveRunState(
                isRecording = false,
                isPaused = false,
                elapsedMs = elapsedMs,
                distanceMeters = totalDistanceMeters,
                paceSecPerKm = avgPaceSecPerKm,
                pointCount = acceptedPointCount
            )
        )

        stopForeground(Service.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** 处理单个定位点：过滤 -> 分段累加 -> 发布状态。 */
    private fun handleLocation(location: Location) {
        if (stateMachine.currentState != RunState.RECORDING) return

        val timestampMs = if (location.time > 0L) location.time else System.currentTimeMillis()
        val point = GpsPoint(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = location.accuracy,
            speedMetersPerSecond = location.speed,
            timestampMs = timestampMs,
            altitudeMeters = location.altitude
        )

        when (val result = driftFilter.filter(point, lastAcceptedPoint)) {
            is FilterResult.Accepted -> {
                val previous = lastAcceptedPoint
                if (previous != null) {
                    totalDistanceMeters += DistanceCalculator.haversineMeters(previous, point)
                }
                lastAcceptedPoint = point
                acceptedPointCount++
                lastRejectReason = ""
            }
            is FilterResult.Rejected -> {
                lastRejectReason = result.reason.name
                Log.d(TAG, "丢弃定位点：${result.reason}")
            }
        }
        publish()
    }

    /** 发布实时状态并刷新常驻通知。 */
    private fun publish() {
        val elapsedMs = stateMachine.elapsedMs()
        val distanceKm = totalDistanceMeters / 1_000.0
        val pace = if (distanceKm > 0.0) (elapsedMs / 60_000.0) / distanceKm else 0.0

        RunRepository.post(
            LiveRunState(
                isRecording = stateMachine.currentState == RunState.RECORDING,
                isPaused = stateMachine.currentState == RunState.PAUSED,
                elapsedMs = elapsedMs,
                distanceMeters = totalDistanceMeters,
                paceSecPerKm = pace,
                pointCount = acceptedPointCount,
                lastRejectReason = lastRejectReason
            )
        )

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "跑步记录",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "后台跑步轨迹记录与实时配速" }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val paused = stateMachine.currentState == RunState.PAUSED
        val distanceKm = totalDistanceMeters / 1_000.0
        val content = "距离 %.2f km · 用时 %s".format(distanceKm, FormatUtils.formatDuration(stateMachine.elapsedMs()))

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_run)
            .setContentTitle(if (paused) "跑步已暂停" else "正在记录跑步")
            .setContentText(content)
            .setContentIntent(openMainActivityPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)

        if (paused) {
            builder.addAction(0, "继续", actionPendingIntent(ACTION_RESUME, 2))
        } else {
            builder.addAction(0, "暂停", actionPendingIntent(ACTION_PAUSE, 1))
        }
        builder.addAction(0, "结束", actionPendingIntent(ACTION_STOP, 3))
        return builder.build()
    }

    private fun openMainActivityPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, RunTrackingService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
