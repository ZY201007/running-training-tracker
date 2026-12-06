package com.runningplan.trainer.gps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Haversine 距离计算的 JVM 单元测试。 */
class DistanceCalculatorTest {

    private fun pt(lat: Double, lng: Double): GpsPoint =
        GpsPoint(lat, lng, 8f, 4f, 0L)

    /** 赤道上经度相差 1 度 = R * pi/180 ≈ 111195.0802 m（R = 6371008.8 m）。 */
    @Test
    fun oneDegreeLongitudeAtEquator() {
        val distance = DistanceCalculator.haversineMeters(pt(0.0, 0.0), pt(0.0, 1.0))
        assertEquals(111_195.0802, distance, 0.01)
    }

    /** 纬度相差 0.001 度 ≈ 111.1949 m。 */
    @Test
    fun smallLatitudeDelta() {
        val distance = DistanceCalculator.haversineMeters(pt(0.0, 0.0), pt(0.001, 0.0))
        assertEquals(111.1949, distance, 0.01)
    }

    /** 同一个点距离为 0。 */
    @Test
    fun identicalPointsAreZero() {
        val p = pt(31.2304, 121.4737)
        assertEquals(0.0, DistanceCalculator.haversineMeters(p, p), 0.0)
    }

    /** 分段累加（折线）距离必然大于起终点直线距离。 */
    @Test
    fun segmentSumGreaterThanStraightLine() {
        val a = pt(0.0, 0.0)
        val b = pt(0.0, 0.01)
        val c = pt(0.01, 0.01)
        val segments = DistanceCalculator.haversineMeters(a, b) +
                DistanceCalculator.haversineMeters(b, c)
        val straight = DistanceCalculator.haversineMeters(a, c)
        assertTrue("分段累加 $segments 应大于直线 $straight", segments > straight)
    }
}
