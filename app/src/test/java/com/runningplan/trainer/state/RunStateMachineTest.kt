package com.runningplan.trainer.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** RunStateMachine 的 JVM 单元测试，重点验证暂停期间不计时。 */
class RunStateMachineTest {

    /** 暂停的 10 秒不计入有效时长：10s(记录) + 暂停10s + 10s(记录) = 20s。 */
    @Test
    fun pauseDoesNotCountElapsedTime() {
        val machine = RunStateMachine()
        machine.start(0L)
        assertEquals(RunState.RECORDING, machine.currentState)

        machine.pause(10_000L)
        assertEquals(RunState.PAUSED, machine.currentState)
        assertEquals(10_000L, machine.elapsedMs(10_000L))

        machine.resume(20_000L)
        assertEquals(RunState.RECORDING, machine.currentState)

        val elapsed = machine.stop(30_000L)
        assertEquals(20_000L, elapsed)
        assertEquals(20_000L, machine.elapsedMs(30_000L))
        assertEquals(listOf(0L to 10_000L), machine.pausedPeriods())
    }

    /** 未暂停时连续记录，时长为 stop - start。 */
    @Test
    fun elapsedWithoutPause() {
        val machine = RunStateMachine()
        machine.start(1_000L)
        assertEquals(5_000L, machine.stop(6_000L))
        assertEquals(RunState.FINISHED, machine.currentState)
        assertTrue(machine.pausedPeriods().isEmpty())
    }

    /** 在暂停状态下结束，不重复结算最后一段。 */
    @Test
    fun stopWhilePausedDoesNotDoubleCount() {
        val machine = RunStateMachine()
        machine.start(0L)
        machine.pause(5_000L)
        assertEquals(5_000L, machine.stop(9_000L))
    }

    /** 非法状态转换必须抛异常。 */
    @Test(expected = IllegalStateException::class)
    fun pauseBeforeStartThrows() {
        RunStateMachine().pause(0L)
    }

    /** reset 后状态机可复用。 */
    @Test
    fun resetAllowsReuse() {
        val machine = RunStateMachine()
        machine.start(0L)
        machine.stop(1_000L)
        machine.reset()
        assertEquals(RunState.IDLE, machine.currentState)

        machine.start(10_000L)
        assertEquals(10_000L, machine.startedAtMs())
        assertEquals(2_000L, machine.stop(12_000L))
    }
}
