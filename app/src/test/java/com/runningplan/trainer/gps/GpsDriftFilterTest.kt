package com.runningplan.trainer.gps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GpsDriftFilter 六条规则的 JVM 单元测试。
 * 纯 Kotlin 逻辑，不依赖 Android SDK，可在有 SDK 的环境用 ./gradlew test 运行。
 */
class GpsDriftFilterTest {

    private val filter = GpsDriftFilter()

    private fun pt(
        lat: Double = 0.0,
        lng: Double = 0.0,
        accuracy: Float = 8f,
        speed: Float = 4f,
        timeMs: Long = 0L
    ): GpsPoint = GpsPoint(lat, lng, accuracy, speed, timeMs)

    /** 沿正北方向偏移 meters 米（近似，仅用于测试构造）。 */
    private fun northOf(meters: Double, timeMs: Long = 1_000L): GpsPoint =
        pt(lat = Math.toDegrees(meters / 6_371_008.8), timeMs = timeMs)

    private fun assertRejected(result: FilterResult, expected: RejectReason) {
        assertTrue("期望被拒绝，实际为 $result", result is FilterResult.Rejected)
        assertEquals(expected, (result as FilterResult.Rejected).reason)
    }

    /** 规则 1：accuracy > 30m 直接丢弃（即使尚无比较基准）。 */
    @Test
    fun rule1_accuracyTooLow() {
        val result = filter.filter(pt(accuracy = 35f), null)
        assertRejected(result, RejectReason.ACCURACY_TOO_LOW)
    }

    /** 规则 2：系统速度 > 6m/s 直接丢弃。 */
    @Test
    fun rule2_systemSpeedTooHigh() {
        val result = filter.filter(pt(speed = 7f), null)
        assertRejected(result, RejectReason.IMPLAUSIBLE_SPEED)
    }

    /** 规则 3：首点没有比较基准时始终接受。 */
    @Test
    fun rule3_firstPointAccepted() {
        val result = filter.filter(pt(timeMs = 1_000L), null)
        assertTrue(result is FilterResult.Accepted)
    }

    /** 规则 4：时间戳间隔必须 >= 500ms，否则丢弃。 */
    @Test
    fun rule4_timeDeltaTooShort() {
        val last = pt(timeMs = 1_000L)
        val candidate = northOf(meters = 5.0, timeMs = 1_200L) // 仅 200ms
        assertRejected(filter.filter(candidate, last), RejectReason.TIME_OUT_OF_ORDER)
    }

    /** 规则 5：与上一个接受点距离 > 100m 视为跳点丢弃。 */
    @Test
    fun rule5_jumpTooFar() {
        val last = pt(timeMs = 0L)
        val candidate = northOf(meters = 200.0, timeMs = 5_000L)
        assertRejected(filter.filter(candidate, last), RejectReason.JUMP_TOO_FAR)
    }

    /** 规则 6：位移/时间推算速度 > 6m/s 丢弃（系统速度仍为合法值 4m/s）。 */
    @Test
    fun rule6_derivedSpeedTooHigh() {
        val last = pt(timeMs = 0L)
        val candidate = northOf(meters = 80.0, timeMs = 1_000L) // 80m < 100m，但 80m/s > 6m/s
        assertRejected(filter.filter(candidate, last), RejectReason.IMPLAUSIBLE_SPEED)
    }

    /** 正常点：所有规则均通过时被接受。 */
    @Test
    fun normalPointAccepted() {
        val last = pt(timeMs = 0L)
        val candidate = northOf(meters = 5.0, timeMs = 1_000L) // 5m/s
        val result = filter.filter(candidate, last)
        assertTrue(result is FilterResult.Accepted)
        assertEquals(candidate, (result as FilterResult.Accepted).point)
    }
}
