package com.lovelog.app.data

import com.lovelog.app.model.PeriodRecord
import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.SexSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class BackupCodecTest {
    private val now = Instant.parse("2026-06-30T12:00:00Z").toEpochMilli()
    private val today: LocalDate = LocalDate.of(2026, 6, 30)
    private val sexId1 = "11111111-1111-4111-8111-111111111111"
    private val sexId2 = "22222222-2222-4222-8222-222222222222"
    private val periodId1 = "33333333-3333-4333-8333-333333333333"
    private val periodId2 = "44444444-4444-4444-8444-444444444444"

    private fun sex(
        id: String,
        minutes: Long = 30,
        protection: Protection = Protection.CONDOM,
        updatedAt: Long = now - 3_600_000L
    ): SexRecord {
        val start = now - 2 * 3_600_000L
        val end = start + minutes * 60_000L
        return SexRecord(id, start, end, minutes * 60L, protection, SexSource.MANUAL_DURATION, start - 1000L, updatedAt)
    }

    private fun period(id: String, start: String, end: String?, updatedAt: Long = now - 3_600_000L) = PeriodRecord(
        id, LocalDate.parse(start), end?.let { LocalDate.parse(it) }, now - 7_200_000L, updatedAt
    )

    @Test
    fun exportAndParseRoundTripAllRecords() {
        val sexRecords = listOf(sex(sexId1), sex(sexId2, 45, Protection.UNPROTECTED))
        val periods = listOf(period(periodId1, "2026-06-01", "2026-06-05"), period(periodId2, "2026-06-28", null))
        val json = BackupCodec.export(sexRecords, periods, "1.0.0", Instant.ofEpochMilli(now))
        val parsed = BackupCodec.parse(json, emptyList(), emptyList(), today, now)
        assertNull(parsed.error)
        val plan = parsed.plan
        assertNotNull(plan)
        assertEquals(sexRecords[0], plan!!.incomingSex.first { it.id == sexId1 })
        assertEquals(periods[1], plan.incomingPeriods.first { it.id == periodId2 })
        assertEquals(4, plan.preview.newCount)
        assertEquals(0, plan.preview.conflictCount)
    }

    @Test
    fun parseRejectsWrongSchemaVersionOrMalformedJson() {
        assertNotNull(BackupCodec.parse("not json", emptyList(), emptyList(), today, now).error)
        assertNotNull(BackupCodec.parse("[]", emptyList(), emptyList(), today, now).error)
        val good = BackupCodec.export(listOf(sex(sexId1)), emptyList(), "1.0.0", Instant.ofEpochMilli(now))
        assertNotNull(BackupCodec.parse(good.replace("lovelog.backup", "other.app"), emptyList(), emptyList(), today, now).error)
        assertNotNull(BackupCodec.parse(good.replace("\"version\": 1", "\"version\": 99"), emptyList(), emptyList(), today, now).error)
    }

    @Test
    fun parseRejectsDuplicateIdsAndInconsistentDuration() {
        val duplicate = BackupCodec.export(listOf(sex(sexId1), sex(sexId1)), emptyList(), "1.0.0", Instant.ofEpochMilli(now))
        assertNotNull(BackupCodec.parse(duplicate, emptyList(), emptyList(), today, now).error)
        val badDuration = BackupCodec.export(listOf(sex(sexId1)), emptyList(), "1.0.0", Instant.ofEpochMilli(now))
            .replace("\"durationSeconds\": 1800", "\"durationSeconds\": 5")
        assertNotNull(BackupCodec.parse(badDuration, emptyList(), emptyList(), today, now).error)
    }

    @Test
    fun parsesLegacyExportWithoutSchemaField() {
        val exportedAt = now - 1_000L
        val start1 = now - 7_200_000L
        val end1 = start1 + 1_800_000L
        val start2 = now - 10_800_000L
        val end2 = start2 + 2_700_000L
        val start3 = now - 14_400_000L
        val end3 = start3 + 600_000L
        val sexId3 = "55555555-5555-4555-8555-555555555555"
        val legacy = """
            {
              "app": "LoveLog",
              "version": 2,
              "exportedAt": $exportedAt,
              "count": 3,
              "periodCount": 2,
              "records": [
                {
                  "id": "$sexId1", "method": "condom", "methods": ["condom"],
                  "startTime": $start1, "endTime": $end1, "hasTime": true,
                  "durationMillis": 1800000, "note": ""
                },
                {
                  "id": "$sexId2", "method": "unprotected", "methods": ["unprotected"],
                  "startTime": $start2, "endTime": $end2, "hasTime": true,
                  "durationMillis": 2700000, "note": "legacy note is not imported"
                },
                {
                  "id": "$sexId3", "method": "mixed", "methods": ["condom", "unprotected"],
                  "startTime": $start3, "endTime": $end3, "hasTime": true,
                  "durationMillis": 600000, "note": ""
                }
              ],
              "periods": [
                {"id": "$periodId1", "startDay": 20605, "startDate": "2026-06-01", "endDay": 20609, "endDate": "2026-06-05", "note": ""},
                {"id": "$periodId2", "startDay": 20632, "startDate": "2026-06-28", "endDay": null, "endDate": null, "note": ""}
              ]
            }
        """.trimIndent()

        val parsed = BackupCodec.parse(legacy, emptyList(), emptyList(), today, now)
        assertNull(parsed.error)
        val plan = parsed.plan
        assertNotNull(plan)
        plan!!
        assertEquals(3, plan.incomingSex.size)
        assertEquals(2, plan.incomingPeriods.size)
        val condom = plan.incomingSex.first { it.id == sexId1 }
        assertEquals(Protection.CONDOM, condom.protection)
        assertEquals(start1, condom.startedAt)
        assertEquals(end1, condom.endedAt)
        assertEquals(1_800L, condom.durationSeconds)
        assertEquals(SexSource.MANUAL_END, condom.source)
        assertEquals(start1, condom.createdAt)
        assertEquals(exportedAt, condom.updatedAt)
        assertEquals(Protection.UNPROTECTED, plan.incomingSex.first { it.id == sexId2 }.protection)
        assertEquals(Protection.MIXED, plan.incomingSex.first { it.id == sexId3 }.protection)
        assertEquals(LocalDate.of(2026, 6, 1), plan.incomingPeriods.first { it.id == periodId1 }.startDate)
        assertEquals(LocalDate.of(2026, 6, 5), plan.incomingPeriods.first { it.id == periodId1 }.endDate)
        assertEquals(null, plan.incomingPeriods.first { it.id == periodId2 }.endDate)
        assertEquals(exportedAt, plan.incomingPeriods.first { it.id == periodId1 }.updatedAt)
        assertEquals(5, plan.preview.newCount)
        assertEquals(0, plan.preview.conflictCount)
    }

    @Test
    fun legacyExportMergesIncrementallyAndKeepsNewerLocalRecord() {
        val exportedAt = now - 1_000L
        val legacyStart = now - 7_200_000L
        val legacyEnd = legacyStart + 1_800_000L
        val legacy = """
            {
              "app": "LoveLog", "version": 2, "exportedAt": $exportedAt, "count": 2, "periodCount": 1,
              "records": [
                {"id": "$sexId1", "method": "condom", "methods": ["condom"], "startTime": $legacyStart, "endTime": $legacyEnd, "hasTime": true, "durationMillis": 1800000, "note": ""},
                {"id": "$sexId2", "method": "unprotected", "methods": ["unprotected"], "startTime": ${legacyStart - 3_600_000L}, "endTime": ${legacyStart - 3_600_000L + 1_200_000L}, "hasTime": true, "durationMillis": 1200000, "note": ""}
              ],
              "periods": [
                {"id": "$periodId1", "startDay": 20605, "startDate": "2026-06-01", "endDay": 20609, "endDate": "2026-06-05", "note": ""}
              ]
            }
        """.trimIndent()
        val localNewer = sex(sexId1, minutes = 20, updatedAt = now)
        val parsed = BackupCodec.parse(legacy, listOf(localNewer), emptyList(), today, now)
        assertNull(parsed.error)
        val plan = parsed.plan!!
        assertEquals(2, plan.preview.newCount)
        assertEquals(0, plan.preview.updatedCount)
        assertEquals(1, plan.preview.keptCount)
        assertEquals(0, plan.preview.conflictCount)
        val merged = BackupCodec.planMerge(
            listOf(localNewer), emptyList(), plan.incomingSex, plan.incomingPeriods, today
        )
        assertEquals(localNewer, merged.sexRecords.first { it.id == sexId1 })
        assertTrue(merged.sexRecords.any { it.id == sexId2 })
        assertTrue(merged.periodRecords.any { it.id == periodId1 })
    }

    @Test
    fun unsupportedLegacyVersionAndUnrelatedJsonAreRejected() {
        val unsupported = """{"app":"LoveLog","version":99,"exportedAt":$now,"records":[],"periods":[]}"""
        val unsupportedResult = BackupCodec.parse(unsupported, emptyList(), emptyList(), today, now)
        assertTrue(unsupportedResult.error.orEmpty().contains("不支持的旧版备份版本：99"))
        val unrelated = """{"version":1,"records":[],"periods":[]}"""
        assertEquals(
            "缺少字段 schema",
            BackupCodec.parse(unrelated, emptyList(), emptyList(), today, now).error
        )
    }

    @Test
    fun incrementalMergeAddsNewUpdatesNewerKeepsOlderAndNeverDeletes() {
        val localSexOld = sex(sexId1, minutes = 30)
        val localPeriod = period(periodId1, "2026-06-01", "2026-06-05")
        val incomingSexUpdated = sex(sexId1, minutes = 40, updatedAt = now - 1_000L)
        val incomingSexNewerLocalIsOlder = sex(sexId2, minutes = 20, updatedAt = now - 9_000_000L)
        val localSex2 = incomingSexNewerLocalIsOlder.copy(updatedAt = now - 1_000L, durationSeconds = 3600, endedAt = incomingSexNewerLocalIsOlder.startedAt + 3_600_000L)
        val outcome = BackupCodec.planMerge(
            localSex = listOf(localSexOld, localSex2),
            localPeriods = listOf(localPeriod),
            incomingSex = listOf(incomingSexUpdated, incomingSexNewerLocalIsOlder),
            incomingPeriods = listOf(localPeriod),
            today = today
        )
        assertEquals(40L, outcome.sexRecords.first { it.id == sexId1 }.durationSeconds / 60)
        assertEquals(localSex2, outcome.sexRecords.first { it.id == sexId2 })
        assertEquals(listOf(sexId1, sexId2).toSet(), outcome.sexRecords.map { it.id }.toSet())
        assertEquals(0, outcome.counts.newCount)
        assertEquals(1, outcome.counts.updatedCount)
        assertEquals(2, outcome.counts.keptCount)
        assertEquals(0, outcome.counts.conflictCount)
    }

    @Test
    fun sameRevisionWithDifferentDataIsConflictAndNewIdsAreAdded() {
        val local = sex(sexId1, minutes = 30, updatedAt = now - 5_000L)
        val conflicting = sex(sexId1, minutes = 50, updatedAt = now - 5_000L)
        val added = sex(sexId2, minutes = 25)
        val outcome = BackupCodec.planMerge(listOf(local), emptyList(), listOf(conflicting, added), emptyList(), today)
        assertEquals(local, outcome.sexRecords.first { it.id == sexId1 })
        assertEquals(1, outcome.counts.conflictCount)
        assertEquals(1, outcome.counts.newCount)
        assertTrue(outcome.sexRecords.any { it.id == sexId2 })
    }

    @Test
    fun periodMergeSkipsOverlappingIncomingPeriodAsConflict() {
        val local = period(periodId1, "2026-06-01", "2026-06-05")
        val overlap = period(periodId2, "2026-06-04", "2026-06-08", updatedAt = now)
        val separate = period(periodId2, "2026-06-20", "2026-06-24", updatedAt = now)
        val conflictOutcome = BackupCodec.planMerge(emptyList(), listOf(local), emptyList(), listOf(overlap), today)
        assertEquals(1, conflictOutcome.periodRecords.size)
        assertEquals(periodId1, conflictOutcome.periodRecords.single().id)
        assertEquals(1, conflictOutcome.counts.conflictCount)
        assertEquals(0, conflictOutcome.counts.newCount)

        val okOutcome = BackupCodec.planMerge(emptyList(), listOf(local), emptyList(), listOf(separate), today)
        assertEquals(2, okOutcome.periodRecords.size)
        assertEquals(1, okOutcome.counts.newCount)
        assertEquals(0, okOutcome.counts.conflictCount)
    }
}
