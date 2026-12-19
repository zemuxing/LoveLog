package com.lovelog.app.report

import com.lovelog.app.data.CyclePredictor
import com.lovelog.app.data.PeriodInfo
import com.lovelog.app.model.PeriodRecord
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.SexSource
import com.lovelog.app.model.formatDuration
import com.lovelog.app.model.formatDurationShort
import com.lovelog.app.model.formatFull
import com.lovelog.app.model.formatIso
import com.lovelog.app.model.formatTime
import com.lovelog.app.model.toLocalDate
import com.lovelog.app.model.toLocalDateTime
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

enum class ReportContent(val label: String, val slug: String) {
    PERIOD("经期记录", "经期"),
    INTIMACY("亲密记录", "亲密"),
    COMBINED("合并报告", "合并")
}

enum class ReportFormat(val label: String, val mime: String, val extension: String) {
    PDF("PDF 报告", "application/pdf", "pdf"),
    PNG("PNG 长图", "image/png", "png")
}

data class ReportFilter(
    val content: ReportContent,
    val startDate: LocalDate?,
    val endDate: LocalDate?
)

data class ReportData(
    val title: String,
    val contentLabel: String,
    val contentSlug: String,
    val generatedAtText: String,
    val rangeText: String,
    val generatedDateText: String,
    val overview: List<Pair<String, String>>,
    val periodSummary: List<Pair<String, String>>,
    val periodHeaders: List<String>,
    val periodRows: List<List<String>>,
    val sexSummary: List<Pair<String, String>>,
    val sexHeaders: List<String>,
    val sexRows: List<List<String>>,
    val notes: List<String>,
    val periodTableNote: String,
    val sexTableNote: String,
    val suffix: String
)

object ReportFilterRules {
    fun validate(filter: ReportFilter): String? {
        val start = filter.startDate
        val end = filter.endDate
        if (start != null && end != null && start.isAfter(end)) return "开始日期不能晚于结束日期"
        return null
    }

    fun rangeText(filter: ReportFilter): String {
        val start = filter.startDate
        val end = filter.endDate
        return when {
            start == null && end == null -> "全部时间"
            start != null && end == null -> "${start.formatFull()} 至今"
            start == null && end != null -> "最早记录 – ${end.formatFull()}"
            else -> "${start!!.formatFull()} – ${end!!.formatFull()}"
        }
    }

    fun suffix(filter: ReportFilter): String {
        return when {
            filter.startDate == null && filter.endDate == null -> "全部"
            filter.startDate != null && filter.endDate != null -> "${filter.startDate.formatIso()}_${filter.endDate.formatIso()}"
            filter.startDate != null -> "${filter.startDate.formatIso()}_至今"
            else -> "至今_${filter.endDate!!.formatIso()}"
        }
    }
}

object ReportGenerator {
    private val fileStamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)

    fun build(
        sexRecords: List<SexRecord>,
        periodRecords: List<PeriodRecord>,
        filter: ReportFilter,
        now: LocalDateTime = LocalDateTime.now()
    ): ReportData {
        val start = filter.startDate
        val end = filter.endDate
        val today = now.toLocalDate()
        val includePeriods = filter.content == ReportContent.PERIOD || filter.content == ReportContent.COMBINED
        val includeSex = filter.content == ReportContent.INTIMACY || filter.content == ReportContent.COMBINED

        val analysis = CyclePredictor.analyze(periodRecords, today)
        val filteredInfos = if (!includePeriods) emptyList() else analysis.periodInfos.filter { info ->
        // 未结束的经期只记录开始日，不随今天向后延伸。
        val effectiveEnd = info.record.endDate ?: info.record.startDate
            val afterStart = start == null || !effectiveEnd.isBefore(start)
            val beforeEnd = end == null || !info.record.startDate.isAfter(end)
            afterStart && beforeEnd
        }.sortedBy { it.record.startDate }

        val periodRows = filteredInfos.map { info ->
            val record = info.record
            val duration = info.durationDays?.let { "$it 天" } ?: "进行中（仅记录开始日）"
            listOf(
                "${record.startDate.formatFull()} – ${record.endDate?.formatFull() ?: "进行中"}",
                duration,
                info.intervalFromPrevious?.let { "$it 天" } ?: "—"
            )
        }

        val filteredSex = if (!includeSex) emptyList() else sexRecords.filter { record ->
            val date = record.startedAt.toLocalDate()
            (start == null || !date.isBefore(start)) && (end == null || !date.isAfter(end))
        }.sortedBy { it.startedAt }

        val sexRows = filteredSex.map { record ->
            val s = record.startedAt.toLocalDateTime()
            val e = record.endedAt.toLocalDateTime()
            listOf(
                "${s.formatFull()} – ${e.formatTime()}",
                formatDuration(record.durationSeconds),
                record.protection.label
            )
        }

        val periodSummary = if (includePeriods) {
            val complete = filteredInfos.count { it.durationDays != null }
            listOf(
                "范围内经期记录" to "${filteredInfos.size} 条",
                "其中已结束记录" to "$complete 条",
                "历史平均周期" to (analysis.averageCycle?.let { "${it.roundToInt()} 天" } ?: "—"),
                "规律性评估" to analysis.regularity.label
            )
        } else emptyList()

        val sexSummary = if (includeSex) {
            val totalDuration = filteredSex.sumOf { it.durationSeconds.coerceAtLeast(0L) }
            val condom = filteredSex.count { it.protection == com.lovelog.app.model.Protection.CONDOM }
            val average = if (filteredSex.isEmpty()) 0L else totalDuration / filteredSex.size
            listOf(
                "范围内亲密次数" to "${filteredSex.size} 次",
                "累计时长" to formatDurationShort(totalDuration),
                "每次平均" to if (filteredSex.isEmpty()) "—" else formatDurationShort(average),
                "戴套率（戴套 ÷ 全部）" to if (filteredSex.isEmpty()) "—" else "${(condom * 100.0 / filteredSex.size).roundToInt()}%"
            )
        } else emptyList()

        val overview = buildList {
            if (includePeriods) {
                add("经期记录" to "${filteredInfos.size} 条")
                add("历史平均周期" to (analysis.averageCycle?.let { "${it.roundToInt()} 天" } ?: "—"))
                add("规律性" to analysis.regularity.label)
            }
            if (includeSex) {
                val totalDuration = filteredSex.sumOf { it.durationSeconds.coerceAtLeast(0L) }
                add("亲密记录" to "${filteredSex.size} 次")
                add("亲密总时长" to formatDurationShort(totalDuration))
                add("每次平均" to if (filteredSex.isEmpty()) "—" else formatDurationShort(totalDuration / filteredSex.size))
            }
        }

        val notes = buildList {
            if (includePeriods) {
                add("规律性口径：至少 3 个完整周期，取最近最多 6 个完整周期；平均周期/经期为历史全部有效记录的平均值。")
                add("经期与排卵预测仅供参考，不能用于避孕或医疗诊断；如有健康疑问请咨询专业医生。")
                analysis.predictions.firstOrNull()?.let { pred ->
                    add("当前下一次经期预测：${pred.start.formatFull()} – ${pred.end.formatFull()}；预测排卵日 ${pred.ovulation.formatFull()}。")
                }
                if (analysis.fallbackUsed) add("当前可用周期数据不足，预测部分按默认 28 天估算。")
                if (analysis.overdue) add("当前首次预测日期已过，请补录经期记录；预测不会自动顺延。")
            }
            add("本报告由 LoveLog 在本机生成，数据未上传到任何服务器。")
        }

        val generatedDateText = now.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US))
        return ReportData(
            title = "LoveLog 亲密与经期报告",
            contentLabel = filter.content.label,
            contentSlug = filter.content.slug,
            generatedAtText = now.format(DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)),
            rangeText = ReportFilterRules.rangeText(filter),
            generatedDateText = generatedDateText,
            overview = overview,
            periodSummary = periodSummary,
            periodHeaders = listOf("经期日期", "持续天数", "距上次周期"),
            periodRows = periodRows,
            sexSummary = sexSummary,
            sexHeaders = listOf("开始 – 结束时间", "持续时长", "方式"),
            sexRows = sexRows,
            notes = notes,
            periodTableNote = if (filteredInfos.isEmpty()) "选定范围内暂无经期记录。" else "",
            sexTableNote = if (filteredSex.isEmpty()) "选定范围内暂无亲密记录。" else "",
            suffix = "${filter.content.slug}_${ReportFilterRules.suffix(filter)}_$generatedDateText"
        )
    }
}
