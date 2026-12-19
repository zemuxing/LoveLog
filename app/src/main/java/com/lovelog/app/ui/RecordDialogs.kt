package com.lovelog.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lovelog.app.AppViewModel
import com.lovelog.app.data.RecordRules
import com.lovelog.app.model.ActiveTimer
import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.SexSource
import com.lovelog.app.model.atTimeMillis
import com.lovelog.app.model.formatDuration
import com.lovelog.app.model.formatFull
import com.lovelog.app.model.formatTime
import com.lovelog.app.model.formatTimerClock
import com.lovelog.app.model.toLocalDate
import com.lovelog.app.model.toLocalDateTime
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

@Composable
fun AddChoiceSheet(
    onStartTimer: () -> Unit,
    onManual: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalLovePalette.current
    LoveSheet(onDismiss = onDismiss) {
        Text("记录这一刻", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text("选择一种方式开始", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        ChoiceCard(
            icon = Icons.Rounded.Timer,
            title = "开始计时",
            subtitle = "现在开始，停止时自动保存起止时间与时长",
            tint = palette.accent,
            onClick = onStartTimer
        )
        Spacer(Modifier.height(10.dp))
        ChoiceCard(
            icon = Icons.Rounded.EditCalendar,
            title = "记录一次",
            subtitle = "补记已经发生的亲密时刻，可选择时间与时长",
            tint = palette.accent,
            onClick = onManual
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ChoiceCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit
) {
    LoveCard(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(16.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(50.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun TimerIntroSheet(
    vm: AppViewModel,
    onStarted: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalLovePalette.current
    var starting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LoveSheet(onDismiss = { if (!starting) onDismiss() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(11.dp)).background(palette.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Timer, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("开始计时", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                Text("确认后才会开始计时", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        InfoBanner(
            text = "点击下方「开始计时」后开始计时，离开页面也会在后台继续。停止计时后再选择本次方式并保存。",
            icon = Icons.Rounded.Timer,
            tint = palette.accent
        )
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(
            text = if (starting) "正在开始…" else "开始计时",
            onClick = {
                if (starting) return@PrimaryButton
                starting = true
                error = null
                vm.startTimer { err ->
                    starting = false
                    if (err == null) onStarted() else error = err
                }
            },
            enabled = !starting,
            icon = Icons.Rounded.PlayArrow
        )
        TextButton(
            onClick = onDismiss,
            enabled = !starting,
            modifier = Modifier.fillMaxWidth().height(46.dp)
        ) {
            Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TimerPanelSheet(
    vm: AppViewModel,
    timer: ActiveTimer,
    onDismiss: () -> Unit
) {
    val palette = LocalLovePalette.current
    val now by produceState(initialValue = System.currentTimeMillis(), timer.startedAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(500L)
        }
    }
    var stoppedAt by remember(timer.startedAt) { mutableStateOf<Long?>(null) }
    val stopped = stoppedAt != null
    val elapsed = (((stoppedAt ?: now) - timer.startedAt) / 1000L).coerceAtLeast(0L)
    var selectedProtection by remember(timer.startedAt) { mutableStateOf(Protection.CONDOM) }
    var saving by remember(timer.startedAt) { mutableStateOf(false) }
    var error by remember(timer.startedAt) { mutableStateOf<String?>(null) }

    LoveSheet(onDismiss = { if (!saving) onDismiss() }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlowDot(palette.accent)
            Text(
                text = if (stopped) "计时已停止" else "计时中",
                style = MaterialTheme.typography.titleMedium,
                color = palette.accent
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = formatTimerClock(elapsed),
            style = MaterialTheme.typography.displaySmall.copy(fontSize = MaterialTheme.typography.displaySmall.fontSize * 1.35f),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (stoppedAt != null) "停止于 ${stoppedAt!!.toLocalDateTime().formatFull()}" else "开始于 ${timer.startedAt.toLocalDateTime().formatFull()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(16.dp))
        if (!stopped) {
            InfoBanner(
                text = "点击「停止计时」后时间立即定格，再选择本次方式并保存。",
                icon = Icons.Rounded.Timer,
                tint = palette.accent
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = "停止计时",
                onClick = {
                    stoppedAt = maxOf(System.currentTimeMillis(), timer.startedAt)
                    error = null
                },
                enabled = !saving,
                icon = Icons.Rounded.Stop
            )
            TextButton(
                onClick = onDismiss,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("收起，后台继续计时", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Text(
                text = "本次方式",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            ProtectionPills(
                selectedLabel = selectedProtection.label,
                options = Protection.entries.map { it.label },
                onSelect = { label ->
                    selectedProtection = Protection.entries.firstOrNull { it.label == label } ?: Protection.CONDOM
                    error = null
                }
            )
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = if (saving) "正在保存…" else "保存这次记录",
                onClick = {
                    if (saving) return@PrimaryButton
                    val protection = selectedProtection
                    val endedAt = stoppedAt ?: return@PrimaryButton
                    saving = true
                    error = null
                    vm.stopTimer(protection, endedAtOverride = endedAt) { err ->
                        saving = false
                        if (err == null) onDismiss() else error = err
                    }
                },
                enabled = !saving,
                icon = Icons.Rounded.Check
            )
            TextButton(
                onClick = {
                    if (!saving) {
                        stoppedAt = null
                        selectedProtection = Protection.CONDOM
                        error = null
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("继续计时", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
