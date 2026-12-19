package com.lovelog.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lovelog.app.AppViewModel
import com.lovelog.app.data.CycleAnalysis
import com.lovelog.app.data.CyclePredictor
import com.lovelog.app.data.PeriodInfo
import com.lovelog.app.data.Regularity
import com.lovelog.app.model.PeriodRecord
import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.formatIso
import com.lovelog.app.model.toLocalDate
import com.lovelog.app.model.toLocalDateTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val PERIOD_PREVIEW_COUNT = 6
private const val CALENDAR_MONTH_PAGE_COUNT = 3600 // 1900-01 至 2199-12，覆盖足够长的经期历史与预测查看范围
private val CALENDAR_FIRST_MONTH: YearMonth = YearMonth.of(1900, 1)

private fun calendarMonthToPage(month: YearMonth): Int =
    ChronoUnit.MONTHS.between(CALENDAR_FIRST_MONTH, month).toInt().coerceIn(0, CALENDAR_MONTH_PAGE_COUNT - 1)

private fun calendarPageToMonth(page: Int): YearMonth =
    CALENDAR_FIRST_MONTH.plusMonths(page.toLong())

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun PeriodScreen(
    vm: AppViewModel,
    periods: List<PeriodRecord>,
    sexRecords: List<SexRecord>,
    onAddPeriod: () -> Unit,
    onEditPeriod: (PeriodRecord) -> Unit,
    onAddPastPeriod: (LocalDate) -> Unit,
    onSexClick: (SexRecord) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val today = remember { LocalDate.now() }
    val analysis = remember(periods, today) { CyclePredictor.analyze(periods, today) }
    val nextCycle = analysis.predictions.firstOrNull()
    val infoById = remember(analysis) { analysis.periodInfos.associateBy { it.record.id } }
    val periodColor = palette.period
    val predictedColor = palette.predicted
    val fertileColor = palette.fertile
    val ovulationColor = palette.ovulation

    // 日历月份使用真正的横向 Pager：拖动跟手、松手按速度/距离吸附，箭头与年月选择共用同一分页状态。
    val monthPagerState = rememberPagerState(
        initialPage = calendarMonthToPage(YearMonth.from(today)),
        pageCount = { CALENDAR_MONTH_PAGE_COUNT }
    )
    val scope = rememberCoroutineScope()
    var calendarPagingEnabled by remember { mutableStateOf(true) }
    val visibleMonth = calendarPageToMonth(monthPagerState.currentPage)
    LaunchedEffect(monthPagerState) {
        snapshotFlow { monthPagerState.settledPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
    fun showMonth(target: YearMonth) {
        scope.launch { monthPagerState.animateScrollToPage(calendarMonthToPage(target)) }
    }
    var selectedDateText by rememberSaveable { mutableStateOf(today.toString()) }
    val selectedDate = remember(selectedDateText) { runCatching { LocalDate.parse(selectedDateText) }.getOrDefault(today) }
    var showDaySheet by remember { mutableStateOf(false) }
    var showMonthPicker by remember { mutableStateOf(false) }
    var detailPeriodId by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }

    val sortedPeriods = remember(periods) {
        periods.sortedWith(
            compareByDescending<PeriodRecord> { it.startDate }
                .thenByDescending { it.endDate ?: LocalDate.MAX }
        )
    }
    val filteredPeriods = remember(sortedPeriods, query, today) {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) sortedPeriods else sortedPeriods.filter { periodMatches(it, today, q) }
    }
    val visiblePeriods = remember(filteredPeriods, expanded, query) {
        if (query.isBlank() && !expanded) filteredPeriods.take(PERIOD_PREVIEW_COUNT) else filteredPeriods
    }
    val visibleRows = remember(visiblePeriods) { visiblePeriods.chunked(2) }
    val intimacyMethodsByDate = remember(sexRecords) {
        sexRecords
            .groupBy { it.startedAt.toLocalDate() }
            .mapValues { (_, dayRecords) ->
                Protection.entries.filter { protection ->
                    dayRecords.any { it.protection == protection }
                }
            }
    }
    val listState = rememberLazyListState()
    val overlayOpen = showDaySheet || showMonthPicker || detailPeriodId != null

    fun isActual(date: LocalDate): Boolean = if (date.isAfter(today)) false else periods.any { record ->
        // 未结束的经期只标记开始那一天；确认结束日期后才连续标记整个区间。
        if (date.isBefore(record.startDate)) false
        else record.endDate?.let { !date.isAfter(it) } ?: (date == record.startDate)
    }

    Box(modifier = modifier.fillMaxSize()) {
        BounceScrollContainer(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 128.dp + bottomInset),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
        item(key = "title") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PageTitle(title = "经期记录", modifier = Modifier.weight(1f))
                GlassSoftButton(
                    text = "记录经期",
                    onClick = onAddPeriod,
                    icon = Icons.Rounded.Add
                )
            }
        }

        item(key = "calendar") {
            SolidCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        val edgeZone = 22.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val startsAtEdge = down.position.x <= edgeZone || down.position.x >= size.width - edgeZone
                            // 从屏幕左右边缘起手时暂时关闭日历内层 Pager，让外层页面 Pager 接管整段手势；
                            // 在日历其余区域起手则完全由内层月份 Pager 跟手翻月。两种路径都在抬手后恢复。
                            if (startsAtEdge) {
                                calendarPagingEnabled = false
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                } while (event.changes.any { it.pressed })
                                calendarPagingEnabled = true
                            }
                        }
                    },
                padding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MonthArrow(icon = Icons.Rounded.ChevronLeft, description = "上个月") {
                        showMonth(calendarPageToMonth(monthPagerState.targetPage).minusMonths(1))
                    }
                    AnimatedContent(
                        targetState = visibleMonth,
                        transitionSpec = { monthPageTransition(forward = targetState > initialState) },
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                        label = "periodMonthTitle"
                    ) { displayMonth ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showMonthPicker = true }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "${displayMonth.year}年${displayMonth.monthValue}月",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                maxLines = 1
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "选择年月",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp).rotate(90f)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.accent.copy(alpha = if (palette.dark) 0.22f else 0.11f))
                            .clickable {
                                showMonth(YearMonth.now())
                                selectedDateText = today.toString()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "今天",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent
                        )
                    }
                    MonthArrow(icon = Icons.Rounded.ChevronRight, description = "下个月") {
                        showMonth(calendarPageToMonth(monthPagerState.targetPage).plusMonths(1))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("日", "一", "二", "三", "四", "五", "六").forEach { label ->
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (label == "日" || label == "六") periodColor.copy(alpha = 0.85f) else scheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                HorizontalPager(
                    state = monthPagerState,
                    userScrollEnabled = calendarPagingEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(268.dp),
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = monthPagerState,
                        pagerSnapDistance = PagerSnapDistance.atMost(1),
                        snapAnimationSpec = spring(
                            dampingRatio = 0.88f,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                ) { page ->
                    val displayMonth = calendarPageToMonth(page)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val leading = displayMonth.atDay(1).dayOfWeek.value % 7
                        val days = displayMonth.lengthOfMonth()
                        val totalCells = ((leading + days + 6) / 7) * 7
                        var cell = 0
                        while (cell < totalCells) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                for (column in 0 until 7) {
                                    val dayOfMonth = cell - leading + 1
                                    if (dayOfMonth in 1..days) {
                                        val date = displayMonth.atDay(dayOfMonth)
                                        val actual = isActual(date)
                                        val predicted = !actual && nextCycle != null && nextCycle.containsPeriod(date)
                                        val fertile = !actual && nextCycle != null && nextCycle.containsFertile(date)
                                        val ovulation = !actual && nextCycle != null && date == nextCycle.ovulation
                                        CalendarDayCell(
                                            date = date,
                                            actual = actual,
                                            predicted = predicted,
                                            fertile = fertile,
                                            ovulation = ovulation,
                                            isToday = date == today,
                                            selected = date == selectedDate,
                                            intimacyMethods = intimacyMethodsByDate[date].orEmpty(),
                                            actualColor = periodColor,
                                            predictedColor = predictedColor,
                                            fertileColor = fertileColor,
                                            ovulationColor = ovulationColor,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                selectedDateText = date.toString()
                                            },
                                            onDoubleClick = {
                                                selectedDateText = date.toString()
                                                showDaySheet = true
                                            }
                                        )
                                    } else {
                                        Spacer(Modifier.weight(1f).height(44.dp))
                                    }
                                    cell++
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    LegendDot(color = periodColor, label = "实际经期", filled = true)
                    LegendDot(color = predictedColor, label = "预测经期", filled = false)
                    LegendDiamond(color = fertileColor, label = "易孕期")
                    LegendOvulationDot(color = ovulationColor, label = "排卵日")
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "记录方式",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    Protection.entries.forEach { protection ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProtectionIcon(
                                protection = protection,
                                size = 12.dp,
                                tint = protectionColor(protection)
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = protection.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    RegularityChip(analysis = analysis)
                }
                val predictionHint = nextCycle?.let {
                    "预计排卵日 ${it.ovulation.monthValue}月${it.ovulation.dayOfMonth}日 · 预计下次经期 ${it.start.monthValue}月${it.start.dayOfMonth}日"
                }
                if (predictionHint != null) {
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = predictionHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item(key = "records_header") {
            SectionTitle(
                title = "经期记录",
                trailing = {
                    Text(
                        text = if (query.isBlank()) "${periods.size} 条" else "找到 ${filteredPeriods.size} 条",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            )
        }
        item(key = "search") {
            PeriodSearchField(
                value = query,
                onValueChange = {
                    query = it
                    expanded = false
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (visibleRows.isEmpty()) {
            item(key = "empty") {
                if (periods.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.WaterDrop,
                        title = "还没有经期记录",
                        description = "双击日历日期或右上角添加",
                        accent = periodColor
                    )
                } else {
                    Text(
                        text = "没有匹配的经期记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            items(visibleRows, key = { row -> "period_row_${row.first().id}_${row.size}" }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                    row.forEach { record ->
                        PeriodGridCard(
                            record = record,
                            info = infoById[record.id],
                            today = today,
                            modifier = Modifier.weight(1f),
                            onClick = { detailPeriodId = record.id },
                            onLongClick = { onEditPeriod(record) }
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (query.isBlank() && filteredPeriods.size > PERIOD_PREVIEW_COUNT) {
                item(key = "expand") {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        SoftButton(
                            text = if (expanded) "收起" else "展开全部 ${filteredPeriods.size} 条",
                            onClick = { expanded = !expanded }
                        )
                    }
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
            enabled = !overlayOpen
        )
    }

    if (showDaySheet) {
        PeriodDaySheet(
            date = selectedDate,
            today = today,
            periods = periods,
            vm = vm,
            onMessage = onMessage,
            onEditPeriod = {
                showDaySheet = false
                onEditPeriod(it)
            },
            onAddPastPeriod = {
                showDaySheet = false
                onAddPastPeriod(it)
            },
            onDismiss = { showDaySheet = false }
        )
    }
    if (showMonthPicker) {
        MonthYearPickerSheet(
            current = visibleMonth,
            onPick = {
                showMonth(it)
                showMonthPicker = false
            },
            onDismiss = { showMonthPicker = false }
        )
    }
    detailPeriodId?.let { id ->
        val record = periods.firstOrNull { it.id == id }
        if (record != null) {
            PeriodDetailSheet(
                record = record,
                info = infoById[record.id],
                today = today,
                onDismiss = { detailPeriodId = null }
            )
        }
    }
}

/**
 * 月份翻页动画：向后翻（下个月）时新月份从右侧滑入、旧月份向左退出；
 * 向前翻（上个月）时方向相反，并叠加轻微淡入淡出，点击箭头与滑动切月保持同一方向感。
 */
private fun monthPageTransition(forward: Boolean): ContentTransform {
    val direction = if (forward) 1 else -1
    return (
        slideInHorizontally(
            animationSpec = tween(300, easing = FastOutSlowInEasing)
        ) { fullWidth -> fullWidth * direction } +
            fadeIn(animationSpec = tween(220, delayMillis = 30))
        ) togetherWith (
        slideOutHorizontally(
            animationSpec = tween(260, easing = FastOutSlowInEasing)
        ) { fullWidth -> -fullWidth * direction } +
            fadeOut(animationSpec = tween(160))
        )
}

@Composable
private fun MonthArrow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    actual: Boolean,
    predicted: Boolean,
    fertile: Boolean,
    ovulation: Boolean,
    isToday: Boolean,
    selected: Boolean,
    intimacyMethods: List<Protection>,
    actualColor: Color,
    predictedColor: Color,
    fertileColor: Color,
    ovulationColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val isFertileWindow = !actual && !predicted && (fertile || ovulation)
    val background = when {
        actual -> actualColor.copy(alpha = if (palette.dark) 0.78f else 0.88f)
        isFertileWindow -> fertileColor.copy(alpha = if (palette.dark) 0.28f else 0.18f)
        predicted -> predictedColor.copy(alpha = if (palette.dark) 0.16f else 0.11f)
        selected -> palette.accent.copy(alpha = if (palette.dark) 0.22f else 0.10f)
        else -> Color.Transparent
    }
    val borderColor = when {
        selected -> palette.accent
        actual -> Color.Transparent
        predicted -> predictedColor.copy(alpha = 0.78f)
        isToday -> palette.accent.copy(alpha = 0.65f)
        else -> Color.Transparent
    }
    val borderWidth = when {
        selected -> 2.2.dp
        actual -> 0.dp
        predicted -> 1.2.dp
        isToday -> 1.2.dp
        else -> 0.dp
    }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnDoubleClick by rememberUpdatedState(onDoubleClick)
    val haptics = rememberLoveHaptics()
    Box(
        modifier = modifier
            .height(44.dp)
            .padding(2.dp)
            .clip(shape)
            .background(background)
            .border(borderWidth, borderColor, shape)
            // 自行识别单击/双击：第一下抬手就立即选中，不等待系统双击超时；
            // 若在双击时间窗内同一格再次被点按，再打开日期面板。
            .pointerInput(date) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val firstUp = waitForUpOrCancellation()
                    if (firstUp != null) {
                        haptics.tick()
                        currentOnClick()
                        val doubleTapped = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                            awaitFirstDown(requireUnconsumed = false)
                            waitForUpOrCancellation() != null
                        } ?: false
                        if (doubleTapped) {
                            haptics.tick()
                            currentOnDoubleClick()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = date.dayOfMonth.toString(),
                fontSize = if (actual || isToday || selected) 15.sp else 14.sp,
                lineHeight = 17.sp,
                fontWeight = if (actual || isToday || selected) FontWeight.Bold else FontWeight.Medium,
                color = if (actual) Color.White else scheme.onSurface
            )
            if (intimacyMethods.isNotEmpty() || ovulation) {
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.height(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    intimacyMethods.forEach { protection ->
                        ProtectionIcon(
                            protection = protection,
                            size = 10.dp,
                            tint = if (actual) Color.White else protectionColor(protection)
                        )
                    }
                    if (ovulation) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (actual) Color.White else ovulationColor)
                        )
                    }
                }
            } else if (!actual) {
                Spacer(Modifier.height(9.dp))
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String, filled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (filled) color else color.copy(alpha = 0.14f))
                .border(if (filled) 0.dp else 1.4.dp, color, RoundedCornerShape(3.dp))
        )
        Spacer(Modifier.width(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LegendDiamond(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(11.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color.copy(alpha = 0.22f))
        )
        Spacer(Modifier.width(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LegendOvulationDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RegularityChip(analysis: CycleAnalysis) {
    val palette = LocalLovePalette.current
    val color = when (analysis.regularity) {
        Regularity.REGULAR -> palette.accent
        Regularity.IRREGULAR -> palette.ovulation
        Regularity.INSUFFICIENT -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = if (palette.dark) 0.20f else 0.11f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(
            text = analysis.regularity.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PeriodSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(loveGlassBrush(palette))
            .border(1.dp, loveGlassRim(palette), shape),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(palette.accent),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = "搜索日期，如 2026-12 或 12月18日",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
                if (value.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { onValueChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空搜索",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun PeriodGridCard(
    record: PeriodRecord,
    info: PeriodInfo?,
    today: LocalDate,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val periodColor = palette.period
    val ongoing = record.endDate == null
    val duration = record.endDate?.let { ChronoUnit.DAYS.between(record.startDate, it).toInt() + 1 }
    val endText = record.endDate?.let { end ->
        if (end.year == record.startDate.year) "${end.monthValue}月${end.dayOfMonth}日"
        else "${end.year}年${end.monthValue}月${end.dayOfMonth}日"
    }
    SolidCard(
        modifier = modifier.heightIn(min = 104.dp),
        padding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick,
        onLongClick = onLongClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${record.startDate.monthValue}月${record.startDate.dayOfMonth}日",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(periodColor.copy(alpha = if (palette.dark) 0.24f else 0.13f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (ongoing) "进行中" else "${duration ?: 0}天",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = periodColor,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = "${record.startDate.year}年 · ${if (ongoing) "开始" else "至 $endText"}",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(periodColor.copy(alpha = 0.75f)))
            Spacer(Modifier.width(5.dp))
            Text(
                text = info?.intervalFromPrevious?.let { "间隔 $it 天" } ?: "首次记录",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private fun periodMatches(record: PeriodRecord, today: LocalDate, q: String): Boolean {
    val start = record.startDate
    val end = record.endDate
    val endLabel = end?.let { "${it.monthValue}月${it.dayOfMonth}日" } ?: "进行中"
    val status = if (end == null) "进行中 仅开始日" else "已结束 ${ChronoUnit.DAYS.between(start, end).toInt() + 1}天"
    val haystack = buildString {
        append(start.formatIso()).append(' ')
        append("${start.year}年${start.monthValue}月${start.monthValue}月${start.dayOfMonth}日 ${start.monthValue}月${start.dayOfMonth}日 ")
        append(end?.formatIso() ?: "进行中").append(' ')
        append(endLabel).append(' ')
        append("${start.year}年${start.monthValue}月 ")
        append(status).append(' ')
        append("经期 月经")
    }.lowercase(Locale.ROOT)
    return q.split(Regex("\\s+")).filter { it.isNotBlank() }.all { haystack.contains(it) }
}

@Composable
private fun MonthYearPickerSheet(
    current: YearMonth,
    onPick: (YearMonth) -> Unit,
    onDismiss: () -> Unit
) {
    var year by remember { mutableIntStateOf(current.year) }
    val accent = LocalLovePalette.current.accent
    val scheme = MaterialTheme.colorScheme
    LoveSheet(onDismiss = onDismiss) {
        Text(
            text = "选择年月",
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MonthArrow(icon = Icons.Rounded.ChevronLeft, description = "上一年", onClick = { year -= 1 })
            Text(
                text = "${year}年",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface
            )
            MonthArrow(icon = Icons.Rounded.ChevronRight, description = "下一年", onClick = { year += 1 })
        }
        Spacer(Modifier.height(10.dp))
        for (row in 0 until 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (column in 0 until 4) {
                    val month = row * 4 + column + 1
                    val selected = year == current.year && month == current.monthValue
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(shape)
                            .background(if (selected) accent else scheme.surfaceContainerHigh)
                            .clickable { onPick(YearMonth.of(year, month)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${month}月",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) scheme.onPrimary else scheme.onSurface
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun PeriodDaySheet(
    date: LocalDate,
    today: LocalDate,
    periods: List<PeriodRecord>,
    vm: AppViewModel,
    onMessage: (String) -> Unit,
    onEditPeriod: (PeriodRecord) -> Unit,
    onAddPastPeriod: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val weekday = remember(date) { date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.CHINA) }
    var saving by remember { mutableStateOf(false) }
    val record = if (date.isAfter(today)) null else periods.firstOrNull {
        !date.isBefore(it.startDate) && (it.endDate?.let { end -> !date.isAfter(end) } ?: (date == it.startDate))
    }
    val ongoing = periods.firstOrNull { it.endDate == null }
    fun attempt(editingId: String?, start: LocalDate, end: LocalDate?) {
        if (saving) return
        saving = true
        vm.savePeriod(editingId, start, end) { error ->
            saving = false
            if (error != null) onMessage(error) else {
                onMessage("已保存")
                onDismiss()
            }
        }
    }
    LoveSheet(onDismiss = { if (!saving) onDismiss() }) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${date.monthValue}月${date.dayOfMonth}日",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${date.year}年 · $weekday",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant
                )
            }
            if (record != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.period.copy(alpha = if (palette.dark) 0.24f else 0.13f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "经期中",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.period
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "双击日历日期打开这个面板；确认保存前不会写入记录。",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        if (record != null) {
            val endText = record.endDate?.let { "${it.monthValue}月${it.dayOfMonth}日" } ?: "进行中"
            Text(
                text = "本次经期：${record.startDate.monthValue}月${record.startDate.dayOfMonth}日 – $endText",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            if (record.endDate == null) {
                Text(
                    text = "结束日期会保存为 ${date.monthValue}月${date.dayOfMonth}日，之后可在记录卡片中随时修改。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = if (saving) "保存中…" else "结束经期（至 ${date.monthValue}月${date.dayOfMonth}日）",
                    icon = Icons.Rounded.Check,
                    onClick = { attempt(record.id, record.startDate, date) },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedSoftButton(
                    text = "编辑开始日期或详情",
                    icon = Icons.Rounded.Edit,
                    onClick = { onEditPeriod(record) },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                PrimaryButton(
                    text = "编辑这次经期",
                    icon = Icons.Rounded.Edit,
                    onClick = { onEditPeriod(record) },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else if (date.isAfter(today)) {
            Text(
                text = "不能记录未来日期",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            OutlinedSoftButton(
                text = "关闭",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        } else if (ongoing != null && !date.isBefore(ongoing.startDate)) {
            // 经期尚未结束时，中间日期不连续标记；在这里可以把选择的那一天设为实际结束日期。
            Text(
                text = "正在进行的经期从 ${ongoing.startDate.monthValue}月${ongoing.startDate.dayOfMonth}日开始，目前只记录开始日；确认结束后才会连续标记。",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (saving) "保存中…" else "结束经期（至 ${date.monthValue}月${date.dayOfMonth}日）",
                icon = Icons.Rounded.Check,
                onClick = { attempt(ongoing.id, ongoing.startDate, date) },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedSoftButton(
                text = "编辑正在进行的经期",
                icon = Icons.Rounded.Edit,
                onClick = { onEditPeriod(ongoing) },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            if (date.isBefore(today)) {
                // 历史日期优先补记一段已经结束的经期，打开编辑器时预填开始与建议结束日期。
                PrimaryButton(
                text = if (saving) "保存中…" else "补记历史经期",
                    icon = Icons.Rounded.CalendarMonth,
                    onClick = { onAddPastPeriod(date) },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                if (ongoing != null) {
                    OutlinedSoftButton(
                        text = "编辑正在进行的经期",
                        icon = Icons.Rounded.Edit,
                        onClick = { onEditPeriod(ongoing) },
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedSoftButton(
                        text = "从这一天开始，尚未结束",
                        icon = Icons.Rounded.WaterDrop,
                        onClick = { attempt(null, date, null) },
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                // 今天且不在任何经期中：开始新的经期，结束日期留空，之后双击结束日期手动结束。
                Text(
                    text = "开始后结束日期暂时留空，之后在日历上双击实际结束的日期即可手动结束。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = if (saving) "保存中…" else "从今天开始经期",
                    icon = Icons.Rounded.WaterDrop,
                    onClick = { attempt(null, date, null) },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedSoftButton(
                    text = "补记今天已结束的经期",
                    icon = Icons.Rounded.CalendarMonth,
                    onClick = { onAddPastPeriod(date) },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
