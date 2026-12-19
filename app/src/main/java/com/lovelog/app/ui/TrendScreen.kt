package com.lovelog.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.compactDuration
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/**
 * 趋势页只保留两部分：
 * 1) 月度趋势：以年为单位，按 1–12 月展示每次总时长与次数，左右跟手滑动或箭头切换年份；
 * 2) 年度趋势：各年汇总，点击年份可让上方月度图切到对应年份。
 */
@Composable
fun TrendScreen(
    records: List<SexRecord>,
    modifier: Modifier = Modifier,
    onChartTouchChanged: (Boolean) -> Unit = {}
) {
    val palette = LocalLovePalette.current
    val haptics = rememberLoveHaptics()
    val today = remember { LocalDate.now() }
    val summaries = remember(records) { buildMonthSummaries(records) }
    val byYear = remember(summaries) { summaries.groupBy { it.year } }
    val earliest = summaries.minOfOrNull { it.year } ?: today.year
    val latest = maxOf(summaries.maxOfOrNull { it.year } ?: today.year, today.year)
    val startYear = minOf(earliest, today.year - 1)
    val years = remember(summaries, today.year) { (startYear..latest).toList() }
    val currentYear = today.year.coerceIn(startYear, latest)
    val initialYear = remember(summaries, today.year) {
        val currentMonthHasRecords = summaries.any {
            it.year == today.year && it.month == today.monthValue && it.count > 0
        }
        when {
            currentMonthHasRecords -> currentYear
            else -> summaries.firstOrNull { it.count > 0 }?.year?.coerceIn(startYear, latest) ?: currentYear
        }
    }
    val initialIndex = (initialYear - startYear).coerceIn(0, (years.size - 1).coerceAtLeast(0))
    var currentIndex by remember { mutableIntStateOf(initialIndex) }
    val selectedYear = years.getOrElse(currentIndex) { currentYear }
    fun defaultMonthFor(year: Int): Int {
        val recordedMonths = byYear[year].orEmpty().filter { it.count > 0 }
        return when {
            recordedMonths.isNotEmpty() -> recordedMonths.maxOf { it.month }
            year == today.year -> today.monthValue
            else -> 12
        }
    }
    var selectedMonth by remember(selectedYear) { mutableIntStateOf(defaultMonthFor(selectedYear)) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var chartWidthPx by remember { mutableIntStateOf(1) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val currentOnChartTouchChanged by rememberUpdatedState(onChartTouchChanged)
    val scope = rememberCoroutineScope()
    val maxMonthlyTotal = remember(summaries) { summaries.maxOfOrNull { it.totalDuration }?.coerceAtLeast(1L) ?: 1L }
    val maxYearlyCount = remember(summaries) {
        summaries.groupBy { it.year }.values.maxOfOrNull { list -> list.sumOf { it.count } }?.coerceAtLeast(1) ?: 1
    }

    fun monthsOf(year: Int): List<MonthSummary> = (1..12).map { month ->
        byYear[year]?.firstOrNull { it.month == month }
            ?: MonthSummary(YearMonth.of(year, month), emptyList(), 0L, 0L, 0L)
    }

    fun goToYear(year: Int) {
        val target = years.indexOf(year)
        if (target < 0 || target == currentIndex) return
        settleJob?.cancel()
        settleJob = null
        if (kotlin.math.abs(target - currentIndex) != 1) {
            dragOffset = 0f
            currentIndex = target
            return
        }
        val width = chartWidthPx.coerceAtLeast(1).toFloat()
        val end = if (target > currentIndex) -width else width
        settleJob = scope.launch {
            val anim = Animatable(dragOffset)
            anim.animateTo(end, tween(240, easing = FastOutSlowInEasing)) { dragOffset = value }
            currentIndex = target
            dragOffset = 0f
        }
    }

    BounceScrollContainer(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        item(key = "trend_title") { PageTitle("趋势") }

        item(key = "monthly_trend") {
            SolidCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                TrendCardHeader(
                    icon = Icons.Rounded.CalendarMonth,
                    title = "月度趋势"
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val canGoPrevious = currentIndex > 0
                    val canGoNext = currentIndex < years.lastIndex
                    IconButton(
                        onClick = { haptics.tick(); goToYear(selectedYear - 1) },
                        enabled = canGoPrevious,
                        modifier = Modifier.size(40.dp).alpha(if (canGoPrevious) 1f else 0.28f)
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一年", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        text = "${selectedYear}年",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { haptics.tick(); goToYear(selectedYear + 1) },
                        enabled = canGoNext,
                        modifier = Modifier.size(40.dp).alpha(if (canGoNext) 1f else 0.28f)
                    ) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "下一年", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(252.dp)
                        .clipToBounds()
                        .onGloballyPositioned { coordinates ->
                            chartWidthPx = coordinates.size.width.coerceAtLeast(1)
                        }
                        .pointerInput(Unit) {
                            // 手指落在月度图表上时暂停外层页面 Pager，让年份图表独占横向手势；
                            // 抬手/取消后恢复，因此从图表以外的区域滑动仍可切换底部页面。
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                currentOnChartTouchChanged(true)
                                try {
                                    var pressed = true
                                    while (pressed) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        pressed = event.changes.any { it.pressed }
                                    }
                                } finally {
                                    currentOnChartTouchChanged(false)
                                }
                            }
                        }
                        .draggable(
                            orientation = Orientation.Horizontal,
                            state = rememberDraggableState { delta ->
                                val width = chartWidthPx.coerceAtLeast(1).toFloat()
                                dragOffset = (dragOffset + delta).coerceIn(-width, width)
                            },
                            onDragStarted = {
                                settleJob?.cancel()
                                settleJob = null
                            },
                            onDragStopped = { velocity ->
                                val width = chartWidthPx.coerceAtLeast(1).toFloat()
                                val target = when {
                                    dragOffset < -width * 0.5f || velocity < -950f -> currentIndex + 1
                                    dragOffset > width * 0.5f || velocity > 950f -> currentIndex - 1
                                    else -> currentIndex
                                }.coerceIn(0, years.lastIndex)
                                settleJob?.cancel()
                                settleJob = scope.launch {
                                    val end = when {
                                        target == currentIndex -> 0f
                                        target > currentIndex -> -width
                                        else -> width
                                    }
                                    val anim = Animatable(dragOffset)
                                    anim.animateTo(end, tween(240, easing = FastOutSlowInEasing)) {
                                        dragOffset = value
                                    }
                                    currentIndex = target
                                    dragOffset = 0f
                                }
                            }
                        )
                ) {
                    if (currentIndex > 0) {
                        val year = years[currentIndex - 1]
                        key(year) {
                            YearMonthlyChart(
                                year = year,
                                months = monthsOf(year),
                                selectedMonth = selectedMonth,
                                onSelectMonth = { selectedMonth = it },
                                maxTotal = maxMonthlyTotal,
                                modifier = Modifier.fillMaxWidth().graphicsLayer {
                                    translationX = dragOffset - chartWidthPx.toFloat()
                                }
                            )
                        }
                    }
                    val currentYearValue = years.getOrElse(currentIndex) { currentYear }
                    key(currentYearValue) {
                        YearMonthlyChart(
                            year = currentYearValue,
                            months = monthsOf(currentYearValue),
                            selectedMonth = selectedMonth,
                            onSelectMonth = { selectedMonth = it },
                            maxTotal = maxMonthlyTotal,
                            modifier = Modifier.fillMaxWidth().graphicsLayer {
                                translationX = dragOffset
                            }
                        )
                    }
                    if (currentIndex < years.lastIndex) {
                        val year = years[currentIndex + 1]
                        key(year) {
                            YearMonthlyChart(
                                year = year,
                                months = monthsOf(year),
                                selectedMonth = selectedMonth,
                                onSelectMonth = { selectedMonth = it },
                                maxTotal = maxMonthlyTotal,
                                modifier = Modifier.fillMaxWidth().graphicsLayer {
                                    translationX = dragOffset + chartWidthPx.toFloat()
                                }
                            )
                        }
                    }
                }
            }
        }

        item(key = "yearly_trend") {
            SolidCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                TrendCardHeader(
                    icon = Icons.Rounded.BarChart,
                    title = "年度趋势"
                )
                Spacer(Modifier.height(14.dp))
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val slots = minOf(years.size, 6).coerceAtLeast(1)
                    val slotWidth = maxWidth / slots
                    val scroll = rememberScrollState()
                    LaunchedEffect(years.size) {
                        if (years.size > 6) scroll.scrollTo(scroll.maxValue)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(scroll),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        years.forEach { year ->
                            val count = byYear[year].orEmpty().sumOf { it.count }
                            val selected = year == selectedYear
                            val fraction = (count.toFloat() / maxYearlyCount.toFloat()).coerceIn(0f, 1f)
                            val barHeight = if (count > 0) (18f + 104f * fraction).dp else 4.dp
                            Column(
                                modifier = Modifier
                                    .width(slotWidth)
                                    .clickable {
                                        haptics.tick()
                                        goToYear(year)
                                    }
                                    .padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(modifier = Modifier.height(122.dp), contentAlignment = Alignment.BottomCenter) {
                                    Box(
                                        modifier = Modifier
                                            .width(if (selected) 22.dp else 16.dp)
                                            .height(barHeight)
                                            .clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                                            .background(
                                                when {
                                                    count == 0 -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (palette.dark) 0.55f else 0.75f)
                                                    selected -> palette.accent
                                                    else -> palette.accent.copy(alpha = 0.42f)
                                                }
                                            )
                                    )
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = "${year}年",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                val selectedSessions = byYear[selectedYear].orEmpty()
                val selectedCount = selectedSessions.sumOf { it.count }
                val selectedDuration = selectedSessions.sumOf { it.totalDuration }
                val selectedAverage = if (selectedCount > 0) selectedDuration / selectedCount else 0L
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accent.copy(alpha = if (palette.dark) 0.18f else 0.10f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedYear}年",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.accent,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "总时长 ${compactDuration(selectedDuration)}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "平均 ${compactDuration(selectedAverage)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun TrendCardHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    val palette = LocalLovePalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(palette.accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun YearMonthlyChart(
    year: Int,
    months: List<MonthSummary>,
    selectedMonth: Int,
    onSelectMonth: (Int) -> Unit,
    maxTotal: Long,
    modifier: Modifier = Modifier
) {
    val palette = LocalLovePalette.current
    val haptics = rememberLoveHaptics()
    val dark = palette.dark
    val accent = palette.accent
    val currentOnSelectMonth by rememberUpdatedState(onSelectMonth)
    val selected = months[(selectedMonth - 1).coerceIn(0, 11)]
    val primaryText = MaterialTheme.colorScheme.onSurface
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val emptyBar = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (dark) 0.55f else 0.75f)

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 1.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            months.forEachIndexed { index, summary ->
                val isSelected = index + 1 == selectedMonth
                val hasData = summary.count > 0
                val barHeight = if (hasData) {
                    (16f + 102f * (summary.totalDuration.toFloat() / maxTotal.toFloat()).coerceIn(0f, 1f)).dp
                } else 4.dp
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        // 只处理“干净的点按”，不消费按下事件，避免拦截横向跟手切换年份。
                        .pointerInput(year, index) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                if (waitForUpOrCancellation() != null) {
                                    currentOnSelectMonth(index + 1)
                                    haptics.tick()
                                }
                            }
                        }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.height(136.dp).fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Text(
                                text = if (isSelected && hasData) compactDuration(summary.totalDuration).replace(" ", "") else "",
                                fontSize = 9.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.height(15.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (isSelected) 20.dp else 14.dp)
                                    .height(barHeight)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                    .background(
                                        when {
                                            !hasData -> emptyBar
                                            isSelected -> accent
                                            else -> accent.copy(alpha = if (dark) 0.45f else 0.28f)
                                        }
                                    )
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "${summary.month}月",
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) accent else secondaryText,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = "${summary.count}次",
                        fontSize = 9.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) accent else secondaryText,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${selectedMonth}月",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = primaryText
                )
                Text(
                    text = if (selected.count > 0) "共 ${selected.count} 次" else "本月暂无记录",
                    style = MaterialTheme.typography.labelMedium,
                    color = secondaryText
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "总时长 ${compactDuration(selected.totalDuration)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected.count > 0) accent else secondaryText
                )
                if (selected.count > 0) {
                    Text(
                        text = "平均 ${compactDuration(selected.averageDuration)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryText
                    )
                }
            }
        }
    }
}
