package com.lovelog.app.data

import com.lovelog.app.model.PeriodRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CyclePredictorTest {
    private val today = LocalDate.of(2026, 6, 30)

    private fun period(start: String, days: Int?, id: String = start) = PeriodRecord(
        id = id,
        startDate = LocalDate.parse(start),
        endDate = days?.let { LocalDate.parse(start).plusDays((it - 1).toLong()) },
        createdAt = 1L,
        updatedAt = 1L
    )

    @Test
    fun emptyRecordsFallBackToDefaultAndHaveNoPredictions() {
        val result = CyclePredictor.analyze(emptyList(), today)
        assertEquals(28, result.medianCycle)
        assertEquals(5, result.predictedPeriodDays)
        assertTrue(result.fallbackUsed)
        assertTrue(result.predictions.isEmpty())
        assertEquals(Regularity.INSUFFICIENT, result.regularity)
        assertNull(result.averageCycle)
        assertFalse(result.overdue)
    }

    @Test
    fun regularFourCyclesPredictNextPeriodsOvulationAndFertileWindow() {
        val records = listOf(
            period("2026-03-01", 5),
            period("2026-03-29", 5),
            period("2026-04-26", 5),
            period("2026-05-24", 5)
        )
        val result = CyclePredictor.analyze(records, today)
        assertFalse(result.fallbackUsed)
        assertEquals(listOf(28, 28, 28), result.allCycles)
        assertEquals(28, result.medianCycle)
        assertEquals(Regularity.REGULAR, result.regularity)
        assertEquals(CyclePredictor.PREDICTION_COUNT, result.predictions.size)
        assertEquals(1, result.predictions.size)

        val first = result.predictions.first()
        assertEquals(LocalDate.parse("2026-06-21"), first.start)
        assertEquals(LocalDate.parse("2026-06-25"), first.end)
        assertEquals(LocalDate.parse("2026-06-07"), first.ovulation)
        assertEquals(LocalDate.parse("2026-06-02"), first.fertileStart)
        assertEquals(LocalDate.parse("2026-06-08"), first.fertileEnd)
        assertTrue(first.containsPeriod(LocalDate.parse("2026-06-21")))
        assertFalse(first.containsPeriod(LocalDate.parse("2026-06-26")))
        assertTrue(first.containsFertile(LocalDate.parse("2026-06-08")))
        assertFalse(first.containsFertile(LocalDate.parse("2026-06-09")))
        // First predicted start (06-21) is already before today (06-30).
        assertTrue(result.overdue)
    }

    @Test
    fun fewerThanThreeCyclesIsInsufficientAndIntervalsAreAttached() {
        val result = CyclePredictor.analyze(
            listOf(period("2026-05-01", 5), period("2026-05-30", 4)),
            today
        )
        assertEquals(Regularity.INSUFFICIENT, result.regularity)
        assertEquals(listOf(29), result.allCycles)
        assertEquals(29, result.medianCycle)
        assertNull(result.periodInfos.first().intervalFromPrevious)
        assertEquals(29, result.periodInfos.last().intervalFromPrevious)
        assertEquals(4, result.periodInfos.last().durationDays)
        // Latest start 05-30 + 29 days = 06-28, before today.
        assertEquals(LocalDate.parse("2026-06-28"), result.predictions.first().start)
        assertTrue(result.overdue)
    }

    @Test
    fun wideVariationMarksCycleIrregularAndWeightsRecentCyclesMore() {
        val records = listOf(
            period("2026-01-01", 5),
            period("2026-01-29", 5), // +28
            period("2026-02-26", 5), // +28
            period("2026-04-12", 5)  // +45
        )
        val result = CyclePredictor.analyze(records, today)
        assertEquals(Regularity.IRREGULAR, result.regularity)
        assertEquals(listOf(28, 28, 45), result.recentCycles)
        assertEquals(listOf(28, 28, 45), result.validCyclesUsed)
        // 最近三个周期 28、28、45 的加权平均：(28*1 + 28*2 + 45*3) / 6 = 36.5 → 37。
        assertEquals(37, result.medianCycle)
    }

    @Test
    fun onlyRecentSixCyclesAreUsedForRegularityAndWeightedEstimate() {
        val starts = listOf(
            "2025-09-01", "2025-10-10", "2025-11-12", "2025-12-15", "2026-01-17",
            "2026-02-19", "2026-03-23", "2026-04-24", "2026-05-25"
        ) // old gaps are large; the last six intervals are 33,33,33,32,32,31
        val records = starts.map { period(it, 5) }
        val result = CyclePredictor.analyze(records, today)
        assertEquals(8, result.allCycles.size)
        assertEquals(6, result.recentCycles.size)
        assertEquals(listOf(33, 33, 33, 32, 32, 31), result.recentCycles)
        // 权重 1..6：(33*1 + 33*2 + 33*3 + 32*4 + 32*5 + 31*6) / 21 = 32。
        assertEquals(32, result.medianCycle)
        assertEquals(Regularity.REGULAR, result.regularity)
    }

    @Test
    fun rangesOverlapHandlesOpenEndedRecords() {
        val a = LocalDate.parse("2026-06-01")
        val b = LocalDate.parse("2026-06-05")
        assertTrue(CyclePredictor.rangesOverlap(a, b, LocalDate.parse("2026-06-05"), LocalDate.parse("2026-06-09")))
        assertFalse(CyclePredictor.rangesOverlap(a, b, LocalDate.parse("2026-06-06"), null))
        assertTrue(CyclePredictor.rangesOverlap(a, null, LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-05")))
    }
}
