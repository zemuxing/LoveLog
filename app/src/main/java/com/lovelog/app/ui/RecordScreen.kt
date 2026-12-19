package com.lovelog.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lovelog.app.model.ActiveTimer
import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.compactDuration
import com.lovelog.app.model.formatTime
import com.lovelog.app.model.toLocalDateTime
import java.time.YearMonth
import kotlin.math.roundToInt

@Composable
fun RecordScreen(
    records: List<SexRecord>,
    activeTimer: ActiveTimer?,
    onRecordClick: (SexRecord) -> Unit,
    onRecordEdit: (SexRecord) -> Unit = {},
    onMonthOverlayChanged: (Boolean) -> Unit = {},
    dismissMonthSignal: Int = 0,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp
) {
    val palette = LocalLovePalette.current
    val accent = palette.accent
    val listState = rememberLazyListState()
    val summaries = remember(records) { buildMonthSummaries(records) }
    val totalCount = records.size
    val totalDuration = records.sumOf { it.durationSeconds }
    val averageDuration = if (records.isEmpty()) 0L else totalDuration / records.size
    val longestDuration = records.maxOfOrNull { it.durationSeconds } ?: 0L
    val maxMonthDuration = summaries.maxOfOrNull { it.totalDuration }?.coerceAtLeast(1L) ?: 1L
    var openMonthKey by rememberSaveable { mutableStateOf<String?>(null) }
    var methodFilterKey by rememberSaveable { mutableStateOf<String?>(null) }
    var anchorRect by remember { mutableStateOf<Rect?>(null) }
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    val monthBounds = remember { mutableStateMapOf<YearMonth, Rect>() }
    val openMonth = openMonthKey?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
    val openSummary = openMonth?.let { month -> summaries.firstOrNull { it.yearMonth == month } }
    val monthOverlayVisible = openMonthKey != null && openSummary != null
    val methodFilter = methodFilterKey?.let { runCatching { Protection.valueOf(it) }.getOrNull() }
    val overlayVisible = monthOverlayVisible || methodFilter != null

    fun dismissMonth() {
        openMonthKey = null
        anchorRect = null
    }

    // 把浮层开关同步给外层：打开时收起会被浮层压住的 FAB 与计时胶囊；离开页面时自动关闭。
    LaunchedEffect(overlayVisible) {
        onMonthOverlayChanged(overlayVisible)
    }
    DisposableEffect(Unit) {
        onDispose { onMonthOverlayChanged(false) }
    }
    LaunchedEffect(dismissMonthSignal) {
        if (dismissMonthSignal != 0) {
            if (openMonthKey != null) dismissMonth()
            methodFilterKey = null
        }
    }

    // 按月明细是记录页内的浮层，不是独立页面；返回键只收起浮层，不能穿透到 Activity。
    BackHandler(enabled = overlayVisible) {
        if (monthOverlayVisible) dismissMonth() else methodFilterKey = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootBounds = it.boundsInWindow() }
    ) {
        BounceScrollContainer(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 128.dp + bottomInset),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            item(key = "title") {
                PageTitle(
                    title = "爱爱记录",
                    subtitle = "记录每一次心动",
                    subtitleTrailing = {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
            }
            item(key = "overview") {
                OverviewCard(
                    totalCount = totalCount,
                    totalDuration = totalDuration,
                    averageDuration = averageDuration,
                    longestDuration = longestDuration,
                    records = records,
                    accent = accent,
                    onProtectionClick = { protection ->
                        dismissMonth()
                        methodFilterKey = protection.name
                    }
                )
            }
            if (summaries.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.FavoriteBorder,
                        title = "还没有记录",
                        description = "点右下角 + 记录",
                        accent = accent
                    )
                }
            } else {
                items(summaries.chunked(2), key = { row -> "month_row_${row.joinToString("_") { it.yearMonth.toString() }}" }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { summary ->
                            MonthSummaryCard(
                                summary = summary,
                                maxDuration = maxMonthDuration,
                                accent = accent,
                                modifier = Modifier
                                    .weight(1f)
                                    .onGloballyPositioned { coordinates ->
                                        monthBounds[summary.yearMonth] = coordinates.boundsInWindow()
                                    },
                onClick = {
                    methodFilterKey = null
                    anchorRect = monthBounds[summary.yearMonth]
                    openMonthKey = summary.yearMonth.toString()
                }
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            }
        }

        LazyScrollIndicator(
            listState = listState,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(top = 36.dp, end = 2.dp, bottom = 118.dp + bottomInset),
            enabled = !overlayVisible
        )

        MonthDetailOverlay(
            summary = if (monthOverlayVisible) openSummary else null,
            anchorRect = anchorRect,
            rootBounds = rootBounds,
            bottomInset = bottomInset,
            onDismiss = { dismissMonth() },
            onRecordClick = { record ->
                dismissMonth()
                onRecordClick(record)
            },
            onRecordLongClick = { record ->
                dismissMonth()
                onRecordEdit(record)
            }
        )
        methodFilter?.let { protection ->
            val matching = remember(records, protection) { records.filter { it.protection == protection } }
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(120))
            ) {
                ProtectionRecordsPopover(
                    protection = protection,
                    records = matching,
                    onRecordClick = { record ->
                        methodFilterKey = null
                        onRecordClick(record)
                    },
                    onRecordLongClick = { record ->
                        methodFilterKey = null
                        onRecordEdit(record)
                    },
                    onDismiss = { methodFilterKey = null }
                )
            }
        }
    }
}

@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    SolidCard(modifier = modifier, padding = padding, shape = shape, onClick = onClick, content = content)
}

@Composable
private fun OverviewCard(
    totalCount: Int,
    totalDuration: Long,
    averageDuration: Long,
    longestDuration: Long,
    records: List<SexRecord>,
    accent: Color,
    onProtectionClick: (Protection) -> Unit
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val unprotected = records.count { it.protection == Protection.UNPROTECTED }
    val condom = records.count { it.protection == Protection.CONDOM }
    val mixed = records.count { it.protection == Protection.MIXED }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            shape = RoundedCornerShape(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OverviewBigMetric(
                label = "累计次数",
                value = totalCount.toString(),
                suffix = " 次",
                accent = accent,
                modifier = Modifier.weight(1f)
            )
            OverviewBigMetric(
                label = "累计时长",
                value = compactDuration(totalDuration),
                suffix = "",
                accent = accent,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OverviewSmallMetric(
                label = "平均每次",
                value = compactDuration(averageDuration),
                modifier = Modifier.weight(1f)
            )
            OverviewSmallMetric(
                label = "最长一次",
                value = compactDuration(longestDuration),
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProtectionCounter(
                protection = Protection.UNPROTECTED,
                count = unprotected,
                onClick = { onProtectionClick(Protection.UNPROTECTED) },
                modifier = Modifier.weight(1f)
            )
            ProtectionCounter(
                protection = Protection.CONDOM,
                count = condom,
                onClick = { onProtectionClick(Protection.CONDOM) },
                modifier = Modifier.weight(1f)
            )
            ProtectionCounter(
                protection = Protection.MIXED,
                count = mixed,
                onClick = { onProtectionClick(Protection.MIXED) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun OverviewBigMetric(
    label: String,
    value: String,
    suffix: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                color = accent,
                fontSize = if (value.length > 5) 32.sp else 38.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (suffix.isNotBlank()) {
                Text(
                    text = suffix,
                    style = MaterialTheme.typography.titleSmall,
                    color = accent.copy(alpha = 0.82f),
                    modifier = Modifier.padding(bottom = 6.dp, start = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun OverviewSmallMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProtectionCounter(
    protection: Protection,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLovePalette.current
    val color = protectionColor(protection)
    val haptics = rememberLoveHaptics()
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = if (palette.dark) 0.20f else 0.12f))
            .clickable {
                haptics.tick()
                onClick()
            }
            .padding(horizontal = 5.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        ProtectionIcon(protection, size = 16.dp, tint = color)
        Spacer(Modifier.width(5.dp))
        Text(
            text = protection.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProtectionRecordsPopover(
    protection: Protection,
    records: List<SexRecord>,
    onRecordClick: (SexRecord) -> Unit,
    onRecordLongClick: (SexRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberLoveHaptics()
    val interaction = remember { MutableInteractionSource() }
    val scrollState = rememberScrollState()
    val accent = when (protection) {
        Protection.UNPROTECTED -> palette.methodUnprotected
        Protection.CONDOM -> palette.methodProtected
        Protection.MIXED -> palette.methodMixed
    }
    val sorted = remember(records) { records.sortedByDescending { it.startedAt } }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        val cardShape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier
                .width(320.dp)
                .shadow(10.dp, cardShape)
                .clip(cardShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            palette.cardSolid.copy(alpha = if (palette.dark) 0.94f else 0.95f),
                            palette.cardSolid.copy(alpha = if (palette.dark) 0.84f else 0.86f)
                        )
                    )
                )
                .border(1.dp, Color.White.copy(alpha = if (palette.dark) 0.26f else 0.82f), cardShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProtectionIcon(protection, size = 22.dp, tint = accent)
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "${protection.label}记录",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${sorted.size} 次 · ${compactDuration(sorted.sumOf { it.durationSeconds })}",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent
                )
            }
            Spacer(Modifier.height(8.dp))
            if (sorted.isEmpty()) {
                Text(
                    text = "暂无${protection.label}记录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 22.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 286.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                    ) {
                    sorted.forEachIndexed { index, record ->
                        val start = record.startedAt.toLocalDateTime()
                        val end = record.endedAt.toLocalDateTime()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .combinedClickable(
                                    role = Role.Button,
                                    onClick = {
                                        haptics.tick()
                                        onRecordClick(record)
                                    },
                                    onLongClick = {
                                        haptics.press()
                                        onRecordLongClick(record)
                                    }
                                )
                                .padding(horizontal = 2.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = if (palette.dark) 0.22f else 0.13f)),
                                contentAlignment = Alignment.Center
                            ) {
                                ProtectionIcon(protection, size = 18.dp, tint = accent)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${start.year}年${start.monthValue}月${start.dayOfMonth}日",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${start.formatTime()} → ${end.formatTime()} · ${compactDuration(record.durationSeconds)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (index != sorted.lastIndex) {
                            HorizontalDivider(
                                color = scheme.outlineVariant.copy(alpha = 0.45f),
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                        }
                    }
                    }
                    Box(modifier = Modifier.matchParentSize()) {
                        VerticalScrollIndicator(
                            scrollState = scrollState,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(vertical = 6.dp)
                                .offset(x = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthDetailOverlay(
    summary: MonthSummary?,
    anchorRect: Rect?,
    rootBounds: Rect,
    bottomInset: Dp,
    onDismiss: () -> Unit,
    onRecordClick: (SexRecord) -> Unit,
    onRecordLongClick: (SexRecord) -> Unit
) {
    val density = LocalDensity.current
    // 退场时 openSummary 已经清空，但动画期间仍要保留最后一份内容与锚点，才能缩回原卡片。
    var renderedSummary by remember { mutableStateOf<MonthSummary?>(null) }
    var renderedAnchor by remember { mutableStateOf<Rect?>(null) }
    var popHeight by remember { mutableStateOf(0) }
    val progress = remember { Animatable(0f) }
    val interaction = remember { MutableInteractionSource() }
    val opening = summary != null && anchorRect != null && rootBounds.width > 0f

    LaunchedEffect(opening, summary?.yearMonth) {
        if (opening && summary != null) {
            renderedSummary = summary
            renderedAnchor = anchorRect
            popHeight = 0
            progress.snapTo(0f)
            progress.animateTo(
                1f,
                spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
            )
        } else if (renderedSummary != null) {
            progress.animateTo(0f, tween(durationMillis = 170))
            renderedSummary = null
            renderedAnchor = null
            popHeight = 0
        }
    }

    if (renderedSummary == null || !opening && progress.value == 0f && progress.targetValue == 0f) return

    val currentSummary = renderedSummary ?: return
    val rootW = rootBounds.width
    val rootH = rootBounds.height
    if (rootW <= 0f || rootH <= 0f) return
    val fallbackAnchor = Rect(
        left = rootBounds.left,
        top = rootBounds.top + rootH * 0.55f,
        right = rootBounds.right,
        bottom = rootBounds.top + rootH * 0.55f
    )
    val anchor = (renderedAnchor ?: fallbackAnchor).translate(-rootBounds.left, -rootBounds.top)
    val margin = with(density) { 14.dp.toPx() }
    val minWidthPx = with(density) { 240.dp.toPx() }
    val popWidthPx = minOf(
        with(density) { 388.dp.toPx() },
        (rootW - margin * 2f).coerceAtLeast(minWidthPx)
    )
    val popWidth = with(density) { popWidthPx.toDp() }
    // 底部给悬浮 Dock 与系统导航条留出安全区；明细只在上方可用空间内展开。
    val dockSafeBottom = with(density) { (112.dp + bottomInset).toPx() }
    val minPopoverHeight = with(density) { 180.dp.toPx() }
    val availableBottom = (rootH - dockSafeBottom).coerceAtLeast(margin + minPopoverHeight)
    val maxHeight = (availableBottom - margin).coerceAtLeast(minPopoverHeight)
    val popMaxHeightDp = with(density) { maxHeight.toDp() }
    // 实际内容高度：1～5 条时由内容决定，超过 5 条时由内部 354dp 上限滚动。
    val finalHeight = (if (popHeight > 0) popHeight.toFloat() else minOf(maxHeight, with(density) { 320.dp.toPx() }))
        .coerceAtMost(maxHeight)
    val popX = (anchor.center.x - popWidthPx / 2f)
        .coerceIn(margin, (rootW - popWidthPx - margin).coerceAtLeast(margin))
    val lowestTop = (availableBottom - finalHeight).coerceAtLeast(margin)
    // 首选从所点卡片上沿展开；下方不够时整体上移，底边始终在 Dock 安全线之上。
    val popY = anchor.top.coerceIn(margin, lowestTop)
    val p = progress.value.coerceIn(0f, 1f)
    // 从所点卡片的实际矩形开始长大，关闭时沿同一条路径缩回原位置。
    val left = lerp(anchor.left, popX, p)
    val top = lerp(anchor.top, popY, p)
    val width = lerp(anchor.width, popWidthPx, p)
    val height = lerp(anchor.height, finalHeight, p)

    Box(modifier = Modifier.fillMaxSize()) {
        // 只负责点空白关闭：完全透明，不压暗页面，也不改变页面颜色。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onDismiss
                )
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(popX.roundToInt(), popY.roundToInt()) }
                .width(popWidth)
                .heightIn(max = popMaxHeightDp)
                .onGloballyPositioned { coords ->
                    if (coords.size.height != popHeight) popHeight = coords.size.height
                }
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = left - popX
                    translationY = top - popY
                    scaleX = if (size.width > 0f) width / size.width else 1f
                    scaleY = if (size.height > 0f) height / size.height else 1f
                    alpha = (p * 3.2f).coerceIn(0f, 1f)
                }
        ) {
            MonthDetailPopover(
                summary = currentSummary,
                onRecordClick = onRecordClick,
                onRecordLongClick = onRecordLongClick,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun MonthSummaryCard(
    summary: MonthSummary,
    maxDuration: Long,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val fraction = if (maxDuration <= 0L) 0f else (summary.totalDuration.toFloat() / maxDuration.toFloat()).coerceIn(0.04f, 1f)
    val methodCounts = remember(summary.records) {
        summary.records.groupingBy { it.protection }.eachCount()
    }
    GlassCard(
        modifier = modifier,
        padding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
            text = "${summary.month}月",
            fontSize = 22.sp,
            lineHeight = 27.sp,
            fontWeight = FontWeight.Bold,
                color = scheme.onSurface
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accent.copy(alpha = 0.12f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = summary.year.toString(),
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
            }
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "查看${summary.month}月详情",
                tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = summary.count.toString(),
                color = accent,
                fontSize = 27.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = "次",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = compactDuration(summary.totalDuration),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 1.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(scheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(accent)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "平均 ${compactDuration(summary.averageDuration)} · 最长 ${compactDuration(summary.longestDuration)}",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Protection.entries.forEach { protection ->
                val tint = protectionColor(protection)
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProtectionIcon(protection, size = 11.dp, tint = tint)
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = "${protection.label}${methodCounts[protection] ?: 0}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 11.sp),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MonthDetailPopover(
    summary: MonthSummary,
    onRecordClick: (SexRecord) -> Unit,
    onRecordLongClick: (SexRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberLoveHaptics()
    val dark = palette.dark
    val shape = RoundedCornerShape(16.dp)
    val scrollState = rememberScrollState()
    val edge = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.34f else 0.96f),
            palette.accent.copy(alpha = if (dark) 0.24f else 0.30f)
        )
    )
    Box(
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .then(Modifier.heightIn(max = 354.dp))
                .shadow(
                    10.dp,
                    shape,
                    ambientColor = palette.accent.copy(alpha = if (dark) 0.24f else 0.20f),
                    spotColor = Color.Black.copy(alpha = 0.18f)
                )
                .clip(shape)
                .background(loveFrostedGlassBrush(palette, tint = 0.025f))
                .border(1.dp, edge, shape)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(start = 14.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${summary.year}年${summary.month}月",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${summary.count} 次 · ${compactDuration(summary.totalDuration)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            summary.records.forEachIndexed { index, record ->
                val start = record.startedAt.toLocalDateTime()
                val end = record.endedAt.toLocalDateTime()
                val color = protectionColor(record.protection)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .combinedClickable(
                            role = Role.Button,
                            onClick = {
                                haptics.tick()
                                onRecordClick(record)
                            },
                            onLongClick = {
                                haptics.press()
                                onRecordLongClick(record)
                            }
                        )
                        .padding(horizontal = 2.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                                .size(36.dp)
                            .clip(CircleShape)
                                .background(color.copy(alpha = if (dark) 0.20f else 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        ProtectionIcon(record.protection, size = 20.dp, tint = color)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${start.monthValue}月${start.dayOfMonth}日 · ${record.protection.label}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${start.formatTime()} → ${end.formatTime()} · ${compactDuration(record.durationSeconds)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (index != summary.records.lastIndex) {
                    HorizontalDivider(
                        color = scheme.outlineVariant.copy(alpha = 0.42f),
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
            }
        }
        // matchParentSize 只参与绘制，不会把外层收缩的 Box 撑到最大可用高度。
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = 14.dp, end = 2.dp, bottom = 14.dp)
        ) {
            VerticalScrollIndicator(
                scrollState = scrollState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
            )
        }
    }
}
