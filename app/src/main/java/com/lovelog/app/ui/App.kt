package com.lovelog.app.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lovelog.app.AppViewModel
import com.lovelog.app.model.ActiveTimer
import com.lovelog.app.model.ImportCounts
import com.lovelog.app.model.Protection
import com.lovelog.app.model.TimerStage
import com.lovelog.app.model.stageOrLegacy
import com.lovelog.app.model.formatTimerClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.floor
import kotlin.math.roundToInt

private data class DockTab(val label: String, val icon: ImageVector)

private fun ImportCounts.text(): String =
    "新增 $newCount 条 · 更新 $updatedCount 条 · 保留较新版本 $keptCount 条 · 冲突保留本机 $conflictCount 条"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun App() {
    val vm: AppViewModel = viewModel()
    val haptics = rememberLoveHaptics()
    val ui by vm.ui.collectAsState()
    val data = ui.data
    val settings = data.settings
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Short)
        }
    }

    val backgroundFile = remember(settings.backgroundFile) {
        if (settings.backgroundFile != null) runCatching { vm.backgroundFile() }.getOrNull() else null
    }
    val backgroundBitmap = rememberBackgroundBitmap(backgroundFile, ui.backgroundRevision)
    val palette = rememberLovePalette(settings, backgroundBitmap, ui.backgroundRevision)
    val activeTimer = data.activeTimer
    val timerPillActive = activeTimer != null && activeTimer.stageOrLegacy() != TimerStage.READY
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var recordMonthOverlayOpen by remember { mutableStateOf(false) }
    var dismissRecordMonthSignal by remember { mutableIntStateOf(0) }
    var trendChartTouching by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = selectedTab.coerceIn(0, 3), pageCount = { 4 })
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().drop(1).collect { page ->
            selectedTab = page
        }
    }
    fun goToTab(index: Int) {
        val target = index.coerceIn(0, 3)
        if (recordMonthOverlayOpen) {
            dismissRecordMonthSignal++
            recordMonthOverlayOpen = false
        }
        trendChartTouching = false
        selectedTab = target
        scope.launch { pagerState.animateScrollToPage(target) }
    }
    var showAddChoice by remember { mutableStateOf(false) }
    var showTimerFullscreen by remember { mutableStateOf(false) }
    var showManualRecord by remember { mutableStateOf(false) }
    var manualInitialProtection by remember { mutableStateOf(Protection.CONDOM) }
    var manualEditingId by remember { mutableStateOf<String?>(null) }
    var detailRecordId by remember { mutableStateOf<String?>(null) }
    var periodEditorOpen by remember { mutableStateOf(false) }
    var editingPeriodId by remember { mutableStateOf<String?>(null) }
    var periodPresetStart by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var periodPresetEnd by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var showLan by remember { mutableStateOf(false) }
    var settingsRoute by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingBackupAction by remember { mutableStateOf<String?>(null) }
    var importBusy by remember { mutableStateOf(false) }

    // 返回键严格按“最上层界面优先”消费：先关闭加号菜单，再回到记录页；
    // 没有任何弹层且已在记录页时此处理器关闭，由系统正常退出。
    BackHandler(enabled = showAddChoice || settingsRoute != null || selectedTab != 0) {
        when {
            showAddChoice -> showAddChoice = false
            settingsRoute != null -> settingsRoute = null
            selectedTab != 0 -> goToTab(0)
        }
    }

    val context = LocalContext.current
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            vm.applyBackground(uri) { error -> showMessage(error ?: "自定义背景已更新") }
        }
    }
    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            vm.exportBackupTo(uri) { error -> showMessage(error ?: "JSON 备份已导出") }
        }
    }
    val importJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.previewBackupFromUri(uri) { error ->
                showMessage(error ?: "已读取备份，请核对预览并确认导入")
            }
        }
    }

    LoveLogTheme(palette) {
        Box(modifier = Modifier.fillMaxSize()) {
            LoveBackground(palette = palette, backgroundBitmap = backgroundBitmap, opacity = settings.backgroundOpacity)

            if (!ui.loaded) {
                Box(modifier = Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.accent)
                }
            } else {
                AnimatedContent(
                    targetState = settingsRoute,
                    transitionSpec = {
                        if (targetState != null) {
                            (slideInHorizontally(tween(280)) { it } + fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(tween(230)) { -it / 3 } + fadeOut(tween(170)))
                        } else {
                            (slideInHorizontally(tween(250)) { -it / 3 } + fadeIn(tween(190))) togetherWith
                                (slideOutHorizontally(tween(260)) { it } + fadeOut(tween(180)))
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "themeSecondaryTransition"
                ) { route ->
                    if (route != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                        ) {
                            when (route) {
                                "theme" -> ThemeScreen(
                                    vm = vm,
                                    data = data,
                                    backgroundBitmap = backgroundBitmap,
                                    onPickBackground = { backgroundLauncher.launch(arrayOf("image/*")) },
                                    onMessage = showMessage,
                                    onBack = { settingsRoute = null },
                                    modifier = Modifier.fillMaxSize()
                                )
                                "report" -> ReportExportScreen(
                                    data = data,
                                    onBack = { settingsRoute = null },
                                    modifier = Modifier.fillMaxSize()
                                )
                                "backup" -> BackupScreen(
                                    onExportJson = { pendingBackupAction = "export_json" },
                                    onImportJson = { pendingBackupAction = "import_json" },
                                    onOpenLan = { showLan = true },
                                    onBack = { settingsRoute = null },
                                    modifier = Modifier.fillMaxSize()
                                )
                                else -> ProfileEditorScreen(
                                    vm = vm,
                                    data = data,
                                    onMessage = showMessage,
                                    onBack = { settingsRoute = null },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    } else Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(bottom = if (timerPillActive) 62.dp else 0.dp)
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            // 月度图表区域由 TrendScreen 内部切年份；其余区域都交给外层 Pager。
                            userScrollEnabled = !recordMonthOverlayOpen && !trendChartTouching,
                            flingBehavior = PagerDefaults.flingBehavior(
                                state = pagerState,
                                pagerSnapDistance = PagerSnapDistance.atMost(1),
                                snapPositionalThreshold = 0.18f
                            ),
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            when (page) {
                                0 -> RecordScreen(
                                    records = data.sexRecords,
                                    activeTimer = activeTimer,
                                    onRecordClick = { detailRecordId = it.id },
                                    onRecordEdit = { record ->
                                        detailRecordId = null
                                        manualEditingId = record.id
                                        showManualRecord = true
                                    },
                                    onMonthOverlayChanged = { recordMonthOverlayOpen = it },
                                    dismissMonthSignal = dismissRecordMonthSignal,
                                    modifier = Modifier.fillMaxSize()
                                )
                                1 -> PeriodScreen(
                                    vm = vm,
                                    periods = data.periodRecords,
                                    sexRecords = data.sexRecords,
                                    onAddPeriod = {
                                        editingPeriodId = null
                                        periodPresetStart = null
                                        periodPresetEnd = null
                                        periodEditorOpen = true
                                    },
                                    onEditPeriod = {
                                        editingPeriodId = it.id
                                        periodPresetStart = null
                                        periodPresetEnd = null
                                        periodEditorOpen = true
                                    },
                                    onAddPastPeriod = { date ->
                                        editingPeriodId = null
                                        periodPresetStart = date
                                        periodPresetEnd = null
                                        periodEditorOpen = true
                                    },
                                    onSexClick = { detailRecordId = it.id },
                                    onMessage = showMessage,
                                    modifier = Modifier.fillMaxSize()
                                )
                                2 -> TrendScreen(
                                    records = data.sexRecords,
                                    modifier = Modifier.fillMaxSize(),
                                    onChartTouchChanged = { trendChartTouching = it }
                                )
                                else -> SettingsScreen(
                                    profile = data.settings,
                                    onOpenTheme = { settingsRoute = "theme" },
                                    onOpenProfile = { settingsRoute = "profile" },
                                    onOpenBackup = { settingsRoute = "backup" },
                                    onOpenReport = {
                                        settingsRoute = "report"
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }

            if (ui.loaded) {
                if (settingsRoute == null) Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedVisibility(
                        visible = timerPillActive && !showTimerFullscreen && !recordMonthOverlayOpen,
                        enter = fadeIn() + slideInVertically { it / 3 },
                        exit = fadeOut() + slideOutVertically { it / 3 }
                    ) {
                        activeTimer?.let { timer ->
                            ActiveTimerPill(timer = timer, onClick = { showTimerFullscreen = true })
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    SwipeLinkedDock(
                        selected = selectedTab,
                        pagerState = pagerState,
                        onSelect = { index -> goToTab(index) }
                    )
                }

                if (settingsRoute == null) AnimatedVisibility(
                    visible = showAddChoice,
                    modifier = Modifier.fillMaxSize(),
                    enter = fadeIn(tween(150)) + scaleIn(
                        transformOrigin = TransformOrigin(1f, 1f),
                        initialScale = 0.90f,
                        animationSpec = tween(190)
                    ),
                    exit = fadeOut(tween(120)) + scaleOut(
                        transformOrigin = TransformOrigin(1f, 1f),
                        targetScale = 0.94f,
                        animationSpec = tween(140)
                    )
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(role = Role.Button) { showAddChoice = false }
                        )
                        GlassAddMenu(
                            onStartTimer = {
                                showAddChoice = false
                                if (activeTimer != null) {
                                    showTimerFullscreen = true
                                } else {
                                    vm.startTimer(Protection.CONDOM) { err ->
                                        if (err == null) showTimerFullscreen = true else showMessage(err)
                                    }
                                }
                            },
                            onRecordOnce = {
                                showAddChoice = false
                                manualEditingId = null
                                manualInitialProtection = Protection.CONDOM
                                showManualRecord = true
                            },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(
                                    end = 22.dp,
                                    bottom = if (timerPillActive) 254.dp else 188.dp
                                )
                        )
                    }
                }

                if (settingsRoute == null && pagerState.currentPage == 0 && !recordMonthOverlayOpen) {
                    val fabRotation by animateFloatAsState(
                        targetValue = if (showAddChoice) 90f else 0f,
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
                        label = "fabIconRotation"
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 24.dp, bottom = if (timerPillActive) 182.dp else 116.dp)
                            .size(58.dp)
                            .shadow(
                                10.dp,
                                CircleShape,
                                ambientColor = palette.accent.copy(alpha = 0.32f),
                                spotColor = Color.Black.copy(alpha = 0.20f)
                            )
                            .clip(CircleShape)
                            .background(floatingGlassBrush(palette, tint = 0.16f))
                            .border(
                                1.2.dp,
                                Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (palette.dark) 0.72f else 0.98f),
                                        palette.accent.copy(alpha = if (palette.dark) 0.42f else 0.50f),
                                        Color.White.copy(alpha = if (palette.dark) 0.26f else 0.76f)
                                    )
                                ),
                                CircleShape
                            )
                            .clickable(role = Role.Button) {
                                haptics.tick()
                                showAddChoice = !showAddChoice
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (showAddChoice) Icons.Rounded.Close else Icons.Rounded.Add,
                            contentDescription = if (showAddChoice) "关闭新增菜单" else "新增记录",
                            tint = palette.accent,
                            modifier = Modifier
                                .size(30.dp)
                                .rotate(fabRotation)
                        )
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = if (settingsRoute != null) 24.dp else if (timerPillActive) 176.dp else 108.dp)
                )
            }
        }

        if (showTimerFullscreen && activeTimer != null) {
            FullScreenTimer(
                vm = vm,
                timer = activeTimer,
                backgroundBitmap = backgroundBitmap,
                backgroundOpacity = settings.backgroundOpacity,
                onMinimize = { showTimerFullscreen = false },
                onSaved = {
                    showTimerFullscreen = false
                    showMessage("已保存")
                },
                onDiscarded = {
                    showTimerFullscreen = false
                    showMessage("已放弃本次计时")
                }
            )
        }
        if (showManualRecord) {
            val editingRecord = manualEditingId?.let { id -> data.sexRecords.firstOrNull { it.id == id } }
            ManualRecordSheet(
                vm = vm,
                editing = editingRecord,
                initialProtection = manualInitialProtection,
                onSaved = {
                    showManualRecord = false
                    manualEditingId = null
                },
                onDismiss = {
                    showManualRecord = false
                    manualEditingId = null
                }
            )
        }
        detailRecordId?.let { id ->
            val record = data.sexRecords.firstOrNull { it.id == id }
            if (record != null) {
                SexDetailSheet(
                    record = record,
                    onDismiss = { detailRecordId = null }
                )
            }
        }
        if (periodEditorOpen) {
            val editingPeriod = editingPeriodId?.let { id -> data.periodRecords.firstOrNull { it.id == id } }
            PeriodEditorSheet(
                vm = vm,
                editing = editingPeriod,
                presetStart = periodPresetStart,
                presetEnd = periodPresetEnd,
                onSaved = {
                    periodEditorOpen = false
                    editingPeriodId = null
                    periodPresetStart = null
                    periodPresetEnd = null
                },
                onDismiss = {
                    periodEditorOpen = false
                    editingPeriodId = null
                    periodPresetStart = null
                    periodPresetEnd = null
                }
            )
        }
        if (showLan) {
            LanTransferDialog(
                vm = vm,
                onDismiss = { showLan = false },
                onMessage = showMessage
            )
        }
        pendingBackupAction?.let { action ->
            if (action == "export_json") {
                ConfirmDialog(
                    title = "确认导出 JSON 备份？",
                    message = "将导出全部 ${data.sexRecords.size} 条亲密记录和 ${data.periodRecords.size} 条经期记录。\n\n备份文件为可读 JSON，请妥善保管，不要发送给不信任的人。自定义背景、外观设置和进行中的计时不包含在备份内。",
                    confirmLabel = "确认导出",
                    onConfirm = {
                        pendingBackupAction = null
                        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US))
                        exportJsonLauncher.launch("LoveLog_备份_${stamp}.json")
                    },
                    onDismiss = { pendingBackupAction = null },
                    dismissLabel = "取消"
                )
            } else {
                ConfirmDialog(
                    title = "确认导入 JSON 备份？",
                    message = "导入前会读取并检查文件，再显示合并预览供你二次确认。\n\n导入只会增量合并记录，不会清空本机数据，也不会修改外观设置或进行中的计时。",
                    confirmLabel = "选择备份文件",
                    onConfirm = {
                        pendingBackupAction = null
                        importJsonLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
                    },
                    onDismiss = { pendingBackupAction = null },
                    dismissLabel = "取消"
                )
            }
        }

        ui.pendingImport?.let { plan ->
            ConfirmDialog(
                title = "确认导入这份 JSON 备份？",
                message = "已校验备份，预估合并结果：\n${plan.preview.text()}\n\n合并规则：只增量合并亲密记录与经期记录，相同记录保留较新的版本；不会清空本机数据，也不会修改外观设置或进行中的计时。",
                confirmLabel = if (importBusy) "正在导入…" else "确认导入",
                confirmEnabled = !importBusy,
                onConfirm = {
                    if (!importBusy) {
                        importBusy = true
                        vm.confirmPendingImport { outcome, error ->
                            importBusy = false
                            if (outcome != null) {
                                showMessage("导入完成：${outcome.counts.text()}")
                            } else {
                                showMessage(error ?: "导入失败，本机数据未修改")
                            }
                        }
                    }
                },
                onDismiss = {
                    if (!importBusy) {
                        vm.dismissPendingImport()
                        showMessage("已取消导入，本机数据没有变化")
                    }
                },
                dismissLabel = "取消"
            )
        }
    }
}

@Composable
private fun GlassAddMenu(
    onStartTimer: () -> Unit,
    onRecordOnce: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLovePalette.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .widthIn(min = 168.dp, max = 208.dp)
            .shadow(
                14.dp,
                shape,
                ambientColor = palette.accent.copy(alpha = 0.20f),
                spotColor = Color.Black.copy(alpha = 0.18f)
            )
            .clip(shape)
            .background(floatingGlassBrush(palette))
            .border(
                1.dp,
                if (palette.reduceTransparency) SolidColor(loveGlassRim(palette))
                else Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (palette.dark) 0.46f else 0.98f),
                        palette.accent.copy(alpha = if (palette.dark) 0.34f else 0.36f),
                        Color.White.copy(alpha = if (palette.dark) 0.20f else 0.74f)
                    )
                ),
                shape
            )
            .padding(6.dp)
    ) {
        GlassMenuItem(
            title = "开始计时",
            icon = Icons.Rounded.Timer,
            accent = palette.accent,
            onClick = onStartTimer
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(1.dp)
                .background(
                    if (palette.dark) Color.White.copy(alpha = 0.12f)
                    else palette.accent.copy(alpha = 0.12f)
                )
        )
        GlassMenuItem(
            title = "记录一次",
            icon = Icons.Rounded.Edit,
            accent = palette.accent,
            onClick = onRecordOnce
        )
    }
}

/** Frosted surface for floating glass controls, kept denser than page cards for legibility. */
private fun floatingGlassBrush(palette: LovePalette, tint: Float = 0f): Brush {
    val (topAlpha, bottomAlpha) = when {
        palette.reduceTransparency -> if (palette.dark) 0.99f to 0.97f else 0.985f to 0.965f
        palette.dark -> 0.95f to 0.89f
        else -> 0.94f to 0.88f
    }
    val base = if (tint > 0f) lerpColor(palette.cardSolid, palette.accent, tint) else palette.cardSolid
    val top = lerpColor(base, Color.White, if (palette.dark) 0.08f else 0.06f)
    return Brush.verticalGradient(listOf(top.copy(alpha = topAlpha), base.copy(alpha = bottomAlpha)))
}

@Composable
private fun GlassMenuItem(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    val palette = LocalLovePalette.current
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberLoveHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .clickable(role = Role.Button) { haptics.tick(); onClick() }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(palette.accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface
        )
    }
}

@Composable
private fun ActiveTimerPill(timer: ActiveTimer, onClick: () -> Unit) {
    val palette = LocalLovePalette.current
    val haptics = rememberLoveHaptics()
    val content = MaterialTheme.colorScheme.onSurface
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val now by produceState(initialValue = System.currentTimeMillis(), timer.startedAt, timer.pausedAt, timer.pausedTotalMs) {
        while (true) {
            value = System.currentTimeMillis()
            delay(500L)
        }
    }
    val elapsed = timer.elapsedSecondsAt(now)
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSolid)
            .border(1.dp, palette.cardBorder, shape)
            .clickable(role = Role.Button) { haptics.tick(); onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Timer, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when (timer.stageOrLegacy()) {
                    com.lovelog.app.model.TimerStage.READY -> "亲密计时 · 等待开始"
                    com.lovelog.app.model.TimerStage.RUNNING -> "亲密计时进行中"
                    com.lovelog.app.model.TimerStage.PAUSED -> "亲密计时已暂停"
                    com.lovelog.app.model.TimerStage.FINISHED -> "亲密计时已结束 · 去保存"
                },
                style = MaterialTheme.typography.labelMedium,
                color = secondary
            )
            Text(
                text = formatTimerClock(elapsed),
                style = MaterialTheme.typography.titleMedium,
                color = content,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = "打开",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accent,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.accent.copy(alpha = 0.12f))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun FloatingDock(
    selected: Int,
    onSelect: (Int) -> Unit
) {
    val palette = LocalLovePalette.current
    val dark = palette.dark
    val tabs = remember {
        listOf(
            DockTab("记录", Icons.Rounded.Favorite),
            DockTab("经期", Icons.Rounded.WaterDrop),
            DockTab("趋势", Icons.Rounded.ShowChart),
            DockTab("设置", Icons.Rounded.Settings)
        )
    }
    val currentOnSelect by rememberUpdatedState(onSelect)
    val haptics = rememberLoveHaptics()
    val density = LocalDensity.current
    val tabCenters = remember { FloatArray(tabs.size) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubX by remember { mutableFloatStateOf(0f) }
    var scrubIndex by remember { mutableIntStateOf(-1) }
    val shape = RoundedCornerShape(32.dp)
    val activeIndex = if (isScrubbing && scrubIndex in tabs.indices) scrubIndex else selected

    fun indexAt(x: Float): Int =
        tabs.indices.minByOrNull { abs(tabCenters[it] - x) } ?: 0

    Box(modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    20.dp,
                    shape,
                    ambientColor = palette.accent.copy(alpha = 0.20f),
                    spotColor = palette.accent.copy(alpha = 0.26f)
                )
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            palette.cardSolid.copy(alpha = if (dark) 0.72f else 0.64f),
                            palette.cardSolid.copy(alpha = if (dark) 0.52f else 0.46f)
                        )
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.30f else 0.90f),
                            palette.glassStroke,
                            palette.accent.copy(alpha = 0.20f),
                            Color.White.copy(alpha = if (dark) 0.10f else 0.52f)
                        )
                    ),
                    shape
                )
                .pointerInput(tabs.size) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val held = withTimeoutOrNull((viewConfiguration.longPressTimeoutMillis - 50L).coerceAtLeast(120L)) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) break
                                if (!change.pressed) return@withTimeoutOrNull false
                                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    return@withTimeoutOrNull false
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            true
                        }
                        if (held != null) return@awaitEachGesture
            haptics.tick()
                        var index = indexAt(down.position.x)
                        isScrubbing = true
                        scrubX = down.position.x
                        scrubIndex = index
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                change.consume()
                                if (!change.pressed) break
                                scrubX = change.position.x
                                val next = indexAt(change.position.x)
                                if (next != index) {
                                    index = next
                                    scrubIndex = index
                haptics.tick()
                                }
                            }
                        } finally {
                            isScrubbing = false
                            currentOnSelect(index)
                        }
                    }
                }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { index, tab ->
                val focused = index == activeIndex
                val scale by animateFloatAsState(
                    targetValue = if (focused) 1.10f else 1f,
                    animationSpec = tween(170),
                    label = "dockScale"
                )
                val lift by animateDpAsState(
                    targetValue = if (focused) (-1).dp else 0.dp,
                    animationSpec = tween(170),
                    label = "dockLift"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .onGloballyPositioned { coordinates ->
                            tabCenters[index] = coordinates.boundsInParent().center.x
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationY = lift.toPx()
                        }
                        .clip(RoundedCornerShape(24.dp))
                        .then(
                            if (focused) {
                                Modifier
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = if (dark) 0.18f else 0.66f),
                                                palette.accent.copy(alpha = if (dark) 0.28f else 0.15f)
                                            )
                                        )
                                    )
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = if (dark) 0.22f else 0.72f),
                                        RoundedCornerShape(24.dp)
                                    )
                            } else Modifier
                        )
                        .clickable(role = Role.Button) { currentOnSelect(index) }
                        .semantics { this.selected = index == selected }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = if (focused) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(23.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                        color = if (focused) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (isScrubbing && scrubIndex in tabs.indices) {
            val bubbleSize = 58.dp
            val bubbleShape = CircleShape
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (scrubX - with(density) { bubbleSize.toPx() / 2f }).roundToInt(),
                            y = with(density) { (-28).dp.roundToPx() }
                        )
                    }
                    .size(bubbleSize)
                    .shadow(14.dp, bubbleShape)
                    .clip(bubbleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (dark) 0.34f else 0.82f),
                                palette.cardSolid.copy(alpha = if (dark) 0.86f else 0.90f),
                                palette.accent.copy(alpha = if (dark) 0.30f else 0.24f)
                            )
                        )
                    )
                    .border(1.2.dp, Color.White.copy(alpha = if (dark) 0.42f else 0.92f), bubbleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tabs[scrubIndex].icon,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(27.dp)
                )
            }
        }
    }
}

/**
 * A quiet glass dock that is not a separate gesture target: its selection capsule, icon scale and
 * accent tint are driven by the pager's live scroll position, so they follow the finger exactly
 * while the page itself is being swiped. Tapping a tab still animates the pager to that page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeLinkedDock(
    selected: Int,
    pagerState: PagerState,
    onSelect: (Int) -> Unit
) {
    val palette = LocalLovePalette.current
    val dark = palette.dark
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberLoveHaptics()
    val tabs = remember {
        listOf(
            DockTab("记录", Icons.Rounded.Favorite),
            DockTab("经期", Icons.Rounded.WaterDrop),
            DockTab("趋势", Icons.Rounded.ShowChart),
            DockTab("设置", Icons.Rounded.Settings)
        )
    }
    val tabBounds = remember { mutableStateMapOf<Int, Rect>() }
    val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
        .coerceIn(0f, (tabs.size - 1).toFloat())
    val shape = RoundedCornerShape(24.dp)
    val interactionSources = remember { List(tabs.size) { MutableInteractionSource() } }
    val pressedStates = interactionSources.map { it.collectIsPressedAsState() }
    val pressedIndex = pressedStates.indexOfFirst { it.value }

    Box(modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            palette.cardSolid.copy(alpha = if (dark) 0.84f else 0.86f),
                            palette.cardSolid.copy(alpha = if (dark) 0.68f else 0.72f)
                        )
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.30f else 0.90f),
                            palette.glassStroke,
                            palette.accent.copy(alpha = 0.20f),
                            Color.White.copy(alpha = if (dark) 0.10f else 0.52f)
                        )
                    ),
                    shape
                )
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            if (tabBounds.size == tabs.size) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val base = floor(position).toInt().coerceIn(0, tabs.lastIndex)
                    val next = (base + 1).coerceAtMost(tabs.lastIndex)
                    val t = (position - base).coerceIn(0f, 1f)
                    val from = tabBounds[base] ?: return@Canvas
                    val to = tabBounds[next] ?: from
                    val center = lerp(from.center.x, to.center.x, t)
                    val pillWidth = lerp(from.width, to.width, t).coerceAtMost(size.width)
                    val left = (center - pillWidth / 2f).coerceIn(0f, (size.width - pillWidth).coerceAtLeast(0f))
                    val radius = CornerRadius(24.dp.toPx(), 24.dp.toPx())
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (dark) 0.18f else 0.70f),
                                palette.accent.copy(alpha = if (dark) 0.28f else 0.16f)
                            ),
                            startY = 0f,
                            endY = size.height
                        ),
                        topLeft = Offset(left, 0f),
                        size = Size(pillWidth, size.height),
                        cornerRadius = radius
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = if (dark) 0.16f else 0.58f),
                        topLeft = Offset(left + 1.dp.toPx(), 1.dp.toPx()),
                        size = Size(
                            (pillWidth - 2.dp.toPx()).coerceAtLeast(0f),
                            (size.height - 2.dp.toPx()).coerceAtLeast(0f)
                        ),
                        cornerRadius = radius,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    if (pressedIndex in tabs.indices) {
                        val pressedRect = tabBounds[pressedIndex] ?: return@Canvas
                        val pressedWidth = pressedRect.width.coerceAtMost(size.width)
                        val pressedLeft = (pressedRect.center.x - pressedWidth / 2f)
                            .coerceIn(0f, (size.width - pressedWidth).coerceAtLeast(0f))
                        drawRoundRect(
                            color = Color.Black.copy(alpha = if (dark) 0.16f else 0.055f),
                            topLeft = Offset(pressedLeft, 0f),
                            size = Size(pressedWidth, size.height),
                            cornerRadius = radius
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEachIndexed { index, tab ->
                    val raw = (1f - (position - index).absoluteValue).coerceIn(0f, 1f)
                    val proximity = raw * raw * (3f - 2f * raw)
                    val scale = 1f + 0.10f * proximity
                    val lift = (-1f * proximity).dp
                    val tint = lerpColor(scheme.onSurfaceVariant, palette.accent, proximity)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { coordinates ->
                                tabBounds[index] = coordinates.boundsInParent()
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationY = lift.toPx()
                            }
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(
                                interactionSource = interactionSources[index],
                                indication = null,
                                role = Role.Button
                            ) {
                                haptics.tick()
                                onSelect(index)
                            }
                            .semantics { this.selected = index == selected }
                            .padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(23.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (proximity > 0.25f) FontWeight.Bold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
