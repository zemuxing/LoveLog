package com.lovelog.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lovelog.app.AppViewModel
import com.lovelog.app.model.ActiveTimer
import com.lovelog.app.model.Protection
import com.lovelog.app.model.TimerStage
import com.lovelog.app.model.formatFull
import com.lovelog.app.model.formatTimerClock
import com.lovelog.app.model.stageOrLegacy
import com.lovelog.app.model.toLocalDateTime
import kotlinx.coroutines.delay

/**
 * 计时器全屏页。
 * READY：只有“开始计时”；RUNNING：暂停 / 结束计时；
 * PAUSED：继续 / 结束计时 / 不要这次记录；FINISHED：时间冻结，选择方式并保存或不保存。
 */
@Composable
fun FullScreenTimer(
    vm: AppViewModel,
    timer: ActiveTimer,
    backgroundBitmap: Bitmap? = null,
    backgroundOpacity: Float = 1f,
    onMinimize: () -> Unit,
    onSaved: () -> Unit,
    onDiscarded: () -> Unit
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberLoveHaptics()
    val stage = timer.stageOrLegacy()
    val ready = stage == TimerStage.READY
    val running = stage == TimerStage.RUNNING
    val paused = stage == TimerStage.PAUSED
    val finished = stage == TimerStage.FINISHED
    val dark = palette.dark
    var selectedProtection by remember(timer.startedAt) { mutableStateOf(Protection.CONDOM) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val now by produceState(initialValue = System.currentTimeMillis(), timer.startedAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(250L)
        }
    }
    val elapsedMs = when {
        ready -> 0L
        running -> (now - timer.startedAt - timer.pausedTotalMs).coerceAtLeast(0L)
        else -> ((timer.pausedAt ?: now) - timer.startedAt - timer.pausedTotalMs).coerceAtLeast(0L)
    }
    val elapsedSeconds = elapsedMs / 1000L
    val statusText = when (stage) {
        TimerStage.READY -> "准备开始"
        TimerStage.RUNNING -> "计时中"
        TimerStage.PAUSED -> "已暂停"
        TimerStage.FINISHED -> "已结束"
    }
    val statusColor = if (running) palette.accent else scheme.onSurfaceVariant

    fun finishTimer() {
        if (busy || finished || ready) return
        error = null
        busy = true
        vm.finishTimer { err ->
            busy = false
            if (err != null) error = err
        }
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        BackHandler(onBack = { if (!busy) onMinimize() })
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.apply {
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                setDimAmount(0f)
                clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            LoveBackground(palette = palette, backgroundBitmap = backgroundBitmap, opacity = backgroundOpacity)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                palette.accent.copy(alpha = if (dark) 0.20f else 0.12f),
                                Color.Transparent,
                                palette.intimacy.copy(alpha = if (dark) 0.16f else 0.10f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(palette.cardSolid.copy(alpha = if (dark) 0.72f else 0.62f))
                            .clickable(role = Role.Button) {
                                if (!busy) {
                                    haptics.tick()
                                    onMinimize()
                                }
                            }
                            .semantics { contentDescription = "最小化计时" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = scheme.onSurface,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = "亲密计时",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.size(44.dp))
                }

                GlassCard(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
                    shape = RoundedCornerShape(28.dp),
                    padding = PaddingValues(horizontal = 20.dp, vertical = 24.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = formatTimerClock(elapsedSeconds),
                            fontSize = 62.sp,
                            lineHeight = 68.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.sp,
                            color = scheme.onSurface,
                            maxLines = 1,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "开始时间  ${timer.startedAt.toLocalDateTime().formatFull()}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (finished) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "结束时间  ${(timer.pausedAt ?: now).toLocalDateTime().formatFull()}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                GlassCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 22.dp),
                    shape = RoundedCornerShape(26.dp),
                    padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
                ) {
                    if (ready) {
                        PrimaryButton(
                            text = if (busy) "正在开始…" else "开始计时",
                            icon = Icons.Rounded.PlayArrow,
                            enabled = !busy,
                            onClick = {
                                if (!busy) {
                                    haptics.tick()
                                    error = null
                                    busy = true
                                    vm.beginTimer { err ->
                                        busy = false
                                        error = err
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!error.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.error, textAlign = TextAlign.Center)
                        }
                    } else if (!finished) {
                        if (running) {
                            PrimaryButton(
                                text = "暂停",
                                icon = Icons.Rounded.Pause,
                                enabled = !busy,
                                onClick = {
                                    if (!busy) {
                                        haptics.tick()
                                        error = null
                                        busy = true
                                        vm.pauseTimer { err ->
                                            busy = false
                                            error = err
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            PrimaryButton(
                                text = "继续计时",
                                icon = Icons.Rounded.PlayArrow,
                                enabled = !busy,
                                onClick = {
                                    if (!busy) {
                                        haptics.tick()
                                        error = null
                                        busy = true
                                        vm.resumeTimer { err ->
                                            busy = false
                                            error = err
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedSoftButton(
                            text = "结束计时",
                            icon = Icons.Rounded.Stop,
                            enabled = !busy,
                            onClick = { finishTimer() },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (paused) {
                            Spacer(Modifier.height(6.dp))
                            TextButton(
                                onClick = { if (!busy) { haptics.tick(); showDiscardConfirm = true } },
                                enabled = !busy
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, tint = scheme.error, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("不要这次记录", color = scheme.error, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (!error.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.error, textAlign = TextAlign.Center)
                        }
                    } else {
                        Text(
                            text = "本次方式",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        )
                        ProtectionPills(
                            selectedLabel = selectedProtection.label,
                            options = Protection.values().map { it.label },
                            onSelect = { label ->
                                if (!busy) selectedProtection = Protection.values().first { it.label == label }
                            }
                        )
                        Spacer(Modifier.height(14.dp))
                        if (!error.isNullOrBlank()) {
                            Text(
                                text = error.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        PrimaryButton(
                            text = if (busy) "保存中…" else "保存记录",
                            icon = Icons.Rounded.Save,
                            enabled = !busy,
                            onClick = {
                                if (!busy) {
                                    haptics.tick()
                                    error = null
                                    busy = true
                                    vm.stopTimer(
                                        protection = selectedProtection,
                                        endedAtOverride = timer.pausedAt
                                    ) { err ->
                                        busy = false
                                        if (err == null) {
                                            onSaved()
                                        } else error = err
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = {
                                if (!busy) {
                                    haptics.tick()
                                    showDiscardConfirm = true
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = scheme.error, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("不保存记录", color = scheme.error, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (showDiscardConfirm) {
                ConfirmDialog(
                    title = "不要这次记录？",
                    message = "本次计时将被放弃，不会写入任何记录。",
                    confirmLabel = "不要这次记录",
                    destructive = true,
                    dismissLabel = "继续保留",
                    onConfirm = {
                        showDiscardConfirm = false
                        if (!busy) {
                            error = null
                            busy = true
                            vm.discardTimer { err ->
                                busy = false
                                if (err == null) onDiscarded() else error = err
                            }
                        }
                    },
                    onDismiss = { showDiscardConfirm = false }
                )
            }
        }
    }
}

internal fun ActiveTimer.elapsedSecondsAt(now: Long): Long =
    when (stageOrLegacy()) {
        TimerStage.READY -> 0L
        TimerStage.RUNNING -> ((now - startedAt - pausedTotalMs).coerceAtLeast(0L)) / 1000L
        else -> (((pausedAt ?: now) - startedAt - pausedTotalMs).coerceAtLeast(0L)) / 1000L
    }

/** 记录方式选择卡：默认戴套，可手动切换。 */
@Composable
fun ProtectionChoiceSheet(
    title: String,
    confirmLabel: String,
    initialProtection: Protection = Protection.CONDOM,
    icon: ImageVector = Icons.Rounded.PlayArrow,
    onConfirm: (Protection) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var selected by remember(initialProtection) { mutableStateOf(initialProtection) }
    LoveSheet(onDismiss = onDismiss, scrim = true) {
        val dismissSheet = LocalLoveSheetDismiss.current
        Text(text = title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = scheme.onSurface)
        Spacer(Modifier.height(16.dp))
        Text(text = "本次方式", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        ProtectionPills(
            selectedLabel = selected.label,
            options = Protection.values().map { it.label },
            onSelect = { label -> selected = Protection.values().first { it.label == label } }
        )
        Spacer(Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedSoftButton(text = "取消", onClick = dismissSheet, modifier = Modifier.weight(1f))
            PrimaryButton(text = confirmLabel, icon = icon, onClick = { onConfirm(selected) }, modifier = Modifier.weight(1f))
        }
    }
}
