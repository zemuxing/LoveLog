package com.lovelog.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.toLocalDateTime
import java.time.YearMonth

/** 按月聚合的亲密记录，用于记录页月卡和趋势页。 */
data class MonthSummary(
    val yearMonth: YearMonth,
    val records: List<SexRecord>,
    val totalDuration: Long,
    val averageDuration: Long,
    val longestDuration: Long
) {
    val count: Int get() = records.size
    val month: Int get() = yearMonth.monthValue
    val year: Int get() = yearMonth.year
}

fun buildMonthSummaries(records: List<SexRecord>): List<MonthSummary> {
    return records
        .groupBy {
            val time = it.startedAt.toLocalDateTime()
            YearMonth.of(time.year, time.month)
        }
        .map { (yearMonth, list) ->
            val sorted = list.sortedByDescending { it.startedAt }
            val total = sorted.sumOf { it.durationSeconds }
            MonthSummary(
                yearMonth = yearMonth,
                records = sorted,
                totalDuration = total,
                averageDuration = if (sorted.isEmpty()) 0L else total / sorted.size,
                longestDuration = sorted.maxOfOrNull { it.durationSeconds } ?: 0L
            )
        }
        .sortedByDescending { it.yearMonth }
}

@Composable
fun protectionColor(protection: Protection): Color {
    val palette = LocalLovePalette.current
    return when (protection) {
        Protection.UNPROTECTED -> palette.methodUnprotected
        Protection.CONDOM -> palette.methodProtected
        Protection.MIXED -> palette.methodMixed
    }
}

fun protectionSoftColor(palette: LovePalette, protection: Protection): Color {
    return when (protection) {
        Protection.UNPROTECTED -> palette.methodUnprotectedSoft
        Protection.CONDOM -> palette.methodProtectedSoft
        Protection.MIXED -> palette.methodMixedSoft
    }
}
