package com.runningplan.trainer.repo

import com.runningplan.trainer.LiveRunState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 前台服务与 UI 之间的实时状态总线（进程内单例）。
 *
 * 选择 StateFlow 而不是已废弃的 LocalBroadcastManager：
 *   - 服务与 Activity 生命周期解耦，新页面进入即可拿到最新状态；
 *   - UI 用 repeatOnLifecycle 收集，不会在后台浪费资源。
 * 数据格式遵循 DataContract 中约定的 [LiveRunState]。
 */
object RunRepository {

    private val _live = MutableStateFlow(LiveRunState())

    /** 对外暴露只读的实时跑步状态。 */
    val live: StateFlow<LiveRunState> = _live.asStateFlow()

    /** 由前台服务调用，发布最新状态。 */
    fun post(state: LiveRunState) {
        _live.value = state
    }

    /** 结束记录后由服务调用，保留最终快照供 UI 显示。 */
    fun clear() {
        _live.value = LiveRunState()
    }
}
