package com.lovelog.app.data

import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.startOfDayMillis
import com.lovelog.app.model.toLocalDate
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

enum class TrendRange(val label: String) {
    WEEKS_8("近 8 周"),
    MONTHS_12("近 12 个月"),
    ALL("全部")
}

data class TrendBucket(
    val label: String,
    val fullLabel: String,
    val count: Int,
    val totalDurationSeconds: Long
)

data class ChartEntry(val label: String, val value: Int)

data class SexStatistics(
    val totalCount: Int,
    val totalDurationSeconds: Long,
    val averageDurationSeconds: Long,
    val thisMonthCount: Int,
    val lastMonthCount: Int,
    val condomRatePercent: Int,
    val buckets: List<TrendBucket>,
    val protectionCounts: Map<Protection, Int>,
    val weekdayCounts: List<Int>, // Monday .. Sunday
    val daypartCounts: List<Int> // 深夜 0-5, 早晨 6-11, 下午 12-17, 夜晚 18-23
) {
    val thisMonthDelta: Int get() = thisMonthCount - lastMonthCount
}

object SexStatisticsCalculator {
    val weekdayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    val daypartLabels = listOf("深夜 0–5", "早晨 6–11", "下午 12–17", "夜晚 18–23")

    fun compute(records: List<SexRecord>, range: TrendRange, today: LocalDate): SexStatistics {
        val sorted = records.sortedBy { it.startedAt }
        val totalCount = sorted.size
        val totalDuration = sorted.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        val average = if (totalCount == 0) 0L else totalDuration / totalCount
        val thisMonth = YearMonth.from(today)
        val lastMonth = thisMonth.minusMonths(1)
        val thisMonthCount = sorted.count { YearMonth.from(it.startedAt.toLocalDate()) == thisMonth }
        val lastMonthCount = sorted.count { YearMonth.from(it.startedAt.toLocalDate()) == lastMonth }
        val condomCount = sorted.count { it.protection == Protection.CONDOM }
        val condomRate = if (totalCount == 0) 0 else (condomCount * 100.0 / totalCount).roundToInt()
        val protectionCounts = Protection.values().associateWith { p -> sorted.count { it.protection == p } }
        val weekdayCounts = MutableList(7) { 0 }
        val daypartCounts = MutableList(4) { 0 }
        sorted.forEach { record ->
            val dateTime = record.startedAt.toLocalDate().let { _ ->
                java.time.Instant.ofEpochMilli(record.startedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()
            }
            weekdayCounts[dateTime.dayOfWeek.value - 1]++
            val part = when (dateTime.hour) {
                in 0..5 -> 0
                in 6..11 -> 1
                in 12..17 -> 2
                else -> 3
            }
            daypartCounts[part]++
        }
        val buckets = buildBuckets(sorted, range, today)
        return SexStatistics(
            totalCount = totalCount,
            totalDurationSeconds = totalDuration,
            averageDurationSeconds = average,
            thisMonthCount = thisMonthCount,
            lastMonthCount = lastMonthCount,
            condomRatePercent = condomRate,
            buckets = buckets,
            protectionCounts = protectionCounts,
            weekdayCounts = weekdayCounts,
            daypartCounts = daypartCounts
        )
    }

    private fun buildBuckets(records: List<SexRecord>, range: TrendRange, today: LocalDate): List<TrendBucket> {
        if (records.isEmpty()) return emptyList()
        return when (range) {
            TrendRange.WEEKS_8 -> {
                val thisWeekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                (7 downTo 0).map { weeksAgo ->
                    val start = thisWeekStart.minusWeeks(weeksAgo.toLong())
                    val end = start.plusDays(6)
                    val inRange = records.filter {
                        val d = it.startedAt.toLocalDate()
                        !d.isBefore(start) && !d.isAfter(end)
                    }
                    TrendBucket(
                        label = "${start.monthValue}/${start.dayOfMonth}",
                        fullLabel = "${start.monthValue}月${start.dayOfMonth}日–${end.monthValue}月${end.dayOfMonth}日",
                        count = inRange.size,
                        totalDurationSeconds = inRange.sumOf { it.durationSeconds.coerceAtLeast(0L) }
                    )
                }
            }
            TrendRange.MONTHS_12 -> {
                val current = YearMonth.from(today)
                (11 downTo 0).map { offset ->
                    monthBucket(records, current.minusMonths(offset.toLong()), multiYear = false)
                }
            }
            TrendRange.ALL -> {
                val first = YearMonth.from(records.minOf { it.startedAt.toLocalDate() })
                val last = YearMonth.from(records.maxOf { it.startedAt.toLocalDate() }).let { maxOf(it, YearMonth.from(today)) }
                val months = mutableListOf<YearMonth>()
                var cursor = first
                while (!cursor.isAfter(last)) {
                    months += cursor
                    cursor = cursor.plusMonths(1)
                }
                val multiYear = first.year != last.year
                months.map { monthBucket(records, it, multiYear) }
            }
        }
    }

    private fun monthBucket(records: List<SexRecord>, month: YearMonth, multiYear: Boolean): TrendBucket {
        val start = month.atDay(1)
        val end = month.atEndOfMonth()
        val inRange = records.filter {
            val d = it.startedAt.toLocalDate()
            !d.isBefore(start) && !d.isAfter(end)
        }
        val label = if (multiYear) {
            String.format(java.util.Locale.US, "%02d/%d", month.year % 100, month.monthValue)
        } else "${month.monthValue}月"
        return TrendBucket(
            label = label,
            fullLabel = "${month.year}年${month.monthValue}月",
            count = inRange.size,
            totalDurationSeconds = inRange.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        )
    }
}
