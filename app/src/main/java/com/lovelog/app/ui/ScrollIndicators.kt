package com.lovelog.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 相册式细灰滚动条：只在列表真正滚动时淡入，拇指长度表示可见内容比例，位置跟手移动。
 */
@Composable
fun LazyScrollIndicator(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val layout = listState.layoutInfo
    val items = layout.visibleItemsInfo
    val viewport = (layout.viewportEndOffset - layout.viewportStartOffset).coerceAtLeast(1)
    // LazyColumn 不会一次性测量全部子项；用已测量项的平均高度估算总内容高度。
    val totalCount = layout.totalItemsCount
    val averageSize = if (items.isEmpty()) viewport.toFloat() else {
        items.sumOf { it.size }.toFloat() / items.size.toFloat()
    }
    val estimatedContent = maxOf(viewport.toFloat(), averageSize * totalCount.toFloat())
    // 只有内容总高度严格大于可视高度的 2 倍时才显示指示条。
    val scrollable = enabled && totalCount > 0 && estimatedContent > viewport.toFloat() * 2f
    val maxScroll = (estimatedContent - viewport.toFloat()).coerceAtLeast(1f)
    val estimatedOffset = listState.firstVisibleItemIndex * averageSize + listState.firstVisibleItemScrollOffset
    val fraction = if (scrollable) (estimatedOffset / maxScroll).coerceIn(0f, 1f) else 0f
    val viewportFraction = if (scrollable) viewport.toFloat() / estimatedContent else 1f
    GalleryScrollBar(
        fraction = fraction,
        viewportFraction = viewportFraction,
        scrolling = listState.isScrollInProgress,
        enabled = scrollable,
        modifier = modifier
    )
}

/** 适用于 Column(verticalScroll) 浮层列表的相册式细灰滚动条。 */
@Composable
fun VerticalScrollIndicator(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val max = scrollState.maxValue
    val viewport = scrollState.viewportSize
    // 内容总高度 = viewport + maxValue；严格大于 2 倍视口等价于 maxValue > viewport。
    val scrollable = enabled && viewport > 0 && max > viewport
    val fraction = if (scrollable) scrollState.value.toFloat() / max.toFloat() else 0f
    val viewportFraction = if (scrollable) viewport.toFloat() / (viewport + max).toFloat() else 1f
    GalleryScrollBar(
        fraction = fraction,
        viewportFraction = viewportFraction,
        scrolling = scrollState.isScrollInProgress,
        enabled = scrollable,
        modifier = modifier
    )
}

@Composable
private fun GalleryScrollBar(
    fraction: Float,
    viewportFraction: Float,
    scrolling: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val dark = LocalLovePalette.current.dark
    var stayVisible by remember { mutableStateOf(false) }
    LaunchedEffect(scrolling, enabled) {
        if (!enabled) {
            stayVisible = false
        } else if (scrolling) {
            stayVisible = true
        } else if (stayVisible) {
            delay(520L)
            stayVisible = false
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (enabled && stayVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "galleryScrollIndicatorAlpha"
    )
    Canvas(
        modifier = modifier
            .width(4.dp)
            .graphicsLayer { this.alpha = alpha }
    ) {
        if (size.height <= 0f) return@Canvas
        val grey = Color(0xFF8E8E93)
        val radius = CornerRadius(size.width / 2f, size.width / 2f)
        drawRoundRect(
            color = grey.copy(alpha = if (dark) 0.24f else 0.16f),
            cornerRadius = radius
        )
        val viewportPart = viewportFraction.coerceIn(0.08f, 1f)
        val minThumb = 22.dp.toPx().coerceAtMost(size.height)
        val thumbHeight = (size.height * viewportPart).coerceIn(minThumb, size.height)
        val top = (size.height - thumbHeight) * fraction.coerceIn(0f, 1f)
        drawRoundRect(
            color = grey.copy(alpha = if (dark) 0.72f else 0.62f),
            topLeft = Offset(0f, top),
            size = Size(size.width, thumbHeight),
            cornerRadius = radius
        )
    }
}
