package com.lovelog.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image as FoundationImage
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lovelog.app.AppViewModel
import com.lovelog.app.model.AppData
import com.lovelog.app.model.AppSettings
import com.lovelog.app.model.PaletteMode
import com.lovelog.app.model.ThemeMode
import java.util.Locale
import kotlin.math.roundToInt

private val presetAccents = listOf(
    0xFFC2185B.toInt(), 0xFFE0457B.toInt(), 0xFF9B3FC4.toInt(), 0xFF6B5CE7.toInt(),
    0xFF3A7BD5.toInt(), 0xFF0E9AA7.toInt(), 0xFF2E9E6B.toInt(), 0xFFE08A1E.toInt(),
    0xFFB45A3C.toInt(), 0xFF8D6E63.toInt(), 0xFF4E6A8A.toInt(), 0xFFC7476B.toInt()
)

/** 主题二级页：外观模式、主题配色、自定义颜色、透明度与自定义背景。 */
@Composable
fun ThemeScreen(
    vm: AppViewModel,
    data: AppData,
    backgroundBitmap: Bitmap?,
    onPickBackground: () -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp
) {
    val settings = data.settings
    val scheme = MaterialTheme.colorScheme
    val palette = LocalLovePalette.current
    var confirmClearBackground by remember { mutableStateOf(false) }
    var transparencyDraft by remember(settings.backgroundOpacity, settings.backgroundFile) {
        mutableFloatStateOf((1f - settings.backgroundOpacity).coerceIn(0f, 1f))
    }
    val hasBackground = settings.backgroundFile != null

    BounceScrollContainer(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 124.dp + bottomInset),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        item(key = "header") { BackHeader(title = "主题", onBack = onBack) }

        item(key = "appearance") {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SettingsHeader(icon = Icons.Rounded.Palette, title = "外观模式")
                Spacer(Modifier.height(12.dp))
                SegmentedControl(
                    options = ThemeMode.values().map { it.label },
                    selectedIndex = settings.themeMode.ordinal,
                    onSelect = { vm.setThemeMode(ThemeMode.values()[it]) }
                )

                Spacer(Modifier.height(18.dp))
                SettingsHeader(icon = Icons.Rounded.ColorLens, title = "主题配色")
                Spacer(Modifier.height(12.dp))
                SegmentedControl(
                    options = PaletteMode.values().map { it.label },
                    selectedIndex = settings.paletteMode.ordinal,
                    onSelect = { vm.setPaletteMode(PaletteMode.values()[it]) }
                )
                if (settings.paletteMode == PaletteMode.CUSTOM) {
                    Spacer(Modifier.height(14.dp))
                    AccentPicker(vm = vm, settings = settings)
                }

                Spacer(Modifier.height(16.dp))
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.cardBorder))
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("减少透明度", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface, fontWeight = FontWeight.Medium)
                    }
                    Switch(
                        checked = settings.reduceTransparency,
                        onCheckedChange = { vm.setReduceTransparency(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = scheme.primary, checkedThumbColor = scheme.onPrimary)
                    )
                }
            }
        }

        item(key = "background") {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SettingsHeader(icon = Icons.Rounded.Image, title = "自定义背景")
                if (hasBackground) {
                    Spacer(Modifier.height(12.dp))
                    if (backgroundBitmap != null) {
                        Box(modifier = Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(12.dp))) {
                            FoundationImage(
                                bitmap = backgroundBitmap.asImageBitmap(),
                                contentDescription = "当前自定义背景预览",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "背景透明度",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${(transparencyDraft * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = transparencyDraft,
                        onValueChange = { transparencyDraft = it.coerceIn(0f, 1f) },
                        onValueChangeFinished = { vm.setBackgroundOpacity(1f - transparencyDraft.coerceIn(0f, 1f)) },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = scheme.primary, activeTrackColor = scheme.primary)
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoftButton(
                            text = "更换背景",
                            onClick = onPickBackground,
                            icon = Icons.Rounded.Refresh,
                            modifier = Modifier.weight(1f).height(46.dp)
                        )
                        OutlinedSoftButton(
                            text = "清除背景",
                            onClick = { confirmClearBackground = true },
                            contentColor = scheme.error,
                            modifier = Modifier.weight(1f).height(46.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                    SoftButton(
                        text = "选择背景图片",
                        onClick = onPickBackground,
                        icon = Icons.Rounded.Image,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    )
                }
            }
        }

    }
    }

    if (confirmClearBackground) {
        ConfirmDialog(
            title = "清除自定义背景？",
            message = "清除后将恢复默认背景，当前图片会从应用中删除，亲密与经期记录不会被修改。",
            confirmLabel = "清除背景",
            destructive = true,
            onConfirm = {
                confirmClearBackground = false
                vm.clearBackground { error -> onMessage(error ?: "已清除自定义背景") }
            },
            onDismiss = { confirmClearBackground = false }
        )
    }
}

@Composable
private fun AccentPicker(vm: AppViewModel, settings: AppSettings) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberLoveHaptics()
    val hsv = remember(settings.customAccentArgb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(settings.customAccentArgb, it) }
    }
    var hue by remember(settings.customAccentArgb) { mutableFloatStateOf(hsv[0]) }
    var saturation by remember(settings.customAccentArgb) { mutableFloatStateOf(hsv[1].coerceAtLeast(0.25f)) }
    var brightness by remember(settings.customAccentArgb) { mutableFloatStateOf(hsv[2].coerceAtLeast(0.35f)) }

    fun applyDraft() {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue % 360f, saturation.coerceIn(0.25f, 1f), brightness.coerceIn(0.35f, 1f)))
        vm.setCustomAccent(argb)
    }

    Column {
        presetAccents.chunked(6).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { argb ->
                    val selected = settings.customAccentArgb == argb
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .then(if (selected) Modifier.border(2.dp, scheme.onSurface, CircleShape) else Modifier)
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .clickable(role = Role.Button) {
                                haptics.tick()
                                vm.setCustomAccent(argb)
                            }
                            .semantics { contentDescription = "选择自定义颜色 #%06X".format(Locale.US, argb and 0xFFFFFF) }
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue % 360f, saturation.coerceIn(0.25f, 1f), brightness.coerceIn(0.35f, 1f)))))
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "自定义取色 #%06X".format(Locale.US, settings.customAccentArgb and 0xFFFFFF),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
        }
        HueSatValSlider("色相", hue, 0f..360f, { hue = it }, { applyDraft() })
        HueSatValSlider("饱和度", saturation.coerceIn(0.25f, 1f), 0.25f..1f, { saturation = it }, { applyDraft() })
        HueSatValSlider("明度", brightness.coerceIn(0.35f, 1f), 0.35f..1f, { brightness = it }, { applyDraft() })
    }
}

@Composable
private fun HueSatValSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.width(42.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = scheme.primary, activeTrackColor = scheme.primary)
        )
        Text(
            if (range.endInclusive > 10f) "${value.roundToInt()}°" else "${(value * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(38.dp)
        )
    }
}
