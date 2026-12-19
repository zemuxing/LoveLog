package com.lovelog.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lovelog.app.AppViewModel
import com.lovelog.app.data.RecordRules
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.SexSource
import com.lovelog.app.model.atTimeMillis
import com.lovelog.app.model.formatDuration
import com.lovelog.app.model.formatFull
import com.lovelog.app.model.toLocalDate
import com.lovelog.app.model.toLocalDateTime
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

@Composable
fun ManualRecordSheet(
    vm: AppViewModel,
    editing: SexRecord?,
    initialProtection: com.lovelog.app.model.Protection = com.lovelog.app.model.Protection.CONDOM,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val nowMillis = remember { System.currentTimeMillis() }
    val initialStart = remember(editing?.id) {
        val value = editing?.let { it.startedAt.toLocalDateTime() } ?: (nowMillis - 30 * 60_000L).toLocalDateTime()
        value.truncatedTo(ChronoUnit.MINUTES)
    }
    val initialEnd = remember(editing?.id) {
        if (editing != null) {
            val trimmed = editing.endedAt.toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
            if (editing.endedAt > editing.startedAt && !trimmed.isAfter(initialStart)) initialStart.plusMinutes(1) else trimmed
        } else initialStart.plusMinutes(30)
    }
    val initialHasEnd = editing != null && editing.source != SexSource.MANUAL_DURATION
    val initialMinutes = if (editing?.source == SexSource.MANUAL_DURATION) {
        (editing.durationSeconds / 60L).toInt().coerceIn(0, RecordRules.MAX_CUSTOM_MINUTES)
    } else RecordRules.DEFAULT_CUSTOM_MINUTES

    var protection by remember(editing?.id) { mutableStateOf(editing?.protection ?: initialProtection) }
    var startDateText by remember(editing?.id) { mutableStateOf(initialStart.toLocalDate().toInputText()) }
    var startTimeText by remember(editing?.id) { mutableStateOf(initialStart.toLocalTime().toInputText()) }
    var hasEnd by remember(editing?.id) { mutableStateOf(initialHasEnd) }
    var endDateText by remember(editing?.id) { mutableStateOf(initialEnd.toLocalDate().toInputText()) }
    var endTimeText by remember(editing?.id) { mutableStateOf(initialEnd.toLocalTime().toInputText()) }
    var durationMinutes by remember(editing?.id) { mutableStateOf(initialMinutes.toFloat()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    val minutesInt = durationMinutes.roundToInt().coerceIn(0, RecordRules.MAX_CUSTOM_MINUTES)
    val startDate = parseDateInput(startDateText)
    val startTime = parseTimeInput(startTimeText)
    val startDateError = if (startDate == null) "请输入有效日期，例如 2026-12-19" else null
    val startTimeError = if (startTime == null) "请输入有效时间，例如 15:30" else null
    val startedAt: Long? = if (startDate != null && startTime != null) {
        startDate.atTimeMillis(startTime.hour, startTime.minute)
    } else null
    val endDate = parseDateInput(endDateText)
    val endTime = parseTimeInput(endTimeText)
    val endDateError = if (hasEnd && endDate == null) "请输入有效日期，例如 2026-12-19" else null
    val endTimeError = if (hasEnd && endTime == null) "请输入有效时间，例如 15:30" else null
    val explicitEnd: Long? = if (endDate != null && endTime != null) {
        endDate.atTimeMillis(endTime.hour, endTime.minute)
    } else null
    val computedEnd: Long? = if (hasEnd) explicitEnd else startedAt?.plus(minutesInt * 60_000L)
    val localValidation: String? = when {
        hasEnd && startedAt != null && explicitEnd != null && explicitEnd <= startedAt -> "结束时间必须晚于开始时间"
        computedEnd != null && computedEnd > nowMillis -> "结束时间不能晚于当前时刻，请提前开始时间或缩短时长"
        startedAt != null && startedAt > nowMillis -> "开始时间不能晚于当前时刻"
        else -> null
    }
    val previewDurationSeconds = if (startedAt != null && computedEnd != null) {
        ((computedEnd - startedAt) / 1000L).coerceAtLeast(0L)
    } else null
    val inputsValid = startedAt != null && (!hasEnd || explicitEnd != null)

    LoveSheet(onDismiss = { if (!saving && !deleting) onDismiss() }) {
        val dismissSheet = LocalLoveSheetDismiss.current
        Text(if (editing == null) "记录一次" else "编辑亲密记录", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Text("方式", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        ProtectionPills(
            selectedLabel = protection.label,
            options = com.lovelog.app.model.Protection.entries.map { it.label },
            onSelect = { label ->
                protection = com.lovelog.app.model.Protection.entries.first { it.label == label }
            }
        )

        Spacer(Modifier.height(18.dp))
        Text("开始时间", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1.55f)) {
                LoveDateTimeField(
                    value = startDateText,
                    onValueChange = { startDateText = it; error = null },
                    placeholder = "2026-12-19",
                    icon = Icons.Rounded.CalendarMonth,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving && !deleting,
                    isError = startDateError != null
                )
                if (startDateError != null) FieldErrorText(startDateError)
            }
            Column(modifier = Modifier.weight(0.9f)) {
                LoveDateTimeField(
                    value = startTimeText,
                    onValueChange = { startTimeText = it; error = null },
                    placeholder = "15:30",
                    icon = Icons.Rounded.Schedule,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving && !deleting,
                    isError = startTimeError != null,
                    isTime = true
                )
                if (startTimeError != null) FieldErrorText(startTimeError)
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("结束时间（可选）", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedSoftButton(
                text = if (hasEnd) "清空结束时间" else "填写结束时间",
                onClick = {
                    if (!saving && !deleting) {
                        error = null
                        if (hasEnd) {
                            hasEnd = false
                        } else {
                            val target = (startedAt ?: nowMillis) + minutesInt * 60_000L
                            val targetDateTime = java.time.Instant.ofEpochMilli(target).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()
                            endDateText = targetDateTime.toLocalDate().toInputText()
                            endTimeText = targetDateTime.toLocalTime().toInputText()
                            hasEnd = true
                        }
                    }
                },
                enabled = !saving && !deleting,
                icon = if (hasEnd) Icons.Rounded.Close else Icons.Rounded.Add
            )
        }
        if (hasEnd) {
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1.55f)) {
                    LoveDateTimeField(
                        value = endDateText,
                        onValueChange = { endDateText = it; error = null },
                        placeholder = "2026-12-19",
                        icon = Icons.Rounded.CalendarMonth,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving && !deleting,
                        isError = endDateError != null
                    )
                    if (endDateError != null) FieldErrorText(endDateError)
                }
                Column(modifier = Modifier.weight(0.9f)) {
                    LoveDateTimeField(
                        value = endTimeText,
                        onValueChange = { endTimeText = it; error = null },
                        placeholder = "16:00",
                        icon = Icons.Rounded.Schedule,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving && !deleting,
                        isError = endTimeError != null,
                        isTime = true
                    )
                    if (endTimeError != null) FieldErrorText(endTimeError)
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("自定义时长", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("$minutesInt 分钟", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = minutesInt.toFloat(),
                    onValueChange = { value ->
                        if (!saving && !deleting) {
                            durationMinutes = value.roundToInt().coerceIn(0, RecordRules.MAX_CUSTOM_MINUTES).toFloat()
                            error = null
                        }
                    },
                    enabled = !saving && !deleting,
                    valueRange = 0f..RecordRules.MAX_CUSTOM_MINUTES.toFloat(),
                    steps = RecordRules.MAX_CUSTOM_MINUTES - 1,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("0 分钟", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("90 分钟", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        LoveCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(14.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("时长", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (previewDurationSeconds != null && localValidation == null) formatDuration(previewDurationSeconds) else "—",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("结束", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (computedEnd != null && localValidation == null) computedEnd.toLocalDateTime().formatFull() else "—",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End
                )
            }
        }
        val shownError = error ?: localValidation
        if (shownError != null) {
            Spacer(Modifier.height(10.dp))
            Text(shownError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (editing != null) {
                SoftButton(
                    text = if (deleting) "删除中…" else "删除",
                    onClick = { if (!deleting && !saving) confirmDelete = true },
                    enabled = !saving && !deleting,
                    icon = Icons.Rounded.DeleteOutline,
                    contentColor = MaterialTheme.colorScheme.error,
                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
                )
            }
            PrimaryButton(
                text = if (saving) "正在保存…" else if (editing == null) "保存记录" else "保存修改",
                onClick = {
                    if (saving || deleting) return@PrimaryButton
                    error = null
                    if (!inputsValid || localValidation != null) {
                        error = localValidation ?: "请先修正日期或时间输入"
                        return@PrimaryButton
                    }
                    val st = startedAt ?: return@PrimaryButton
                    val ce = computedEnd ?: return@PrimaryButton
                    saving = true
                    vm.saveManualRecord(
                        editingId = editing?.id,
                        protection = protection,
                        startedAt = st,
                        endedAt = ce,
                        explicitEnd = hasEnd
                    ) { err ->
                        saving = false
                        if (err == null) {
                            onSaved()
                        } else error = err
                    }
                },
                enabled = !saving && !deleting && inputsValid && localValidation == null,
                modifier = if (editing == null) Modifier.fillMaxWidth() else Modifier.weight(1f)
            )
        }
        TextButton(onClick = dismissSheet, enabled = !saving && !deleting, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (confirmDelete && editing != null) {
        ConfirmDialog(
            title = "删除这条亲密记录？",
            message = "将删除 ${editing.startedAt.toLocalDateTime().formatFull()} 开始的记录，删除后无法恢复。",
            confirmLabel = if (deleting) "正在删除…" else "删除",
            destructive = true,
            confirmEnabled = !deleting,
            onConfirm = {
                if (deleting) return@ConfirmDialog
                deleting = true
                error = null
                vm.deleteSexRecord(editing.id) { err ->
                    deleting = false
                    confirmDelete = false
                    if (err == null) onSaved() else error = err
                }
            },
            onDismiss = { if (!deleting) confirmDelete = false }
        )
    }
}

@Composable
fun SexDetailSheet(
    record: SexRecord,
    onDismiss: () -> Unit
) {
    LoveSheet(onDismiss = onDismiss, scrim = false) {
        Text("亲密记录详情", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        LoveCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
            LabelValueRow("开始时间", record.startedAt.toLocalDateTime().formatFull())
            LabelValueRow("结束时间", record.endedAt.toLocalDateTime().formatFull())
            LabelValueRow("时长", formatDuration(record.durationSeconds))
            LabelValueRow(
                "方式",
                record.protection.label,
                leading = { ProtectionIcon(record.protection, size = 17.dp) }
            )
            LabelValueRow(
                "来源", when (record.source) {
                    SexSource.TIMER -> "计时保存"
                    SexSource.MANUAL_END -> "按起止时间补录"
                    SexSource.MANUAL_DURATION -> "按自定义时长补录"
                }
            )
        }
    }
}
