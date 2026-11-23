package com.runningplan.trainer.state

/**
 * 一次跑步的生命周期状态机。
 * 核心约束：暂停期间的时长不计入有效运动时间，配速只基于有效时间计算。
 *
 * 状态流转：IDLE -> RECORDING <-> PAUSED -> FINISHED -> (reset) -> IDLE
 */
enum class RunState { IDLE, RECORDING, PAUSED, FINISHED }

class RunStateMachine {

    private var state: RunState = RunState.IDLE
    private var accumulatedMs: Long = 0L      // 已累计的有效时长（不含暂停）
    private var lastResumeMs: Long = 0L       // 最近一次进入 RECORDING 的时刻
    private var startMs: Long = 0L            // 本次开始时刻
    private val pausedPeriods = mutableListOf<Pair<Long, Long>>()

    val currentState: RunState get() = state

    /** 开始一次新的跑步。 */
    fun start(nowMs: Long = System.currentTimeMillis()) {
        check(state == RunState.IDLE || state == RunState.FINISHED) {
            "只能在 IDLE 或 FINISHED 状态下 start，当前为 $state"
        }
        state = RunState.RECORDING
        startMs = nowMs
        lastResumeMs = nowMs
        accumulatedMs = 0L
        pausedPeriods.clear()
    }

    /** 暂停：把本段有效时长结算进累计值，并记录暂停区间。 */
    fun pause(nowMs: Long = System.currentTimeMillis()) {
        check(state == RunState.RECORDING) { "只能在 RECORDING 状态下 pause，当前为 $state" }
        accumulatedMs += (nowMs - lastResumeMs).coerceAtLeast(0L)
        pausedPeriods += lastResumeMs to nowMs
        state = RunState.PAUSED
    }

    /** 继续：重置本段起点，暂停区间不计入后续时长。 */
    fun resume(nowMs: Long = System.currentTimeMillis()) {
        check(state == RunState.PAUSED) { "只能在 PAUSED 状态下 resume，当前为 $state" }
        lastResumeMs = nowMs
        state = RunState.RECORDING
    }

    /** 结束：结算最后一段有效时长并返回总有效时长。 */
    fun stop(nowMs: Long = System.currentTimeMillis()): Long {
        check(state == RunState.RECORDING || state == RunState.PAUSED) {
            "只能在 RECORDING 或 PAUSED 状态下 stop，当前为 $state"
        }
        if (state == RunState.RECORDING) {
            accumulatedMs += (nowMs - lastResumeMs).coerceAtLeast(0L)
        }
        state = RunState.FINISHED
        return elapsedMs(nowMs)
    }

    /** 当前有效时长；若正在记录，补上自最近恢复以来的时间。 */
    fun elapsedMs(nowMs: Long = System.currentTimeMillis()): Long {
        val running = if (state == RunState.RECORDING) (nowMs - lastResumeMs).coerceAtLeast(0L) else 0L
        return accumulatedMs + running
    }

    /** 本次开始时刻（用于推算记录写入时的 startTimeMs）。 */
    fun startedAtMs(): Long = startMs

    /** 已记录的暂停区间，便于调试与统计。 */
    fun pausedPeriods(): List<Pair<Long, Long>> = pausedPeriods.toList()

    /** 重置为初始状态，便于复用同一个状态机实例（测试用）。 */
    fun reset() {
        state = RunState.IDLE
        accumulatedMs = 0L
        lastResumeMs = 0L
        startMs = 0L
        pausedPeriods.clear()
    }
}
