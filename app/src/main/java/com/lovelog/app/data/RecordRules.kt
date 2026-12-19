package com.lovelog.app.data

import com.lovelog.app.model.PeriodRecord
import java.time.LocalDate

object RecordRules {
    const val MAX_CUSTOM_MINUTES = 90
    const val DEFAULT_CUSTOM_MINUTES = 30

    fun validateManualTimes(startedAt: Long, endedAt: Long, explicitEnd: Boolean, now: Long): String? {
        if (explicitEnd && endedAt <= startedAt) return "结束时间必须晚于开始时间"
        if (!explicitEnd && endedAt < startedAt) return "时长不能为负数"
        val effectiveEnd = if (explicitEnd) endedAt else startedAt + (endedAt - startedAt).coerceAtLeast(0)
        if (effectiveEnd > now) return "结束时间不能晚于当前时刻，请提前开始时间或缩短时长"
        if (startedAt > now) return "开始时间不能晚于当前时刻"
        return null
    }

    fun validatePeriod(
        startDate: LocalDate,
        endDate: LocalDate?,
        today: LocalDate,
        existing: List<PeriodRecord>,
        ignoreId: String? = null
    ): String? {
        if (startDate.isAfter(today)) return "开始日期不能晚于今天"
        if (endDate != null) {
            if (endDate.isBefore(startDate)) return "结束日期不能早于开始日期"
            if (endDate.isAfter(today)) return "结束日期不能晚于今天"
        }
        val overlapping = existing.firstOrNull { record ->
            record.id != ignoreId && CyclePredictor.rangesOverlap(startDate, endDate, record.startDate, record.endDate)
        }
        if (overlapping != null) {
            return if (overlapping.endDate == null) "已有进行中的经期，请先结束或编辑该记录" else "与已有经期（${overlapping.startDate}）日期重叠"
        }
        return null
    }
}
