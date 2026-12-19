package com.lovelog.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import com.lovelog.app.model.Protection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalLoveSheetDismiss = staticCompositionLocalOf<() -> Unit> { {} }

/** Miuix 风格：纯净中性底色；设置自定义背景时才绘制图片，并覆盖轻微中性蒙层保证可读性。 */
@Composable
fun LoveBackground(
    palette: LovePalette,
    backgroundBitmap: Bitmap?,
    opacity: Float,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (backgroundBitmap != null && opacity > 0.001f) {
            Image(
                bitmap = backgroundBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(opacity.coerceIn(0f, 1f))
            )
            Box(
                Modifier.fillMaxSize().background(
                    palette.backgroundBottom.copy(alpha = if (palette.reduceTransparency) 0.70f else 0.30f)
                )
            )
        }
    }
}

@Composable
fun LoveCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    SolidCard(modifier, padding, shape, onClick, onLongClick, content)
}

@Composable
internal fun loveGlassBrush(palette: LovePalette): Brush {
    val (topAlpha, bottomAlpha) = when {
        palette.reduceTransparency -> if (palette.dark) 0.95f to 0.90f else 0.93f to 0.88f
        palette.dark -> 0.82f to 0.68f
        else -> 0.74f to 0.62f
    }
    return Brush.verticalGradient(
        listOf(
            palette.cardSolid.copy(alpha = topAlpha),
            palette.cardSolid.copy(alpha = bottomAlpha)
        )
    )
}

internal fun loveGlassRim(palette: LovePalette): Color {
    val alpha = when {
        palette.reduceTransparency -> if (palette.dark) 0.18f else 0.90f
        palette.dark -> 0.24f
        else -> 0.86f
    }
    return Color.White.copy(alpha = alpha)
}

/**
 * 浮层、菜单和轻量按钮使用的“浓玻璃”：模糊感来自渐变与高光描边，
 * 但底色更密，避免下方文字/图片透过时影响阅读。
 */
@Composable
internal fun loveFrostedGlassBrush(palette: LovePalette, tint: Float = 0f): Brush {
    val (topAlpha, bottomAlpha) = when {
        palette.reduceTransparency -> if (palette.dark) 0.995f to 0.985f else 0.99f to 0.98f
        palette.dark -> 0.975f to 0.94f
        else -> 0.985f to 0.945f
    }
    val accent = palette.scheme.primary
    val topBase = if (tint > 0f) lerp(palette.cardSolid, accent, tint) else palette.cardSolid
    val bottomBase = if (tint > 0f) lerp(palette.cardSolid, palette.scheme.surfaceVariant, tint * 0.6f) else palette.scheme.surfaceVariant
    return Brush.verticalGradient(
        listOf(
            topBase.copy(alpha = topAlpha),
            bottomBase.copy(alpha = bottomAlpha)
        )
    )
}

/** 经期页右上角等轻量入口使用的玻璃按钮，保留 46dp 的触控高度与主题色文字。 */
@Composable
fun GlassSoftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val palette = LocalLovePalette.current
    val haptics = rememberLoveHaptics()
    val shape = RoundedCornerShape(14.dp)
    val content = palette.scheme.primary
    Row(
        modifier = modifier
            .heightIn(min = 46.dp)
            .shadow(
                6.dp,
                shape,
                clip = false,
                ambientColor = palette.accent.copy(alpha = 0.24f),
                spotColor = Color.Black.copy(alpha = 0.10f)
            )
            .clip(shape)
            .background(loveFrostedGlassBrush(palette, tint = 0.10f))
            .border(1.dp, loveGlassRim(palette), shape)
            .clickable(enabled = enabled, role = Role.Button) {
                if (enabled) {
                    haptics.tick()
                    onClick()
                }
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    shape: RoundedCornerShape = RoundedCornerShape(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalLovePalette.current
    Column(
        modifier = modifier
            .clip(shape)
            .background(loveGlassBrush(palette))
            .border(1.dp, loveGlassRim(palette), shape)
            .padding(padding),
        content = content
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SolidCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalLovePalette.current
    val haptics = rememberLoveHaptics()
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val interaction = remember { MutableInteractionSource() }
    val base = modifier
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .clip(shape)
        .background(loveGlassBrush(palette))
        .border(1.dp, loveGlassRim(palette), shape)
    val clickable = if (onClick != null || onLongClick != null) {
        base.combinedClickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClick = {
                haptics.tick()
                scope.launch {
                    scale.animateTo(1.035f, tween(85))
                    onClick?.invoke()
                    delay(70)
                    scale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow))
                }
            },
            onLongClick = onLongClick?.let { longAction ->
                {
                    haptics.press()
                    scope.launch {
                        scale.animateTo(1.025f, tween(80))
                        longAction()
                        delay(70)
                        scale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
            }
        )
    } else base
    Column(modifier = clickable.padding(padding), content = content)
}

@Composable
fun PageTitle(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    subtitleTrailing: (@Composable () -> Unit)? = null
) {
    val palette = LocalLovePalette.current
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = palette.scheme.primary,
            fontWeight = FontWeight.ExtraBold
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (subtitleTrailing != null) {
                    Spacer(Modifier.width(6.dp))
                    subtitleTrailing()
                }
            }
        }
    }
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) trailing()
    }
}

@Composable
fun SegmentedControl(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberLoveHaptics()
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier.weight(1f).heightIn(min = 42.dp).clip(RoundedCornerShape(9.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = {
                        haptics.tick()
                        onSelect(index)
                    })
                    .padding(horizontal = 4.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label, style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    methodProtection: Protection? = null
) {
    val haptics = rememberLoveHaptics()
    val shape = RoundedCornerShape(10.dp)
    val container = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        modifier = modifier.heightIn(min = 46.dp).clip(shape).background(container)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = {
                haptics.tick()
                onClick()
            })
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (methodProtection != null) {
                ProtectionIcon(methodProtection, size = 17.dp)
                Spacer(Modifier.width(5.dp))
            }
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = if (selected) accent else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        }
    }
}

/**
 * 记录方式图标：空心爱心＝无套，带对勾的盾牌＝戴套，半实心爱心＝混合。
 * 形状负责区分方式，颜色始终继承当前主题的方式色。
 */
@Composable
fun ProtectionIcon(
    protection: Protection,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    tint: Color = protectionColor(protection)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.105f
        when (protection) {
            Protection.UNPROTECTED -> drawPath(protectionHeartPath(w, h), tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            Protection.MIXED -> {
                val heart = protectionHeartPath(w, h)
                clipPath(heart) {
                    drawRect(tint, topLeft = Offset(w * 0.5f, 0f), size = Size(w * 0.5f, h))
                }
                drawPath(heart, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Protection.CONDOM -> {
                val shield = Path().apply {
                    moveTo(w * 0.500f, h * 0.1125f)
                    lineTo(w * 0.2146f, h * 0.2283f)
                    lineTo(w * 0.2146f, h * 0.4658f)
                    cubicTo(w * 0.2146f, h * 0.6492f, w * 0.3363f, h * 0.8104f, w * 0.500f, h * 0.875f)
                    cubicTo(w * 0.6637f, h * 0.8104f, w * 0.7854f, h * 0.6492f, w * 0.7854f, h * 0.4658f)
                    lineTo(w * 0.7854f, h * 0.2283f)
                    close()
                }
                drawPath(shield, tint)
                val check = Path().apply {
                    moveTo(w * 0.3479f, h * 0.4896f)
                    lineTo(w * 0.4500f, h * 0.5917f)
                    lineTo(w * 0.6521f, h * 0.3854f)
                }
                val checkColor = if (tint.luminance() > 0.46f) Color(0xFF23171B) else Color.White
                drawPath(check, checkColor, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

private fun protectionHeartPath(w: Float, h: Float): Path = Path().apply {
    moveTo(w * 0.500f, h * 0.850f)
    cubicTo(w * 0.405f, h * 0.775f, w * 0.181f, h * 0.635f, w * 0.181f, h * 0.406f)
    cubicTo(w * 0.181f, h * 0.274f, w * 0.292f, h * 0.1875f, w * 0.3958f, h * 0.1875f)
    cubicTo(w * 0.451f, h * 0.1875f, w * 0.495f, h * 0.237f, w * 0.500f, h * 0.291f)
    cubicTo(w * 0.505f, h * 0.237f, w * 0.549f, h * 0.1875f, w * 0.6042f, h * 0.1875f)
    cubicTo(w * 0.708f, h * 0.1875f, w * 0.819f, h * 0.274f, w * 0.819f, h * 0.406f)
    cubicTo(w * 0.819f, h * 0.635f, w * 0.595f, h * 0.775f, w * 0.500f, h * 0.850f)
    close()
}

@Composable
fun methodColorForLabel(label: String): Color {
    val palette = LocalLovePalette.current
    return when (label) {
        "无套" -> palette.methodUnprotected
        "混合" -> palette.methodMixed
        else -> palette.methodProtected
    }
}

@Composable
fun ProtectionPills(selectedLabel: String, options: List<String>, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { label ->
            val protection = Protection.entries.firstOrNull { it.label == label }
            ChoicePill(
                label = label, selected = label == selectedLabel, onClick = { onSelect(label) },
                modifier = Modifier.weight(1f),
                accent = protection?.let { methodColorForLabel(label) } ?: MaterialTheme.colorScheme.primary,
                methodProtection = protection
            )
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val haptics = rememberLoveHaptics()
    Button(
        onClick = { if (enabled) haptics.tick(); onClick() }, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 50.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun SoftButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null,
    contentColor: Color = MaterialTheme.colorScheme.primary, containerColor: Color = MaterialTheme.colorScheme.primaryContainer
) {
    val haptics = rememberLoveHaptics()
    Button(
        onClick = { if (enabled) haptics.tick(); onClick() }, enabled = enabled, modifier = modifier.heightIn(min = 46.dp), shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun OutlinedSoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, contentColor: Color = MaterialTheme.colorScheme.onSurface) {
    val haptics = rememberLoveHaptics()
    OutlinedButton(
        onClick = { if (enabled) haptics.tick(); onClick() }, enabled = enabled, modifier = modifier.heightIn(min = 46.dp), shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, caption: String? = null, accent: Color = MaterialTheme.colorScheme.primary) {
    val palette = LocalLovePalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(modifier = modifier.clip(shape).background(loveGlassBrush(palette)).border(1.dp, loveGlassRim(palette), shape).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(5.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = accent, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun InfoBanner(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, tint: Color = MaterialTheme.colorScheme.primary) {
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.10f)).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp).padding(top = 1.dp))
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, description: String, modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.primary) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(56.dp).clip(CircleShape).background(accent.copy(alpha = 0.11f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        Spacer(Modifier.height(5.dp))
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp, filled: Boolean = true, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(size).clip(CircleShape).background(if (filled) color else Color.Transparent).border(1.5.dp, color, CircleShape))
}

@Composable
fun LabelValueRow(label: String, value: String, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    Row(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(78.dp))
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            leading?.invoke()
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun LoveSheet(onDismiss: () -> Unit, scrim: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalLovePalette.current
    val haptics = rememberLoveHaptics()
    val maxHeight = (LocalConfiguration.current.screenHeightDp - 24).dp
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    var visible by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(Unit) { visible = true }
    LaunchedEffect(visible, closing) {
        if (!visible && closing) {
            delay(200)
            currentOnDismiss()
        }
    }
    val requestDismiss: () -> Unit = {
        if (!closing) {
            closing = true
            visible = false
            haptics.tick()
        }
    }
    Dialog(onDismissRequest = requestDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(onBack = requestDismiss)
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.apply {
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                setDimAmount(0f)
                clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            }
        }
        Box(
            modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (scrim) Color.Black.copy(alpha = if (palette.dark) 0.52f else 0.28f) else Color.Transparent)
                    .clickable(interactionSource = interaction, indication = null, onClick = requestDismiss)
            )
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.92f, animationSpec = tween(220)),
                exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.94f, animationSpec = tween(150))
            ) {
                val glassShape = RoundedCornerShape(28.dp)
                val topAlpha = if (palette.dark) 0.92f else 0.94f
                val bottomAlpha = if (palette.dark) 0.82f else 0.84f
                val glassBrush = Brush.verticalGradient(
                    listOf(
                        palette.cardSolid.copy(alpha = topAlpha),
                        palette.cardSolid.copy(alpha = bottomAlpha)
                    )
                )
                Column(
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxHeight)
                        .shadow(20.dp, glassShape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f))
                        .clip(glassShape)
                        .background(glassBrush)
                        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (palette.dark) 0.30f else 0.85f), palette.cardBorder.copy(alpha = 0.55f))), glassShape)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 18.dp)
                ) {
                    CompositionLocalProvider(LocalLoveSheetDismiss provides requestDismiss) {
                        content()
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    dismissLabel: String = "取消", destructive: Boolean = false, confirmEnabled: Boolean = true
) {
    val palette = LocalLovePalette.current
    val haptics = rememberLoveHaptics()
    val scheme = MaterialTheme.colorScheme
    val dark = palette.dark
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = onDismiss)
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.apply {
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                setDimAmount(0f)
                clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = if (dark) 0.34f else 0.14f),
                            Color.Black.copy(alpha = if (dark) 0.48f else 0.24f)
                        )
                    )
                )
                .imePadding()
                .padding(horizontal = 26.dp)
                .clickable(interactionSource = backdropInteraction, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            val cardShape = RoundedCornerShape(26.dp)
            val topAlpha = if (dark) 0.88f else 0.90f
            val bottomAlpha = if (dark) 0.76f else 0.80f
            val glassBrush = Brush.verticalGradient(
                listOf(
                    palette.cardSolid.copy(alpha = topAlpha),
                    palette.cardSolid.copy(alpha = bottomAlpha)
                )
            )
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .shadow(
                        24.dp,
                        cardShape,
                        ambientColor = Color.Black.copy(alpha = 0.20f),
                        spotColor = Color.Black.copy(alpha = 0.24f)
                    )
                    .clip(cardShape)
                    .background(glassBrush)
                    .border(
                        1.dp,
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (dark) 0.34f else 0.92f),
                                palette.cardBorder.copy(alpha = 0.58f)
                            )
                        ),
                        cardShape
                    )
                    .clickable(interactionSource = cardInteraction, indication = null, onClick = {})
                    .padding(horizontal = 24.dp, vertical = 22.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    lineHeight = 23.sp
                )
                Spacer(Modifier.height(22.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { haptics.tick(); onDismiss() },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(dismissLabel, color = scheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.width(8.dp))
                    val confirmColor = if (destructive) scheme.error else palette.accent
                    val disabledContent = scheme.onSurfaceVariant.copy(alpha = 0.45f)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(confirmColor.copy(alpha = if (confirmEnabled) (if (dark) 0.20f else 0.12f) else (if (dark) 0.08f else 0.06f)))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = confirmEnabled,
                                role = Role.Button
                            ) {
                                if (confirmEnabled) {
                                    haptics.tick()
                                    onConfirm()
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = confirmLabel,
                            color = if (confirmEnabled) confirmColor else disabledContent,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BackHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    val haptics = rememberLoveHaptics()
    val palette = LocalLovePalette.current
    Row(modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(role = Role.Button, onClick = { haptics.tick(); onBack() }).semantics { contentDescription = "返回" },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = palette.scheme.primary, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) trailing()
    }
}

@Composable
fun GlowDot(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(10.dp)) {
        drawCircle(color.copy(alpha = 0.22f), radius = size.minDimension / 2f)
        drawCircle(color, radius = size.minDimension / 4f)
    }
}
