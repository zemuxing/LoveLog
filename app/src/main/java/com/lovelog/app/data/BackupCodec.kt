package com.lovelog.app.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter
import com.lovelog.app.model.BackupParseResult
import com.lovelog.app.model.ImportCounts
import com.lovelog.app.model.ImportPlan
import com.lovelog.app.model.PeriodRecord
import com.lovelog.app.model.ProfileData
import com.lovelog.app.model.Protection
import com.lovelog.app.model.SexRecord
import com.lovelog.app.model.SexSource
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

class LocalDateAdapter : TypeAdapter<LocalDate>() {
    override fun write(out: JsonWriter, value: LocalDate?) {
        if (value == null) out.nullValue() else out.value(value.toString())
    }

    override fun read(reader: JsonReader): LocalDate? {
        return when (reader.peek()) {
            com.google.gson.stream.JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            else -> LocalDate.parse(reader.nextString())
        }
    }
}

val GsonHolder: Gson = GsonBuilder()
    .registerTypeAdapter(LocalDate::class.java, LocalDateAdapter())
    .serializeNulls()
    .create()

val PrettyGson: Gson = GsonBuilder()
    .registerTypeAdapter(LocalDate::class.java, LocalDateAdapter())
    .serializeNulls()
    .setPrettyPrinting()
    .disableHtmlEscaping()
    .create()

data class BackupEnvelope(
    val schema: String,
    val version: Int,
    val exportedAt: String,
    val appVersion: String,
    val sexRecords: List<SexRecord>,
    val periodRecords: List<PeriodRecord>,
    val nickname: String? = null,
    val avatarBase64: String? = null
)

data class MergeOutcome(
    val sexRecords: List<SexRecord>,
    val periodRecords: List<PeriodRecord>,
    val counts: ImportCounts
)

class BackupFormatException(message: String) : Exception(message)

object BackupCodec {
    const val SCHEMA = "lovelog.backup"
    const val VERSION = 1
    const val MAX_BYTES = 10 * 1024 * 1024
    const val MAX_RECORDS_PER_TYPE = 100_000
    private const val LEGACY_APP = "LoveLog"
    private const val LEGACY_MAX_VERSION = 2
    private const val FUTURE_TOLERANCE_MS = 24L * 60 * 60 * 1000

    fun export(
        sexRecords: List<SexRecord>,
        periodRecords: List<PeriodRecord>,
        appVersion: String,
        exportedAt: Instant = Instant.now(),
        profile: ProfileData? = null
    ): String {
        val envelope = BackupEnvelope(
            schema = SCHEMA,
            version = VERSION,
            exportedAt = exportedAt.toString(),
            appVersion = appVersion,
            sexRecords = sexRecords,
            periodRecords = periodRecords,
            nickname = profile?.nickname,
            avatarBase64 = profile?.avatarBase64
        )
        return PrettyGson.toJson(envelope)
    }

    fun parse(
        json: String,
        localSex: List<SexRecord>,
        localPeriods: List<PeriodRecord>,
        today: LocalDate,
        now: Long = System.currentTimeMillis()
    ): BackupParseResult {
        if (json.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return BackupParseResult(error = "文件超过 10MB 上限")
        }
        return try {
            val root = JsonParser.parseString(json)
            if (!root.isJsonObject) throw BackupFormatException("备份内容不是 JSON 对象")
            val obj = root.asJsonObject
            val legacyVersion = legacyBackupVersion(obj)
            val (incomingSex, incomingPeriods) = if (legacyVersion != null) {
                if (legacyVersion !in 1..LEGACY_MAX_VERSION) {
                    throw BackupFormatException("不支持的旧版备份版本：$legacyVersion（当前支持 1～$LEGACY_MAX_VERSION）")
                }
                parseLegacyBody(obj, today, now)
            } else {
                val schema = obj.string("schema")
                if (schema != SCHEMA) throw BackupFormatException("不是 LoveLog 备份文件")
                val version = obj.long("version").toInt()
                if (version != VERSION) throw BackupFormatException("不支持的备份版本：$version（当前仅支持版本 $VERSION）")
                obj.string("exportedAt")
                obj.string("appVersion")
                val sexArray = obj.array("sexRecords")
                val periodArray = obj.array("periodRecords")
                if (sexArray.size() > MAX_RECORDS_PER_TYPE || periodArray.size() > MAX_RECORDS_PER_TYPE) {
                    throw BackupFormatException("记录数量超过上限")
                }
                val sexIds = HashSet<String>()
                val sex = sexArray.mapIndexed { index, element ->
                    val record = parseSex(element, now) ?: throw BackupFormatException("第 ${index + 1} 条亲密记录格式不正确")
                    if (!sexIds.add(record.id)) throw BackupFormatException("亲密记录 ID 重复：${record.id}")
                    record
                }
                val periodIds = HashSet<String>()
                val periods = periodArray.mapIndexed { index, element ->
                    val record = parsePeriod(element, today) ?: throw BackupFormatException("第 ${index + 1} 条经期记录格式不正确")
                    if (!periodIds.add(record.id)) throw BackupFormatException("经期记录 ID 重复：${record.id}")
                    record
                }
                sex to periods
            }
            val nickname = obj.nullableString("nickname")?.trim()?.takeIf { it.isNotEmpty() }
            if (nickname != null && nickname.length > 16) throw BackupFormatException("昵称长度超过 16 个字符")
            val avatarBase64 = obj.nullableString("avatarBase64")?.takeIf { it.isNotBlank() }
            if (avatarBase64 != null) {
                if (avatarBase64.length > 1_500_000) throw BackupFormatException("头像数据过大")
                try {
                    android.util.Base64.decode(avatarBase64, android.util.Base64.DEFAULT)
                } catch (_: Exception) {
                    throw BackupFormatException("头像数据格式不正确")
                }
            }
            val incomingProfile = if (nickname != null || avatarBase64 != null) {
                ProfileData(nickname = nickname, avatarBase64 = avatarBase64)
            } else null
            val preview = planMerge(localSex, localPeriods, incomingSex, incomingPeriods, today).counts
            BackupParseResult(plan = ImportPlan(incomingSex, incomingPeriods, preview, incomingProfile))
        } catch (e: BackupFormatException) {
            BackupParseResult(error = e.message ?: "备份格式错误")
        } catch (e: Exception) {
            BackupParseResult(error = "备份文件解析失败：${e.message ?: "格式错误"}")
        }
    }

    /**
     * 旧版导出没有 schema，顶层为 app/version/exportedAt/records/periods。
     * 只识别明确标记为 LoveLog 的旧备份，其他缺少 schema 的 JSON 仍按原错误处理。
     */
    private fun legacyBackupVersion(obj: JsonObject): Int? {
        if (obj.has("schema")) return null
        val app = obj.get("app") ?: return null
        if (!app.isJsonPrimitive || !app.asJsonPrimitive.isString || app.asString != LEGACY_APP) return null
        val version = obj.get("version") ?: return null
        if (!version.isJsonPrimitive || !version.asJsonPrimitive.isNumber) return null
        return version.asString.toIntOrNull()
    }

    private fun parseLegacyBody(
        obj: JsonObject,
        today: LocalDate,
        now: Long
    ): Pair<List<SexRecord>, List<PeriodRecord>> {
        val exportedAt = obj.long("exportedAt")
        if (exportedAt < 0) throw BackupFormatException("旧版备份导出时间无效")
        val sexArray = obj.array("records")
        val periodArray = obj.array("periods")
        if (sexArray.size() > MAX_RECORDS_PER_TYPE || periodArray.size() > MAX_RECORDS_PER_TYPE) {
            throw BackupFormatException("记录数量超过上限")
        }
        val sexIds = HashSet<String>()
        val incomingSex = sexArray.mapIndexed { index, element ->
            val record = parseLegacySex(element, exportedAt, now)
                ?: throw BackupFormatException("第 ${index + 1} 条亲密记录格式不正确")
            if (!sexIds.add(record.id)) throw BackupFormatException("亲密记录 ID 重复：${record.id}")
            record
        }
        val periodIds = HashSet<String>()
        val incomingPeriods = periodArray.mapIndexed { index, element ->
            val record = parseLegacyPeriod(element, exportedAt, today)
                ?: throw BackupFormatException("第 ${index + 1} 条经期记录格式不正确")
            if (!periodIds.add(record.id)) throw BackupFormatException("经期记录 ID 重复：${record.id}")
            record
        }
        return incomingSex to incomingPeriods
    }

    private fun parseLegacySex(element: JsonElement, exportedAt: Long, now: Long): SexRecord? {
        if (!element.isJsonObject) return null
        val o = element.asJsonObject
        return try {
            val id = canonicalUuid(o.string("id"))
            val protection = legacyProtection(o) ?: return null
            val startedAt = o.long("startTime")
            val recordedEnd = o.long("endTime")
            val durationMillis = o.long("durationMillis")
            val hasTime = o.get("hasTime")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }
                ?.asBoolean ?: true
            if (startedAt < 0 || recordedEnd < 0 || durationMillis < 0) return null
            val endedAt = when {
                hasTime && recordedEnd >= startedAt -> recordedEnd
                durationMillis > 0 -> startedAt + durationMillis
                recordedEnd >= startedAt -> recordedEnd
                else -> return null
            }
            if (endedAt < startedAt || endedAt > now + FUTURE_TOLERANCE_MS ||
                startedAt > now + FUTURE_TOLERANCE_MS
            ) return null
            val durationSeconds = (endedAt - startedAt) / 1000L
            val createdAt = startedAt
            val updatedAt = maxOf(createdAt, exportedAt)
            SexRecord(
                id = id,
                startedAt = startedAt,
                endedAt = endedAt,
                durationSeconds = durationSeconds,
                protection = protection,
                source = SexSource.MANUAL_END,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun legacyProtection(o: JsonObject): Protection? {
        val tokens = ArrayList<String>()
        val methods = o.get("methods")
        if (methods != null && methods.isJsonArray) {
            methods.asJsonArray.forEach { element ->
                if (element.isJsonPrimitive && element.asJsonPrimitive.isString) tokens.add(element.asString)
            }
        }
        val method = o.get("method")
        if (method != null && method.isJsonPrimitive && method.asJsonPrimitive.isString) {
            tokens.add(method.asString)
        }
        var unprotected = false
        var condom = false
        var mixed = false
        tokens.forEach { raw ->
            when (raw.trim().lowercase(Locale.ROOT)) {
                "mixed", "both", "mix", "混合" -> mixed = true
                "condom", "protected", "safe", "有套", "戴套" -> condom = true
                "unprotected", "none", "raw", "bare", "无套", "不带套" -> unprotected = true
            }
        }
        return when {
            mixed || (unprotected && condom) -> Protection.MIXED
            unprotected -> Protection.UNPROTECTED
            condom -> Protection.CONDOM
            else -> null
        }
    }

    private fun parseLegacyPeriod(element: JsonElement, exportedAt: Long, today: LocalDate): PeriodRecord? {
        if (!element.isJsonObject) return null
        val o = element.asJsonObject
        return try {
            val id = canonicalUuid(o.string("id"))
            val start = LocalDate.parse(o.string("startDate"))
            val endRaw = o.nullableString("endDate")?.trim()?.takeIf { it.isNotEmpty() }
            val end = endRaw?.let { LocalDate.parse(it) }
            if (start.isAfter(today)) return null
            if (end != null && (end.isBefore(start) || end.isAfter(today))) return null
            PeriodRecord(id, start, end, exportedAt, exportedAt)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseSex(element: JsonElement, now: Long): SexRecord? {
        if (!element.isJsonObject) return null
        val o = element.asJsonObject
        return try {
            val id = canonicalUuid(o.string("id"))
            val startedAt = o.long("startedAt")
            val endedAt = o.long("endedAt")
            val durationSeconds = o.long("durationSeconds")
            val protection = Protection.entries.firstOrNull { it.name == o.string("protection") } ?: return null
            val source = SexSource.entries.firstOrNull { it.name == o.string("source") } ?: return null
            val createdAt = o.long("createdAt")
            val updatedAt = o.long("updatedAt")
            if (startedAt < 0 || endedAt < startedAt || durationSeconds < 0) return null
            if (createdAt < 0 || updatedAt < createdAt) return null
            if (abs((endedAt - startedAt) / 1000L - durationSeconds) > 1L) return null
            if (startedAt > now + FUTURE_TOLERANCE_MS || endedAt > now + FUTURE_TOLERANCE_MS) return null
            SexRecord(id, startedAt, endedAt, durationSeconds, protection, source, createdAt, updatedAt)
        } catch (_: Exception) {
            null
        }
    }

    private fun parsePeriod(element: JsonElement, today: LocalDate): PeriodRecord? {
        if (!element.isJsonObject) return null
        val o = element.asJsonObject
        return try {
            val id = canonicalUuid(o.string("id"))
            val start = LocalDate.parse(o.string("startDate"))
            val endRaw = o.nullableString("endDate")
            val end = endRaw?.let { LocalDate.parse(it) }
            val createdAt = o.long("createdAt")
            val updatedAt = o.long("updatedAt")
            if (start.isAfter(today)) return null
            if (end != null && (end.isBefore(start) || end.isAfter(today))) return null
            if (createdAt < 0 || updatedAt < createdAt) return null
            PeriodRecord(id, start, end, createdAt, updatedAt)
        } catch (_: Exception) {
            null
        }
    }

    private fun canonicalUuid(raw: String): String = UUID.fromString(raw).toString()

    private fun JsonObject.string(name: String): String {
        val element = get(name) ?: throw BackupFormatException("缺少字段 $name")
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) {
            throw BackupFormatException("字段 $name 必须是字符串")
        }
        return element.asString
    }

    private fun JsonObject.nullableString(name: String): String? {
        val element = get(name) ?: return null
        if (element.isJsonNull) return null
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) {
            throw BackupFormatException("字段 $name 必须是字符串或 null")
        }
        return element.asString
    }

    private fun JsonObject.long(name: String): Long {
        val element = get(name) ?: throw BackupFormatException("缺少字段 $name")
        if (!element.isJsonPrimitive) throw BackupFormatException("字段 $name 必须是整数")
        val primitive: JsonPrimitive = element.asJsonPrimitive
        if (!primitive.isNumber) throw BackupFormatException("字段 $name 必须是整数")
        return primitive.asString.toLongOrNull() ?: throw BackupFormatException("字段 $name 必须是整数")
    }

    private fun JsonObject.array(name: String): JsonArray {
        val element = get(name) ?: throw BackupFormatException("缺少字段 $name")
        if (!element.isJsonArray) throw BackupFormatException("字段 $name 必须是数组")
        return element.asJsonArray
    }

    /**
     * Pure incremental merge. Never deletes local records. Returns the full merged collection and
     * a four-way count of incoming records: new, updated, kept local, conflict.
     */
    fun planMerge(
        localSex: List<SexRecord>,
        localPeriods: List<PeriodRecord>,
        incomingSex: List<SexRecord>,
        incomingPeriods: List<PeriodRecord>,
        today: LocalDate
    ): MergeOutcome {
        var newCount = 0
        var updatedCount = 0
        var keptCount = 0
        var conflictCount = 0

        val sexById = localSex.associateBy { it.id }.toMutableMap()
        incomingSex.sortedWith(compareBy<SexRecord> { it.updatedAt }.thenBy { it.id }).forEach { incoming ->
            val current = sexById[incoming.id]
            when {
                current == null -> {
                    sexById[incoming.id] = incoming
                    newCount++
                }
                current == incoming -> keptCount++
                incoming.updatedAt > current.updatedAt -> {
                    sexById[incoming.id] = incoming
                    updatedCount++
                }
                incoming.updatedAt == current.updatedAt -> {
                    // Same revision timestamp but different data: never overwrite blindly.
                    conflictCount++
                }
                else -> keptCount++
            }
        }

        val periodById = localPeriods.associateBy { it.id }.toMutableMap()
        incomingPeriods.sortedWith(compareBy<PeriodRecord> { it.updatedAt }.thenBy { it.id }).forEach { incoming ->
            val current = periodById[incoming.id]
            when {
                current == incoming -> keptCount++
                current != null && incoming.updatedAt < current.updatedAt -> keptCount++
                current != null && incoming.updatedAt == current.updatedAt -> conflictCount++
                else -> {
                    val overlaps = periodById.values.any { other ->
                        other.id != incoming.id && CyclePredictor.rangesOverlap(
                            incoming.startDate, incoming.endDate, other.startDate, other.endDate
                        )
                    }
                    if (overlaps) {
                        conflictCount++
                    } else {
                        periodById[incoming.id] = incoming
                        if (current == null) newCount++ else updatedCount++
                    }
                }
            }
        }

        val mergedSex = sexById.values.sortedWith(
            compareByDescending<SexRecord> { it.startedAt }.thenByDescending { it.createdAt }.thenBy { it.id }
        )
        val mergedPeriods = periodById.values.sortedWith(
            compareByDescending<PeriodRecord> { it.startDate }.thenByDescending { it.createdAt }.thenBy { it.id }
        )
        return MergeOutcome(
            sexRecords = mergedSex,
            periodRecords = mergedPeriods,
            counts = ImportCounts(newCount, updatedCount, keptCount, conflictCount)
        )
    }
}
