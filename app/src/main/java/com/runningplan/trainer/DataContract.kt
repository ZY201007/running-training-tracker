package com.runningplan.trainer

/**
 * ============================================================================
 * 数据契约（Data Contract）v1.0
 * ----------------------------------------------------------------------------
 * 作用：明确「技术侧（Android 实现）」与「UI / 训练计划算法队友」之间的数据格式，
 *       双方按此文件对接，避免单位、字段含义和 null 语义产生分歧。
 *
 * 统一约定：
 *   1. 所有距离字段一律使用「米 / 公里」的 Double，字段名带 Meters / Km 后缀；
 *   2. 所有时间字段一律使用 Unix 毫秒 Long，字段名带 Ms 后缀；
 *   3. 配速使用「秒 / 公里」Double（例：330 表示 5:30/km），展示层再格式化为 m:ss；
 *   4. 所有 DTO 均为不可变 data class，跨模块传递时不修改原对象；
 *   5. 若后续需要序列化为 JSON，字段名保持与属性名一致（camelCase），不另起别名。
 *
 * 对接方向：
 *   - UI 队友  ->  技术侧：读取 [LiveRunState] 渲染实时跑步界面；
 *   - 算法队友 ->  技术侧：提供 [PlanGoal] 作为计划生成器输入；
 *   - 技术侧  ->  UI 队友：输出 [WeekPlan] 列表 与 [RunSessionData] 记录。
 * ============================================================================
 */
object DataContract {
    const val VERSION = "1.0.0"

    // JSON key 常量（若接入网络/导出 JSON 时复用，保证 key 稳定）。
    const val KEY_VERSION = "version"
    const val KEY_TARGET_DISTANCE_KM = "targetDistanceKm"
    const val KEY_WEEKS_TO_RACE = "weeksToRace"
    const val KEY_RUNS_PER_WEEK = "runsPerWeek"
    const val KEY_CURRENT_LONG_RUN_KM = "currentLongRunKm"
    const val KEY_DISTANCE_METERS = "distanceMeters"
    const val KEY_DURATION_MS = "durationMs"
    const val KEY_AVG_PACE_SEC_PER_KM = "avgPaceSecPerKm"
}

/**
 * 训练计划生成器的输入（由 UI 收集用户输入后构造，传给算法队友实现）。
 *
 * @param targetDistanceKm 目标距离（公里），例如 10.0 表示目标 10 公里。
 * @param weeksToRace      距离目标比赛的周数，范围 1..52。
 * @param runsPerWeek      每周跑步次数，范围 3..6。
 * @param currentLongRunKm 当前单次最长距离（公里），用于确定递进起点。
 */
data class PlanGoal(
    val targetDistanceKm: Double,
    val weeksToRace: Int,
    val runsPerWeek: Int,
    val currentLongRunKm: Double = 3.0
)

/** 单次训练类型。 */
enum class SessionType(val label: String) {
    EASY("轻松跑"),
    TEMPO("节奏跑"),
    LONG("长距离"),
    REST("休息")
}

/** 一周内的单次训练安排。 */
data class TrainingSession(
    val type: SessionType,
    val distanceKm: Double,
    val note: String
)

/** 一周的训练计划（递进算法输出）。 */
data class WeekPlan(
    val weekIndex: Int,
    val weekLabel: String,
    val totalKm: Double,
    val sessions: List<TrainingSession>
)

/**
 * 一次完成的跑步记录（技术侧写入 SQLite / 提供给 UI 展示的统一格式）。
 *
 * @param startTimeMs      开始时间戳（毫秒），等于结束时间减去有效时长。
 * @param durationMs       有效运动时长（毫秒），已扣除暂停时段。
 * @param distanceMeters   分段累加得到的总距离（米）。
 * @param avgPaceSecPerKm  平均配速（秒/公里），0 表示距离为 0 无法计算。
 * @param pointCount       通过过滤并被采纳的定位点数量。
 */
data class RunSessionData(
    val startTimeMs: Long,
    val durationMs: Long,
    val distanceMeters: Double,
    val avgPaceSecPerKm: Double,
    val pointCount: Int
)

/**
 * 实时跑步状态（技术侧 -> UI 队友的实时数据格式）。
 * 通过 [com.runningplan.trainer.repo.RunRepository] 以 StateFlow 发布。
 */
data class LiveRunState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val distanceMeters: Double = 0.0,
    val paceSecPerKm: Double = 0.0,
    val pointCount: Int = 0,
    val lastRejectReason: String = ""
)
