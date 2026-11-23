package com.runningplan.trainer.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 统一的展示层格式化工具，避免各页面重复实现。 */
object FormatUtils {

    /** 毫秒 -> mm:ss 或 h:mm:ss。 */
    fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    /** 秒/公里 -> m:ss/km；0 或负数表示无法计算。 */
    fun formatPace(secondsPerKm: Double): String {
        if (secondsPerKm <= 0.0 || secondsPerKm.isNaN()) return "--:--"
        val total = secondsPerKm.toLong()
        return "%d:%02d".format(total / 60L, total % 60L)
    }

    /** 毫秒时间戳 -> yyyy-MM-dd HH:mm。 */
    fun formatDateTime(timestampMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestampMs))
}
