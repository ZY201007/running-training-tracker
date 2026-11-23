package com.runningplan.trainer.plan

import com.runningplan.trainer.PlanGoal
import com.runningplan.trainer.SessionType
import com.runningplan.trainer.TrainingSession
import com.runningplan.trainer.WeekPlan
import kotlin.math.round

/**
 * 递进式训练计划生成器（算法模块）。
 *
 * 设计思路：
 *   1. 长距离按「逐步逼近目标」的方式递进：每周补上与目标差距的 12%，
 *      因此越接近比赛周，长距离越接近目标距离；
 *   2. 每 4 周插入一个减量周（cutback week），长距离回落到 80%，
 *      用于恢复并降低受伤风险（最后一周不减量，保持比赛状态）；
 *   3. 每周结构固定为：若干轻松跑 + 1 次节奏跑 + 1 次长距离 + 1 条休息说明；
 *   4. 轻松跑约为长距离的 70%，节奏跑约为长距离的 50%，保证总量随长距离同步递进。
 *
 * 输入输出均为 DataContract 中约定的 DTO，方便算法队友独立替换实现。
 */
object TrainingPlanGenerator {

    /** 每周向目标逼近的比例。 */
    private const val APPROACH_RATIO = 0.12

    /** 减量周的长距离系数。 */
    private const val CUTBACK_RATIO = 0.8

    fun generate(goal: PlanGoal): List<WeekPlan> {
        val weeks = goal.weeksToRace.coerceIn(1, 52)
        val runsPerWeek = goal.runsPerWeek.coerceIn(3, 6)
        val target = goal.targetDistanceKm.coerceAtLeast(1.0)
        val startLong = goal.currentLongRunKm.coerceIn(1.0, target)

        val easyCount = runsPerWeek - 2 // 剩下两次给节奏跑和长距离
        val result = mutableListOf<WeekPlan>()
        var longRun = startLong

        for (week in 1..weeks) {
            val isCutback = week % 4 == 0 && week < weeks

            // 非减量周让长距离逼近目标；减量周保持上一周水平，仅展示时打折。
            if (!isCutback) {
                longRun += (target - longRun) * APPROACH_RATIO
                if (longRun > target) longRun = target
            }
            val weekLongRun = if (isCutback) longRun * CUTBACK_RATIO else longRun

            val sessions = mutableListOf<TrainingSession>()
            repeat(easyCount) {
                sessions += TrainingSession(
                    type = SessionType.EASY,
                    distanceKm = round1(weekLongRun * 0.7),
                    note = "轻松跑，保持可交谈强度"
                )
            }
            sessions += TrainingSession(
                type = SessionType.TEMPO,
                distanceKm = round1(weekLongRun * 0.5),
                note = "节奏跑，舒适吃力的匀速"
            )
            sessions += TrainingSession(
                type = SessionType.LONG,
                distanceKm = round1(weekLongRun),
                note = if (isCutback) "减量周长距离，注意恢复" else "周末完成，逐步接近目标距离"
            )
            sessions += TrainingSession(
                type = SessionType.REST,
                distanceKm = 0.0,
                note = "至少安排一天完全休息或交叉训练"
            )

            val label = buildString {
                append("第 ").append(week).append(" 周")
                if (isCutback) append("（减量周）")
                if (week == weeks) append("（比赛周）")
            }

            result += WeekPlan(
                weekIndex = week,
                weekLabel = label,
                totalKm = round1(sessions.sumOf { it.distanceKm }),
                sessions = sessions
            )
        }
        return result
    }

    private fun round1(value: Double): Double = round(value * 10) / 10.0
}
