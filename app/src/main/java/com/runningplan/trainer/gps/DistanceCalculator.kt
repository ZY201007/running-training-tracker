package com.runningplan.trainer.gps

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 距离计算：使用 Haversine 公式计算地球表面两点间大圆距离。
 * 轨迹总距离由「相邻有效点之间的距离」逐段累加得到，而非起终点直线距离。
 */
object DistanceCalculator {

    /** 地球平均半径（米），与 WGS84 平均半径一致。 */
    private const val EARTH_RADIUS_METERS = 6_371_008.8

    fun haversineMeters(a: GpsPoint, b: GpsPoint): Double {
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLng = Math.toRadians(b.longitude - a.longitude)
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)

        val sinHalfLat = sin(dLat / 2.0)
        val sinHalfLng = sin(dLng / 2.0)
        val h = sinHalfLat * sinHalfLat + cos(lat1) * cos(lat2) * sinHalfLng * sinHalfLng

        // 浮点误差可能让 h 略微超过 1，钳制后 asin 才不会返回 NaN。
        val clampedH = h.coerceIn(0.0, 1.0)
        return 2.0 * EARTH_RADIUS_METERS * asin(sqrt(clampedH))
    }
}
