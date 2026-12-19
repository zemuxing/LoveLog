package com.lovelog.app.data

import com.lovelog.app.model.PeriodRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class RecordRulesTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val today: LocalDate = LocalDate.of(2026, 6, 30)

    @Test
    fun manualTimesAcceptPastRecordWithExplicitEnd() {
        assertNull(RecordRules.validateManualTimes(now - 30 * minute, now - 5 * minute, true, now))
    }

    @Test
    fun manualTimesRejectEndNotAfterStart() {
        assertNotNull(RecordRules.validateManualTimes(now - 30 * minute, now - 30 * minute, true, now))
        assertNotNull(RecordRules.validateManualTimes(now - 30 * minute, now - 40 * minute, true, now))
    }

    @Test
    fun manualTimesRejectFutureStartOrEnd() {
        assertNotNull(RecordRules.validateManualTimes(now + minute, now + 10 * minute, true, now))
        assertNotNull(RecordRules.validateManualTimes(now - 10 * minute, now + minute, true, now))
    }

    @Test
    fun customDurationZeroIsAllowedWhenImplicitEndNotInFuture() {
        assertNull(RecordRules.validateManualTimes(now - minute, now - minute, false, now))
        assertEquals(90, RecordRules.MAX_CUSTOM_MINUTES)
    }

    @Test
    fun periodAcceptsValidRecordAndRejectsFutureDates() {
        assertNull(RecordRules.validatePeriod(today.minusDays(4), today, today, emptyList()))
        assertNotNull(RecordRules.validatePeriod(today.plusDays(1), null, today, emptyList()))
        assertNotNull(RecordRules.validatePeriod(today.minusDays(4), today.plusDays(1), today, emptyList()))
        assertNotNull(RecordRules.validatePeriod(today.minusDays(4), today.minusDays(5), today, emptyList()))
    }

    @Test
    fun periodRejectsOverlapButAllowsEditingItself() {
        val open = PeriodRecord("a", today.minusDays(10), null, 1L, 1L)
        val closed = PeriodRecord("b", today.minusDays(20), today.minusDays(16), 1L, 1L)
        assertNotNull(RecordRules.validatePeriod(today.minusDays(5), null, today, listOf(closed, open)))
        assertEquals("已有进行中的经期，请先结束或编辑该记录", RecordRules.validatePeriod(today.minusDays(5), null, today, listOf(open)))
        assertNull(RecordRules.validatePeriod(today.minusDays(5), null, today, listOf(open), ignoreId = "a"))
        assertNull(RecordRules.validatePeriod(today.minusDays(1), null, today, listOf(closed)))
        assertNotNull(RecordRules.validatePeriod(today.minusDays(18), null, today, listOf(closed)))
    }
}
