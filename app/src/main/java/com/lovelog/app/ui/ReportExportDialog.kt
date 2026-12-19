package com.lovelog.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lovelog.app.model.AppData
import com.lovelog.app.report.ReportContent
import com.lovelog.app.report.ReportData
import com.lovelog.app.report.ReportFilter
import com.lovelog.app.report.ReportFilterRules
import com.lovelog.app.report.ReportFormat
import com.lovelog.app.report.ReportGenerator
import com.lovelog.app.report.exportReportPdf
import com.lovelog.app.report.exportReportPng
import kotlinx.coroutines.launch
import java.time.LocalDate

private data class ExportRequest(val report: ReportData, val format: ReportFormat)

/**
 * Build a PDF or PNG report. The report is generated from local data only, and the user can
 * freely combine content (period / intimacy / combined) with a date range and file format.
 */
@Composable
fun ReportExportScreen(
    data: AppData,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var content by remember { mutableStateOf(ReportContent.COMBINED) }
    var format by remember { mutableStateOf(ReportFormat.PDF) }
    var startDateText by remember { mutableStateOf("") }
    var endDateText by remember { mutableStateOf("") }
    var pendingReport by remember { mutableStateOf<ExportRequest?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    val exportRequest = remember { mutableStateOf<ExportRequest?>(null) }

    val parsedStart = if (startDateText.isBlank()) null else parseDateInput(startDateText)
    val parsedEnd = if (endDateText.isBlank()) null else parseDateInput(endDateText)
    val startDateError = if (startDateText.isNotBlank() && parsedStart == null) "请输入有效日期，例如 2026-12-19" else null
    val endDateError = if (endDateText.isNotBlank() && parsedEnd == null) "请输入有效日期，例如 2026-12-19" else null
    val datesValid = startDateError == null && endDateError == null
    val filter = ReportFilter(content, if (startDateText.isBlank()) null else parsedStart, if (endDateText.isBlank()) null else parsedEnd)
    val validation = if (datesValid) ReportFilterRules.validate(filter) else null
    val preview = remember(data.sexRecords, data.periodRecords, content, parsedStart, parsedEnd, datesValid) {
        if (datesValid && validation == null) {
            ReportGenerator.build(data.sexRecords, data.periodRecords, filter)
        } else null
    }
    val countsLine: String? = preview?.let { report ->
        when (content) {
            ReportContent.PERIOD -> "经期 ${report.periodRows.size} 条"
            ReportContent.INTIMACY -> "亲密 ${report.sexRows.size} 次"
            ReportContent.COMBINED -> "经期 ${report.periodRows.size} 条 · 亲密 ${report.sexRows.size} 次"
        }
    }

    val onExportUriPicked: (Uri?) -> Unit = { uri ->
        val request = exportRequest.value
        exportRequest.value = null
        if (uri == null) {
            statusText = "已取消导出"
            statusIsError = false
        } else if (request != null) {
            exporting = true
            statusText = "正在生成${request.format.label}…"
            statusIsError = false
            scope.launch {
                val result = runCatching {
                    if (request.format == ReportFormat.PDF) exportReportPdf(context, request.report, uri)
                    else exportReportPng(context, request.report, uri)
                }
                exporting = false
                result.onSuccess {
                    statusText = "已导出${request.report.contentLabel}（${request.format.label}）"
                    statusIsError = false
                }.onFailure {
                    statusText = "导出失败：${it.message ?: "无法写入文件"}"
                    statusIsError = true
                }
            }
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ReportFormat.PDF.mime)) { uri ->
        onExportUriPicked(uri)
    }
    val pngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ReportFormat.PNG.mime)) { uri ->
        onExportUriPicked(uri)
    }

    BounceScrollContainer(modifier = modifier.fillMaxSize().navigationBarsPadding()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                BackHeader(title = "导出报告", onBack = { if (!exporting) onBack() })
            }

            item(key = "content") {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    ReportSectionTitle("导出内容")
                    Spacer(Modifier.height(10.dp))
                    SegmentedControl(
                        options = ReportContent.values().map { it.label },
                        selectedIndex = content.ordinal,
                        onSelect = { index -> content = ReportContent.values()[index]; statusText = null }
                    )
                }
            }

            item(key = "range") {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ReportSectionTitle("日期范围")
                        if (startDateText.isNotBlank() || endDateText.isNotBlank()) {
                            Text(
                                text = "清空范围",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        startDateText = ""
                                        endDateText = ""
                                        statusText = null
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("从", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            LoveDateTimeField(
                                value = startDateText,
                                onValueChange = {
                                    if (!exporting) {
                                        startDateText = it
                                        statusText = null
                                    }
                                },
                                placeholder = "不限",
                                icon = Icons.Rounded.CalendarMonth,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !exporting,
                                isError = startDateError != null
                            )
                            if (startDateError != null) FieldErrorText(startDateError)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("到", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            LoveDateTimeField(
                                value = endDateText,
                                onValueChange = {
                                    if (!exporting) {
                                        endDateText = it
                                        statusText = null
                                    }
                                },
                                placeholder = "不限",
                                icon = Icons.Rounded.CalendarMonth,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !exporting,
                                isError = endDateError != null
                            )
                            if (endDateError != null) FieldErrorText(endDateError)
                        }
                    }
                }
            }

            item(key = "format") {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    ReportSectionTitle("文件格式")
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ReportFormat.values().forEach { option ->
                            val selected = option == format
                            ChoicePill(
                                label = if (option == ReportFormat.PDF) "PDF 报告" else "PNG 长图",
                                selected = selected,
                                onClick = { if (!exporting) { format = option; statusText = null } },
                                modifier = Modifier.weight(1f),
                                accent = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (validation != null) {
                        Spacer(Modifier.height(14.dp))
                        InfoBanner(text = validation, icon = Icons.Rounded.ErrorOutline, tint = MaterialTheme.colorScheme.error)
                    } else if (countsLine != null) {
                        Spacer(Modifier.height(14.dp))
                        InfoBanner(
                            text = "将导出：$countsLine · ${ReportFilterRules.rangeText(filter)}",
                            icon = Icons.Rounded.Description,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (statusText != null) {
                        Spacer(Modifier.height(10.dp))
                        if (exporting) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                Text(statusText ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                            }
                        } else {
                            InfoBanner(
                                text = statusText ?: "",
                                icon = if (statusIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.Description,
                                tint = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        text = when {
                            exporting -> "正在生成…"
                            format == ReportFormat.PDF -> "导出 PDF 报告"
                            else -> "导出 PNG 长图"
                        },
                        onClick = {
                            if (!datesValid || validation != null || preview == null || exporting) return@PrimaryButton
                            val fresh = ReportGenerator.build(data.sexRecords, data.periodRecords, filter)
                            pendingReport = ExportRequest(fresh, format)
                        },
                        enabled = datesValid && validation == null && preview != null && !exporting,
                        icon = if (format == ReportFormat.PDF) Icons.Rounded.PictureAsPdf else Icons.Rounded.Share,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    pendingReport?.let { request ->
        ConfirmDialog(
            title = "确认导出${request.format.label}？",
            message = "将导出「${request.report.contentLabel}」\n时间范围：${request.report.rangeText}\n内容包含：经期 ${request.report.periodRows.size} 条、亲密 ${request.report.sexRows.size} 次\n\n报告包含私密记录，请在接下来的保存窗口选择位置并妥善保管。",
            confirmLabel = "确认导出",
            onConfirm = {
                pendingReport = null
                exportRequest.value = request
                statusText = null
                val fileName = "LoveLog_报告_${request.report.suffix}.${request.format.extension}"
                if (request.format == ReportFormat.PDF) pdfLauncher.launch(fileName) else pngLauncher.launch(fileName)
            },
            onDismiss = { pendingReport = null },
            confirmEnabled = !exporting
        )
    }
}

@Composable
private fun ReportSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface
    )
}
