package com.lovelog.app.data

import com.lovelog.app.model.PeriodRecord
import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.SexSource
import com.lovelog.app.model.atTimeMillis
import com.lovelog.app.report.ReportContent
import com.lovelog.app.report.ReportFilter
import com.lovelog.app.report.ReportFilterRules
import com.lovelog.app.report.ReportGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class StatisticsAndReportTest {
    private val today: LocalDate = LocalDate.of(2026, 6, 30)

    private fun sex(
        id: String,
        date: String,
        hour: Int,
        minutes: Long,
        protection: Protection
    ): SexRecord {
        val start = LocalDate.parse(date).atTimeMillis(hour, 15)
        return SexRecord(
            id, start, start + minutes * 60_000L, minutes * 60L, protection, SexSource.TIMER, start, start
        )
    }

    private val records = listOf(
        sex("a", "2026-05-10", 23, 20, Protection.CONDOM),
        sex("b", "2026-06-02", 8, 40, Protection.CONDOM),
        sex("c", "2026-06-15", 14, 10, Protection.UNPROTECTED),
        sex("d", "2026-06-29", 19, 30, Protection.MIXED)
    )

    @Test
    fun statisticsAggregateCountsDurationProtectionAndDayparts() {
        val stats = SexStatisticsCalculator.compute(records, TrendRange.WEEKS_8, today)
        assertEquals(4, stats.totalCount)
        assertEquals(100L * 60L, stats.totalDurationSeconds)
        assertEquals(25L * 60L, stats.averageDurationSeconds)
        assertEquals(3, stats.thisMonthCount)
        assertEquals(1, stats.lastMonthCount)
        assertEquals(2, stats.thisMonthDelta)
        assertEquals(50, stats.condomRatePercent)
        assertEquals(2, stats.protectionCounts[Protection.CONDOM])
        assertEquals(1, stats.protectionCounts[Protection.UNPROTECTED])
        assertEquals(1, stats.protectionCounts[Protection.MIXED])
        // 2026-06-02 is Tuesday, 06-15 Monday, 06-29 Monday, 05-10 Sunday.
        assertEquals(listOf(2, 1, 0, 0, 0, 0, 1), stats.weekdayCounts)
        assertEquals(listOf(0, 1, 1, 2), stats.daypartCounts)
        assertEquals(8, stats.buckets.size)
        // The 8 weekly buckets start on Monday: 05-11, 05-18, 05-25, 06-01, 06-08, 06-15, 06-22, 06-29.
        // 05-10 falls before the window; 06-29 is the current week.
        assertEquals(1, stats.buckets.last().count)
        assertEquals(30L * 60L, stats.buckets.last().totalDurationSeconds)
        assertEquals(1, stats.buckets[3].count)
        assertEquals(40L * 60L, stats.buckets[3].totalDurationSeconds)
        assertEquals(1, stats.buckets[5].count)
        assertEquals(10L * 60L, stats.buckets[5].totalDurationSeconds)
        assertEquals(0, stats.buckets[2].count)
    }

    @Test
    fun emptyStatisticsAreZeroAndHaveNoBuckets() {
        val stats = SexStatisticsCalculator.compute(emptyList(), TrendRange.MONTHS_12, today)
        assertEquals(0, stats.totalCount)
        assertEquals(0, stats.condomRatePercent)
        assertTrue(stats.buckets.isEmpty())
        assertEquals(0, stats.averageDurationSeconds)
    }

    @Test
    fun monthlyAndAllTimeBucketsCoverExpectedMonths() {
        val monthly = SexStatisticsCalculator.compute(records, TrendRange.MONTHS_12, today)
        assertEquals(12, monthly.buckets.size)
        assertEquals(1, monthly.buckets[10].count)
        assertEquals(3, monthly.buckets[11].count)
        val all = SexStatisticsCalculator.compute(records, TrendRange.ALL, today)
        assertEquals(2, all.buckets.size)
        assertEquals(listOf(1, 3), all.buckets.map { it.count })
    }

    @Test
    fun periodOnlyReportExcludesSexAndFiltersByRange() {
        val periods = listOf(
            PeriodRecord("p1", LocalDate.parse("2026-04-01"), LocalDate.parse("2026-04-05"), 1L, 1L),
            PeriodRecord("p2", LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-05"), 1L, 1L)
        )
        val report = ReportGenerator.build(
            records, periods,
            ReportFilter(ReportContent.PERIOD, LocalDate.parse("2026-05-01"), LocalDate.parse("2026-06-30")),
            LocalDateTime.of(2026, 6, 30, 12, 0)
        )
        assertEquals(1, report.periodRows.size)
        assertTrue(report.periodRows.single().first().contains("6月1日"))
        assertTrue(report.sexRows.isEmpty())
        assertTrue(report.sexSummary.isEmpty())
        assertTrue(report.overview.none { it.first.contains("亲密") })
        assertTrue(report.notes.any { it.contains("下一次经期预测") })
    }

    @Test
    fun intimacyOnlyReportAndCombinedReportRespectFilters() {
        val periods = listOf(PeriodRecord("p1", LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-05"), 1L, 1L))
        val intimacy = ReportGenerator.build(
            records, periods,
            ReportFilter(ReportContent.INTIMACY, LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-20")),
            LocalDateTime.of(2026, 6, 30, 12, 0)
        )
        assertEquals(2, intimacy.sexRows.size)
        assertTrue(intimacy.periodRows.isEmpty())
        assertTrue(intimacy.periodSummary.isEmpty())
        assertTrue(intimacy.overview.any { it.first == "亲密记录" && it.second == "2 次" })

        val combined = ReportGenerator.build(
            records, periods,
            ReportFilter(ReportContent.COMBINED, null, LocalDate.parse("2026-06-20")),
            LocalDateTime.of(2026, 6, 30, 12, 0)
        )
        assertEquals(1, combined.periodRows.size)
        // No start bound, end 06-20: 05-10, 06-02 and 06-15 are included; 06-29 is excluded.
        assertEquals(3, combined.sexRows.size)
        assertTrue(combined.notes.any { it.contains("不能用于避孕") })
        assertTrue(combined.overview.any { it.first == "经期记录" })
        assertTrue(combined.overview.any { it.first == "亲密记录" })
        assertTrue(combined.suffix.startsWith("合并_至今_2026-06-20_"))
    }

    @Test
    fun reportFilterValidationAndRangeLabels() {
        val bad = ReportFilter(ReportContent.COMBINED, LocalDate.parse("2026-06-02"), LocalDate.parse("2026-06-01"))
        assertNotNull(ReportFilterRules.validate(bad))
        assertNull(ReportFilterRules.validate(bad.copy(startDate = bad.endDate, endDate = bad.startDate)))
        assertEquals("全部时间", ReportFilterRules.rangeText(ReportFilter(ReportContent.COMBINED, null, null)))
        assertEquals("全部", ReportFilterRules.suffix(ReportFilter(ReportContent.COMBINED, null, null)))
        assertEquals("2026-06-01_至今", ReportFilterRules.suffix(ReportFilter(ReportContent.COMBINED, LocalDate.parse("2026-06-01"), null)))
    }
}
