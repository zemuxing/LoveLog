package com.lovelog.app.data

import com.lovelog.app.model.PeriodRecord
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

enum class Regularity(val label: String) {
    REGULAR("规律"),
    IRREGULAR("不规律，建议关注"),
    INSUFFICIENT("数据不足")
}

data class PeriodInfo(
    val record: PeriodRecord,
    val durationDays: Int?,
    val intervalFromPrevious: Int?
)

data class PredictedCycle(
    val start: LocalDate,
    val end: LocalDate,
    val ovulation: LocalDate,
    val fertileStart: LocalDate,
    val fertileEnd: LocalDate
) {
    fun containsPeriod(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
    fun containsFertile(date: LocalDate): Boolean = !date.isBefore(fertileStart) && !date.isAfter(fertileEnd)
}

data class CycleAnalysis(
    val sortedPeriods: List<PeriodRecord>,
    val periodInfos: List<PeriodInfo>,
    val allCycles: List<Int>,
    val recentCycles: List<Int>,
    val validCyclesUsed: List<Int>,
    val medianCycle: Int,
    val fallbackUsed: Boolean,
    val predictedPeriodDays: Int,
    val predictions: List<PredictedCycle>,
    val regularity: Regularity,
    val regularityDetail: String,
    val averageCycle: Double?,
    val averagePeriodDays: Double?,
    val overdue: Boolean
)

object CyclePredictor {
    private const val DEFAULT_CYCLE = 28
    private const val DEFAULT_PERIOD_DAYS = 5
    const val PREDICTION_COUNT = 1
    private const val LUTEAL_PHASE_DAYS = 14L

    fun analyze(records: List<PeriodRecord>, today: LocalDate): CycleAnalysis {
        val sorted = records.sortedWith(compareBy<PeriodRecord> { it.startDate }.thenBy { it.createdAt })
        val intervals = sorted.zipWithNext { previous, current ->
            ChronoUnit.DAYS.between(previous.startDate, current.startDate).toInt()
        }
        val recent = intervals.takeLast(6)
        val valid = recent.filter { it in 15..60 }
        val fallback = valid.isEmpty()
        // 只预测下一次：用最近完整周期的加权平均，越近的周期权重越高；
        // 没有可参考的完整周期时才回退到 28 天。
        val medianCycle = if (fallback) DEFAULT_CYCLE else weightedAverageRounded(valid)

        val completedDurations = sorted.filter { it.endDate != null }.takeLast(6).mapNotNull { p ->
            p.endDate?.let { ChronoUnit.DAYS.between(p.startDate, it).toInt() + 1 }
        }
        val predictedDays = if (completedDurations.isEmpty()) DEFAULT_PERIOD_DAYS
        else weightedAverageRounded(completedDurations).coerceIn(1, 10)

        val predictions = if (sorted.isEmpty()) emptyList() else {
            val anchor = sorted.last().startDate
            (1..PREDICTION_COUNT).map { k ->
                val start = anchor.plusDays(medianCycle.toLong() * k)
                // 黄体期约 14 天，因此排卵日由预计下次经期倒推，而不是固定周期日。
                val ovulation = start.minusDays(LUTEAL_PHASE_DAYS)
                PredictedCycle(
                    start = start,
                    end = start.plusDays((predictedDays - 1).toLong()),
                    ovulation = ovulation,
                    fertileStart = ovulation.minusDays(5),
                    fertileEnd = ovulation.plusDays(1)
                )
            }
        }

        val regularity: Regularity
        val detail: String
        when {
            intervals.size < 3 -> {
                regularity = Regularity.INSUFFICIENT
                detail = "至少需要 3 个完整周期才能判断（目前 ${intervals.size} 个）"
            }
            recent.all { it in 21..35 } && (recent.max() - recent.min()) <= 7 -> {
                regularity = Regularity.REGULAR
                detail = "最近 ${recent.size} 个周期为 ${recent.min()}–${recent.max()} 天，波动 ${recent.max() - recent.min()} 天"
            }
            else -> {
                regularity = Regularity.IRREGULAR
                val outside = recent.filter { it !in 21..35 }
                detail = if (outside.isNotEmpty()) {
                    "最近 ${recent.size} 个周期中有 ${outside.size} 个不在 21–35 天范围内（${recent.min()}–${recent.max()} 天）"
                } else {
                    "最近 ${recent.size} 个周期最长与最短相差 ${recent.max() - recent.min()} 天，超过 7 天"
                }
            }
        }

        val infos = sorted.mapIndexed { index, record ->
            val duration = record.endDate?.let { ChronoUnit.DAYS.between(record.startDate, it).toInt() + 1 }
            val previousDiff = if (index == 0) null else ChronoUnit.DAYS.between(sorted[index - 1].startDate, record.startDate).toInt()
            PeriodInfo(record, duration, previousDiff)
        }
        val recentCompleted = sorted.filter { it.endDate != null }.takeLast(6)
        val averagePeriod = if (recentCompleted.isEmpty()) null else recentCompleted.mapNotNull {
            it.endDate?.let { end -> ChronoUnit.DAYS.between(it.startDate, end).toInt() + 1 }
        }.average()

        return CycleAnalysis(
            sortedPeriods = sorted,
            periodInfos = infos,
            allCycles = intervals,
            recentCycles = recent,
            validCyclesUsed = valid,
            medianCycle = medianCycle,
            fallbackUsed = fallback,
            predictedPeriodDays = predictedDays,
            predictions = predictions,
            regularity = regularity,
            regularityDetail = detail,
            averageCycle = if (recent.isEmpty()) null else recent.average(),
            averagePeriodDays = averagePeriod,
            overdue = predictions.firstOrNull()?.start?.isBefore(today) == true
        )
    }

    private fun weightedAverageRounded(values: List<Int>): Int {
        if (values.isEmpty()) return 0
        var weighted = 0.0
        var totalWeight = 0.0
        values.forEachIndexed { index, value ->
            val weight = (index + 1).toDouble()
            weighted += value * weight
            totalWeight += weight
        }
        return (weighted / totalWeight).roundToInt()
    }

    fun rangesOverlap(startA: LocalDate, endA: LocalDate?, startB: LocalDate, endB: LocalDate?): Boolean {
        val aEnd = endA ?: LocalDate.MAX
        val bEnd = endB ?: LocalDate.MAX
        return !aEnd.isBefore(startB) && !bEnd.isBefore(startA)
    }
}
