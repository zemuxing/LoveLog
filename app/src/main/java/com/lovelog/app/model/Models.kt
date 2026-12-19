package com.lovelog.app.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

enum class Protection(val label: String) {
    UNPROTECTED("无套"),
    CONDOM("戴套"),
    MIXED("混合")
}

enum class SexSource { TIMER, MANUAL_END, MANUAL_DURATION }

data class SexRecord(
    val id: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationSeconds: Long,
    val protection: Protection,
    val source: SexSource,
    val createdAt: Long,
    val updatedAt: Long
)

data class PeriodRecord(
    val id: String,
    val startDate: LocalDate,
    val endDate: LocalDate?,
    val createdAt: Long,
    val updatedAt: Long
)

data class ActiveTimer(
    val recordId: String,
    val protection: Protection = Protection.CONDOM,
    val startedAt: Long,
    val pausedAt: Long? = null,
    val pausedTotalMs: Long = 0L,
    /** READY / RUNNING / PAUSED / FINISHED; null means a legacy running/paused timer. */
    val stage: String? = null
)

enum class TimerStage { READY, RUNNING, PAUSED, FINISHED }

fun ActiveTimer.stageOrLegacy(): TimerStage =
    stage?.let { raw -> TimerStage.values().firstOrNull { it.name == raw } }
        ?: if (pausedAt != null) TimerStage.PAUSED else TimerStage.RUNNING

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色")
}

enum class PaletteMode(val label: String) {
    ROSE("默认蔷薇"),
    MONET("莫奈取色"),
    CUSTOM("自定义颜色")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val paletteMode: PaletteMode = PaletteMode.ROSE,
    val customAccentArgb: Int = 0xFFC2185B.toInt(),
    val monetAccentArgb: Int? = null,
    val backgroundFile: String? = null,
    val backgroundOpacity: Float = 0.4f,
    val reduceTransparency: Boolean = false,
    val lastProtection: String? = null,
    val nickname: String? = null,
    val avatarBase64: String? = null
)

data class AppData(
    val sexRecords: List<SexRecord> = emptyList(),
    val periodRecords: List<PeriodRecord> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val activeTimer: ActiveTimer? = null
)

data class ImportCounts(
    val newCount: Int,
    val updatedCount: Int,
    val keptCount: Int,
    val conflictCount: Int
) {
    val total: Int get() = newCount + updatedCount + keptCount + conflictCount
}

data class ImportPlan(
    val incomingSex: List<SexRecord>,
    val incomingPeriods: List<PeriodRecord>,
    val preview: ImportCounts,
    val incomingProfile: ProfileData? = null
)

data class ProfileData(
    val nickname: String? = null,
    val avatarBase64: String? = null
)

data class BackupParseResult(
    val plan: ImportPlan? = null,
    val error: String? = null
)

fun Long.toLocalDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(this), zone).toLocalDate()

fun Long.toLocalDateTime(zone: ZoneId = ZoneId.systemDefault()): LocalDateTime =
    LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(this), zone)

fun LocalDate.startOfDayMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
    atStartOfDay(zone).toInstant().toEpochMilli()

fun LocalDate.atTimeMillis(hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
    atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
