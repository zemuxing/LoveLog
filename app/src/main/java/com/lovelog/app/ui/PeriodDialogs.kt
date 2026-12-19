package com.lovelog.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lovelog.app.AppViewModel
import com.lovelog.app.data.PeriodInfo
import com.lovelog.app.model.PeriodRecord
import com.lovelog.app.model.formatFull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Create or edit a period. A missing end date means the period is still ongoing; it can be
 * finished from the calendar page or by editing later.
 */
@Composable
fun PeriodEditorSheet(
    vm: AppViewModel,
    editing: PeriodRecord?,
    presetStart: LocalDate? = null,
    presetEnd: LocalDate? = null,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { LocalDate.now() }
    val haptics = rememberLoveHaptics()
    val initialStart = editing?.startDate ?: presetStart ?: today
    val initialEnd = editing?.endDate ?: presetEnd ?: today
    var startText by remember(editing?.id, presetStart, presetEnd) { mutableStateOf(initialStart.toInputText()) }
    var hasEnd by remember(editing?.id, presetStart, presetEnd) {
        mutableStateOf(editing?.endDate != null || presetEnd != null)
    }
    var endText by remember(editing?.id, presetStart, presetEnd) {
        mutableStateOf(initialEnd.toInputText())
    }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val startDate = parseDateInput(startText)
    val endDate = parseDateInput(endText)
    val startError = if (startDate == null) "请输入有效日期，例如 2026-12-19" else null
    val endError = if (hasEnd && endDate == null) "请输入有效日期，例如 2026-12-19" else null
    val validation: String? = if (startDate == null || (hasEnd && endDate == null)) null else when {
        startDate.isAfter(today) -> "开始日期不能晚于今天"
        hasEnd && endDate!!.isBefore(startDate) -> "结束日期不能早于开始日期"
        hasEnd && endDate!!.isAfter(today) -> "结束日期不能晚于今天"
        else -> null
    }
    val inputsValid = startDate != null && (!hasEnd || endDate != null)

    LoveSheet(onDismiss = { if (!saving) onDismiss() }) {
        Text(
            text = if (editing == null) "记录经期" else "编辑经期",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(16.dp))

        Text("开始日期", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        LoveDateTimeField(
            value = startText,
            onValueChange = {
                startText = it
                error = null
            },
            placeholder = "例如 2026-12-19",
            icon = Icons.Rounded.CalendarMonth,
            modifier = Modifier.fillMaxWidth(),
            isError = startError != null
        )
        if (startError != null) FieldErrorText(startError)
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("填写结束日期", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (hasEnd) "已结束，按开始至结束日期统计" else "尚未结束，可稍后在日历页一键结束",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = hasEnd,
                onCheckedChange = { checked ->
                    haptics.tick()
                    if (checked) {
                        // 开启后给出今天作为默认文本，仍可手动改成实际结束日期。
                        endText = today.toInputText()
                    }
                    hasEnd = checked
                    error = null
                }
            )
        }

        if (hasEnd) {
            Spacer(Modifier.height(12.dp))
            Text("结束日期", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            LoveDateTimeField(
                value = endText,
                onValueChange = {
                    endText = it
                    error = null
                },
                placeholder = "例如 2026-12-19",
                icon = Icons.Rounded.CalendarMonth,
                modifier = Modifier.fillMaxWidth(),
                isError = endError != null
            )
            if (endError != null) FieldErrorText(endError)
            Spacer(Modifier.height(8.dp))
            if (startDate != null && endDate != null && !endDate.isBefore(startDate)) {
                Text(
                    text = "经期时长 ${(endDate.toEpochDay() - startDate.toEpochDay() + 1).coerceAtLeast(0)} 天",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val shownError = error ?: validation
        if (shownError != null) {
            Spacer(Modifier.height(14.dp))
            InfoBanner(
                text = shownError,
                icon = Icons.Rounded.ErrorOutline,
                tint = MaterialTheme.colorScheme.error
            )
        }

        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editing != null) {
                SoftButton(
                    text = "删除",
                    onClick = { confirmDelete = true },
                    enabled = !saving,
                    icon = Icons.Rounded.DeleteOutline,
                    contentColor = MaterialTheme.colorScheme.error,
                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
                )
            }
            PrimaryButton(
                text = if (saving) "保存中…" else "保存",
                onClick = {
                    if (!inputsValid || validation != null) {
                        error = validation ?: "请先修正日期输入"
                        return@PrimaryButton
                    }
                    error = null
                    saving = true
                    vm.savePeriod(editing?.id, startDate!!, if (hasEnd) endDate else null) { err ->
                        saving = false
                        if (err != null) error = err else onSaved()
                    }
                },
                enabled = !saving && inputsValid && validation == null,
                icon = Icons.Rounded.Save,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(4.dp))
    }

    if (confirmDelete && editing != null) {
        ConfirmDialog(
            title = "删除这条经期记录？",
            message = "将删除 ${editing.startDate.formatFull()} 开始的经期记录，此操作不可撤销，且不会自动保留副本。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                saving = true
                vm.deletePeriod(editing.id) { err ->
                    saving = false
                    if (err != null) error = err else onSaved()
                }
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
fun PeriodDetailSheet(
    record: PeriodRecord,
    info: PeriodInfo?,
    today: LocalDate,
    onDismiss: () -> Unit
) {
    val end = record.endDate
    val duration = end?.let { ChronoUnit.DAYS.between(record.startDate, it).toInt() + 1 }
    LoveSheet(scrim = false, onDismiss = {
        onDismiss()
    }) {
        Text(
            text = "经期详情",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(12.dp))
        LoveCard(modifier = Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
            LabelValueRow("开始日期", record.startDate.formatFull())
            LabelValueRow("结束日期", end?.formatFull() ?: "进行中")
            LabelValueRow(
                "持续天数",
                when {
                    duration != null -> "$duration 天"
                    record.startDate.isAfter(today) -> "—"
                    else -> "进行中 · 已 ${ChronoUnit.DAYS.between(record.startDate, today).toInt() + 1} 天"
                }
            )
            LabelValueRow("状态", if (end == null) "进行中" else "已结束")
            LabelValueRow("距上次周期", info?.intervalFromPrevious?.let { "$it 天" } ?: "首次记录")
        }
    }
}
