package com.lovelog.app

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.graphics.toArgb
import com.lovelog.app.data.AppRepository
import com.lovelog.app.data.BackupCodec
import com.lovelog.app.data.MergeOutcome
import com.lovelog.app.data.RecordRules
import com.lovelog.app.model.ActiveTimer
import com.lovelog.app.model.AppData
import com.lovelog.app.model.AppSettings
import com.lovelog.app.model.ImportPlan
import com.lovelog.app.model.PaletteMode
import com.lovelog.app.model.PeriodRecord
import com.lovelog.app.model.ProfileData
import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.SexSource
import com.lovelog.app.model.ThemeMode
import com.lovelog.app.model.TimerStage
import com.lovelog.app.model.stageOrLegacy
import com.lovelog.app.model.toLocalDate
import com.lovelog.app.ui.extractAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max

data class AppUiState(
    val data: AppData = AppData(),
    val loaded: Boolean = false,
    val pendingImport: ImportPlan? = null,
    val backgroundRevision: Int = 0
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: AppRepository = (application as LoveLogApplication).repository
    private val mutex = Mutex()
    private val _ui = MutableStateFlow(AppUiState())
    val ui: StateFlow<AppUiState> = _ui.asStateFlow()
    private val context get() = getApplication<Application>()

    init {
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) { repository.load() }
            _ui.update { it.copy(data = data, loaded = true) }
        }
    }

    private fun mutate(
        onResult: (String?) -> Unit = {},
        block: (AppData) -> AppData
    ) {
        viewModelScope.launch {
            var error: String? = null
            mutex.withLock {
                val current = _ui.value
                try {
                    val next = block(current.data)
                    if (next != current.data) {
                        withContext(Dispatchers.IO) { repository.save(next) }
                        _ui.value = current.copy(data = next)
                    }
                } catch (e: Exception) {
                    error = e.message?.takeIf { it.isNotBlank() } ?: "保存失败，请重试"
                }
            }
            onResult(error)
        }
    }

    // ---------- Timer ----------
    /** Creates a prepared timer in READY state; timing only starts after beginTimer(). */
    fun startTimer(protection: Protection = Protection.CONDOM, onResult: (String?) -> Unit = {}) {
        mutate(onResult) { data ->
            if (data.activeTimer != null) throw IllegalStateException("已有进行中的计时")
            data.copy(
                activeTimer = ActiveTimer(
                    recordId = UUID.randomUUID().toString(),
                    protection = Protection.CONDOM,
                    startedAt = System.currentTimeMillis(),
                    stage = TimerStage.READY.name
                )
            )
        }
    }

    fun beginTimer(at: Long = System.currentTimeMillis(), onResult: (String?) -> Unit = {}) {
        mutate(onResult) { data ->
            val timer = data.activeTimer ?: throw IllegalStateException("没有待开始的计时")
            if (timer.stageOrLegacy() != TimerStage.READY) throw IllegalStateException("计时已经开始")
            data.copy(
                activeTimer = timer.copy(
                    startedAt = at,
                    pausedAt = null,
                    pausedTotalMs = 0L,
                    stage = TimerStage.RUNNING.name
                )
            )
        }
    }

    fun pauseTimer(at: Long = System.currentTimeMillis(), onResult: (String?) -> Unit = {}) {
        mutate(onResult) { data ->
            val timer = data.activeTimer ?: throw IllegalStateException("没有进行中的计时")
            when (timer.stageOrLegacy()) {
                TimerStage.READY -> throw IllegalStateException("请先开始计时")
                TimerStage.PAUSED, TimerStage.FINISHED -> data
                TimerStage.RUNNING -> data.copy(
                    activeTimer = timer.copy(
                        pausedAt = max(at, timer.startedAt),
                        stage = TimerStage.PAUSED.name
                    )
                )
            }
        }
    }

    fun resumeTimer(at: Long = System.currentTimeMillis(), onResult: (String?) -> Unit = {}) {
        mutate(onResult) { data ->
            val timer = data.activeTimer ?: throw IllegalStateException("没有进行中的计时")
            if (timer.stageOrLegacy() != TimerStage.PAUSED) throw IllegalStateException("计时不在暂停状态")
            val pausedAt = timer.pausedAt ?: return@mutate data
            val pausedDelta = (at - pausedAt).coerceAtLeast(0L)
            data.copy(
                activeTimer = timer.copy(
                    pausedAt = null,
                    pausedTotalMs = timer.pausedTotalMs + pausedDelta,
                    stage = TimerStage.RUNNING.name
                )
            )
        }
    }

    /** Freezes the elapsed time and moves the timer to FINISHED, ready to choose a method. */
    fun finishTimer(at: Long = System.currentTimeMillis(), onResult: (String?) -> Unit = {}) {
        mutate(onResult) { data ->
            val timer = data.activeTimer ?: throw IllegalStateException("没有进行中的计时")
            when (timer.stageOrLegacy()) {
                TimerStage.READY -> throw IllegalStateException("计时尚未开始")
                TimerStage.FINISHED -> data
                TimerStage.PAUSED -> data.copy(activeTimer = timer.copy(stage = TimerStage.FINISHED.name))
                TimerStage.RUNNING -> data.copy(
                    activeTimer = timer.copy(
                        pausedAt = max(at, timer.startedAt),
                        stage = TimerStage.FINISHED.name
                    )
                )
            }
        }
    }

    fun discardTimer(onResult: (String?) -> Unit = {}) {
        mutate(onResult) { data ->
            if (data.activeTimer == null) data else data.copy(activeTimer = null)
        }
    }

    fun stopTimer(
        protection: Protection,
        endedAtOverride: Long? = null,
        onResult: (String?) -> Unit = {}
    ) {
        mutate(onResult) { data ->
            val timer = data.activeTimer ?: throw IllegalStateException("没有进行中的计时")
            if (timer.stageOrLegacy() != TimerStage.FINISHED) throw IllegalStateException("请先结束计时")
            val now = endedAtOverride ?: timer.pausedAt ?: System.currentTimeMillis()
            val endedAt = max(now, timer.startedAt)
            val elapsedMs = (endedAt - timer.startedAt - timer.pausedTotalMs).coerceAtLeast(0L)
            val record = SexRecord(
                id = timer.recordId,
                startedAt = timer.startedAt,
                endedAt = endedAt,
                durationSeconds = elapsedMs / 1000L,
                protection = protection,
                source = SexSource.TIMER,
                createdAt = endedAt,
                updatedAt = endedAt
            )
            data.copy(sexRecords = data.sexRecords + record, activeTimer = null)
        }
    }

    // ---------- Sex records ----------
    fun saveManualRecord(
        editingId: String?,
        protection: Protection,
        startedAt: Long,
        endedAt: Long,
        explicitEnd: Boolean,
        onResult: (String?) -> Unit
    ) {
        val now = System.currentTimeMillis()
        val validation = RecordRules.validateManualTimes(startedAt, endedAt, explicitEnd, now)
        if (validation != null) {
            onResult(validation)
            return
        }
        mutate(onResult) { data ->
            val existing = editingId?.let { id -> data.sexRecords.firstOrNull { it.id == id } }
            if (editingId != null && existing == null) throw IllegalStateException("记录不存在，可能已被删除")
            val record = SexRecord(
                id = existing?.id ?: UUID.randomUUID().toString(),
                startedAt = startedAt,
                endedAt = endedAt,
                durationSeconds = ((endedAt - startedAt) / 1000L).coerceAtLeast(0L),
                protection = protection,
                source = if (explicitEnd) SexSource.MANUAL_END else SexSource.MANUAL_DURATION,
                createdAt = existing?.createdAt ?: now,
                updatedAt = max(now, (existing?.updatedAt ?: Long.MIN_VALUE) + 1)
            )
            val records = if (existing == null) data.sexRecords + record
            else data.sexRecords.map { if (it.id == existing.id) record else it }
            data.copy(sexRecords = records)
        }
    }

    fun deleteSexRecord(id: String, onResult: (String?) -> Unit = {}) {
        mutate(onResult) { data ->
            if (data.sexRecords.none { it.id == id }) throw IllegalStateException("记录不存在，可能已被删除")
            data.copy(sexRecords = data.sexRecords.filterNot { it.id == id })
        }
    }

    // ---------- Period records ----------
    fun savePeriod(
        editingId: String?,
        startDate: LocalDate,
        endDate: LocalDate?,
        onResult: (String?) -> Unit = {}
    ) {
        val today = LocalDate.now()
        mutate(onResult) { data ->
            val existing = editingId?.let { id -> data.periodRecords.firstOrNull { it.id == id } }
            if (editingId != null && existing == null) throw IllegalStateException("经期记录不存在，可能已被删除")
            val validation = RecordRules.validatePeriod(startDate, endDate, today, data.periodRecords, existing?.id)
            if (validation != null) throw IllegalStateException(validation)
            val now = System.currentTimeMillis()
            val record = PeriodRecord(
                id = existing?.id ?: UUID.randomUUID().toString(),
                startDate = startDate,
                endDate = endDate,
                createdAt = existing?.createdAt ?: now,
                updatedAt = max(now, (existing?.updatedAt ?: Long.MIN_VALUE) + 1)
            )
            val records = if (existing == null) data.periodRecords + record
            else data.periodRecords.map { if (it.id == existing.id) record else it }
            data.copy(periodRecords = records)
        }
    }

    fun deletePeriod(id: String, onResult: (String?) -> Unit = {}) {
        mutate(onResult) { data ->
            if (data.periodRecords.none { it.id == id }) throw IllegalStateException("经期记录不存在，可能已被删除")
            data.copy(periodRecords = data.periodRecords.filterNot { it.id == id })
        }
    }

    // ---------- Settings and background ----------
    fun updateSettings(onResult: (String?) -> Unit = {}, transform: (AppSettings) -> AppSettings) {
        mutate(onResult) { data -> data.copy(settings = transform(data.settings)) }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }
    fun setPaletteMode(mode: PaletteMode) = updateSettings { it.copy(paletteMode = mode) }
    fun setCustomAccent(argb: Int) = updateSettings { it.copy(customAccentArgb = argb) }
    fun setReduceTransparency(enabled: Boolean) = updateSettings { it.copy(reduceTransparency = enabled) }
    fun setNickname(raw: String, onResult: (String?) -> Unit = {}) {
        val value = raw.trim()
        if (value.isEmpty()) {
            onResult("昵称不能为空")
            return
        }
        if (value.length > 16) {
            onResult("昵称最多 16 个字符")
            return
        }
        updateSettings(onResult) { it.copy(nickname = value) }
    }

    fun applyAvatar(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            var error: String? = null
            try {
                val base64 = withContext(Dispatchers.IO) { repository.extractAvatarBase64(uri) }
                updateSettings { it.copy(avatarBase64 = base64) }
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "无法读取该图片"
            }
            onResult(error)
        }
    }
    fun setBackgroundOpacity(value: Float) = updateSettings {
        it.copy(backgroundOpacity = value.coerceIn(0f, 1f))
    }

    fun applyBackground(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            var error: String? = null
            mutex.withLock {
                val current = _ui.value
                try {
                    withContext(Dispatchers.IO) { repository.replaceBackground(uri) }
                    val extractedAccent = withContext(Dispatchers.IO) {
                        repository.backgroundFile()?.let { file ->
                            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                            val color = bitmap?.let { extractAccent(it)?.toArgb() }
                            bitmap?.recycle()
                            color
                        }
                    }
                    val next = current.data.copy(
                        settings = current.data.settings.copy(
                            backgroundFile = AppRepository.BACKGROUND_FILE_NAME,
                            monetAccentArgb = extractedAccent ?: current.data.settings.monetAccentArgb
                        )
                    )
                    try {
                        withContext(Dispatchers.IO) { repository.save(next) }
                        _ui.value = current.copy(data = next, backgroundRevision = current.backgroundRevision + 1)
                    } catch (e: Exception) {
                        // File was replaced but settings could not be persisted; keep state consistent.
                        error = "背景已处理，但保存设置失败：${e.message ?: "未知错误"}"
                    }
                } catch (e: Exception) {
                    android.util.Log.w("LoveLogBg", "replaceBackground failed: ${uri}", e)
                    error = e.message?.takeIf { it.isNotBlank() }?.let { "无法使用该图片：$it" } ?: "无法读取该图片"
                }
            }
            onResult(error)
        }
    }

    fun clearBackground(onResult: (String?) -> Unit = {}) {
        viewModelScope.launch {
            var error: String? = null
            mutex.withLock {
                val current = _ui.value
                try {
                    val next = current.data.copy(settings = current.data.settings.copy(backgroundFile = null))
                    withContext(Dispatchers.IO) { repository.save(next) }
                    _ui.value = current.copy(data = next, backgroundRevision = current.backgroundRevision + 1)
                    withContext(Dispatchers.IO) { repository.clearBackground() }
                } catch (e: Exception) {
                    error = e.message ?: "清除背景失败"
                }
            }
            onResult(error)
        }
    }

    fun backgroundFile() = repository.backgroundFile()

    // ---------- JSON backup ----------
    fun buildBackupJson(): String {
        val data = _ui.value.data
        val profile = if (data.settings.nickname != null || data.settings.avatarBase64 != null) {
            ProfileData(data.settings.nickname, data.settings.avatarBase64)
        } else null
        return BackupCodec.export(
            data.sexRecords, data.periodRecords, BuildConfig.VERSION_NAME, Instant.now(), profile
        )
    }

    fun exportBackupTo(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            var error: String? = null
            try {
                val json = buildBackupJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                        (out as? java.io.FileOutputStream)?.fd?.sync()
                    } ?: throw IOException("无法打开导出位置")
                }
            } catch (e: Exception) {
                error = "导出失败：${e.message ?: "无法写入文件"}"
            }
            onResult(error)
        }
    }

    fun previewBackupFromUri(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            var error: String? = null
            try {
                val bytes = withContext(Dispatchers.IO) { readLimited(uri, BackupCodec.MAX_BYTES) }
                val text = bytes.toString(Charsets.UTF_8)
                val current = _ui.value.data
                val result = BackupCodec.parse(
                    text, current.sexRecords, current.periodRecords, LocalDate.now(), System.currentTimeMillis()
                )
                if (result.plan == null) error = result.error ?: "备份文件校验失败"
                else _ui.value = _ui.value.copy(pendingImport = result.plan)
            } catch (e: Exception) {
                error = e.message ?: "读取备份文件失败"
            }
            onResult(error)
        }
    }

    /** Used by the LAN receiver to validate an incoming payload; returns a plan for preview. */
    fun planIncomingJson(json: String): Pair<ImportPlan?, String?> {
        val current = _ui.value.data
        val result = BackupCodec.parse(json, current.sexRecords, current.periodRecords, LocalDate.now(), System.currentTimeMillis())
        return result.plan to result.error
    }

    fun dismissPendingImport() {
        _ui.update { it.copy(pendingImport = null) }
    }

    fun confirmPendingImport(onResult: (MergeOutcome?, String?) -> Unit) {
        val plan = _ui.value.pendingImport
        if (plan == null) {
            onResult(null, "没有待确认的导入")
            return
        }
        applyImportPlan(plan, clearPreview = true, onResult = onResult)
    }

    /**
     * Applies an incremental merge under the same mutex as every other write. Memory is updated
     * only after the merged file has been durably written.
     */
    fun applyImportPlan(
        plan: ImportPlan,
        clearPreview: Boolean = false,
        onResult: (MergeOutcome?, String?) -> Unit
    ) {
        viewModelScope.launch {
            var outcome: MergeOutcome? = null
            var error: String? = null
            mutex.withLock {
                val current = _ui.value
                try {
                    val merged = BackupCodec.planMerge(
                        current.data.sexRecords, current.data.periodRecords,
                        plan.incomingSex, plan.incomingPeriods, LocalDate.now()
                    )
                    val profile = plan.incomingProfile
                    val nextSettings = if (profile != null) {
                        current.data.settings.copy(
                            nickname = profile.nickname ?: current.data.settings.nickname,
                            avatarBase64 = profile.avatarBase64 ?: current.data.settings.avatarBase64
                        )
                    } else current.data.settings
                    val nextData = current.data.copy(
                        sexRecords = merged.sexRecords,
                        periodRecords = merged.periodRecords,
                        settings = nextSettings
                    )
                    if (nextData != current.data) {
                        withContext(Dispatchers.IO) { repository.save(nextData) }
                    }
                    _ui.value = current.copy(
                        data = nextData,
                        pendingImport = if (clearPreview) null else current.pendingImport
                    )
                    outcome = merged
                } catch (e: Exception) {
                    error = "导入失败，数据未修改：${e.message ?: "保存失败"}"
                }
            }
            onResult(outcome, error)
        }
    }

    private fun readLimited(uri: Uri, maxBytes: Int): ByteArray {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("无法打开备份文件")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw IOException("文件超过 10MB 上限")
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
}
