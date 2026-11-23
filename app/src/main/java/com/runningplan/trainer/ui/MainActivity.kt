package com.runningplan.trainer.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.runningplan.trainer.databinding.ActivityMainBinding
import com.runningplan.trainer.repo.RunRepository
import com.runningplan.trainer.service.RunTrackingService
import com.runningplan.trainer.util.FormatUtils
import kotlinx.coroutines.launch

/** 主界面：实时跑步数据 + 记录控制 + 计划/历史入口。 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val fineGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
            if (fineGranted) {
                Toast.makeText(this, "定位权限已授予，可以开始记录", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "需要定位权限才能记录跑步距离", Toast.LENGTH_LONG).show()
            }
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(this, "需要通知权限才能显示后台跑步记录", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        requestRuntimePermissions()
        setupClickListeners()
        observeLiveState()
    }

    private fun setupClickListeners() {
        binding.btnStart.setOnClickListener { startRun() }
        binding.btnPause.setOnClickListener { sendAction(RunTrackingService.ACTION_PAUSE) }
        binding.btnResume.setOnClickListener { sendAction(RunTrackingService.ACTION_RESUME) }
        binding.btnStop.setOnClickListener { sendAction(RunTrackingService.ACTION_STOP) }

        binding.btnPlan.setOnClickListener { startActivity(Intent(this, PlanActivity::class.java)) }
        binding.btnHistory.setOnClickListener { startActivity(Intent(this, HistoryActivity::class.java)) }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

    /**
     * 真正开始记录前校验定位权限。
     * 服务内部 requestLocationUpdates 带 @SuppressLint(MissingPermission)，
     * 若用户拒绝权限仍启动服务会抛 SecurityException 崩溃，因此在此拦截。
     */
    private fun startRun() {
        if (!hasLocationPermission()) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            Toast.makeText(this, "请先授予定位权限，再点击开始", Toast.LENGTH_LONG).show()
            return
        }
        sendAction(RunTrackingService.ACTION_START, foreground = true)
        Toast.makeText(this, "已开始记录，请在开阔处等待 GPS 固定", Toast.LENGTH_SHORT).show()
    }

    /** 收集服务发布的实时状态，遵循 DataContract 中的 LiveRunState 格式。 */
    private fun observeLiveState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                RunRepository.live.collect { state ->
                    binding.tvDistance.text = "%.2f".format(state.distanceMeters / 1_000.0)
                    binding.tvDuration.text = FormatUtils.formatDuration(state.elapsedMs)
                    binding.tvPace.text = FormatUtils.formatPace(state.paceSecPerKm)
                    binding.tvPoints.text = state.pointCount.toString()
                    binding.tvStatus.text = when {
                        state.isPaused -> "已暂停（暂停时间不计入配速）"
                        state.isRecording -> "记录中 · GPS 漂移过滤已开启"
                        else -> "未开始"
                    }
                    binding.tvReject.text = if (state.lastRejectReason.isEmpty()) {
                        "最近过滤：无"
                    } else {
                        "最近过滤：${state.lastRejectReason}"
                    }
                    binding.btnStart.isEnabled = !state.isRecording && !state.isPaused
                    binding.btnPause.isEnabled = state.isRecording
                    binding.btnResume.isEnabled = state.isPaused
                    binding.btnStop.isEnabled = state.isRecording || state.isPaused
                }
            }
        }
    }

    private fun sendAction(action: String, foreground: Boolean = false) {
        val intent = Intent(this, RunTrackingService::class.java).setAction(action)
        if (foreground) {
            ContextCompat.startForegroundService(this, intent)
        } else {
            startService(intent)
        }
    }

    private fun requestRuntimePermissions() {
        val fineGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notificationGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notificationGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
