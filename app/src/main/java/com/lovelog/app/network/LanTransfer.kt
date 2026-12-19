package com.lovelog.app.network

import android.os.Build
import com.lovelog.app.data.BackupCodec
import com.lovelog.app.data.MergeOutcome
import com.lovelog.app.model.ImportCounts
import com.lovelog.app.model.ImportPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

const val LAN_PORT = 47821
const val LAN_DISCOVERY_PORT = 47822
private const val DISCOVERY_MAGIC = "LOVELOG_RECEIVER|1|"
private const val MAX_HTTP_BODY = BackupCodec.MAX_BYTES + 15
private const val RECEIVER_CONFIRM_TIMEOUT_SECONDS = 180L

data class LanReceiver(val host: String, val port: Int, val deviceName: String)
data class LanIncomingRequest(val token: String, val plan: ImportPlan, val deviceName: String)

data class LanSendResult(
    val ok: Boolean,
    val status: String,
    val message: String,
    val counts: ImportCounts? = null
)

data class LanDecision(
    val status: String,
    val ok: Boolean,
    val message: String,
    val counts: ImportCounts? = null
) {
    companion object {
        fun applied(outcome: MergeOutcome): LanDecision = LanDecision(
            status = "applied",
            ok = true,
            message = "接收方已确认并完成增量导入",
            counts = outcome.counts
        )
        fun cancelled(): LanDecision = LanDecision(status = "cancelled", ok = true, message = "接收方取消了本次导入，数据没有变化")
        fun failed(message: String): LanDecision = LanDecision(status = "failed", ok = false, message = message)
    }
}

private fun localDeviceName(): String = (Build.MODEL ?: "Android").replace('|', '/').take(40)

fun localIpv4Addresses(): List<String> {
    return try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            .mapNotNull { it.hostAddress }
            .distinct()
    } catch (_: Exception) {
        emptyList()
    }
}

/** Parses "192.168.1.5", "192.168.1.5:47821" or "http://192.168.1.5:47821". */
fun parseLanHostPort(input: String): Pair<String, Int>? {
    var text = input.trim()
    if (text.isEmpty()) return null
    text = text.removePrefix("http://").removePrefix("https://").trimEnd('/')
    if (text.isEmpty() || text.any { it.isWhitespace() }) return null
    val host: String
    val port: Int
    if (text.count { it == ':' } == 1) {
        val parts = text.split(':')
        host = parts[0]
        port = parts[1].toIntOrNull() ?: return null
    } else {
        host = text
        port = LAN_PORT
    }
    if (host.isEmpty() || host.length > 253) return null
    if (!host.all { it.isLetterOrDigit() || it == '.' || it == '-' }) return null
    if (port !in 1..65535) return null
    return host to port
}

/**
 * Loopback/LAN-only backup receiver. It never talks to the internet: it binds the fixed LAN port,
 * requires the 6-digit pairing code shown on screen for POST /api/backup, and holds the HTTP
 * response open until the user explicitly confirms or cancels the merge.
 */
class LoveLogLanServer(
    private val planProvider: (String) -> Pair<ImportPlan?, String?>,
    private val onIncoming: (LanIncomingRequest) -> Unit
) {
    val port: Int = LAN_PORT
    val pairingCode: String = String.format(Locale.US, "%06d", SecureRandom().nextInt(1_000_000))
    val deviceName: String = localDeviceName()

    @Volatile private var running = false
    private var serverSocket: ServerSocket? = null
    private var advertiseSocket: DatagramSocket? = null
    @Volatile private var executor: ExecutorService? = null
    private val waiting = ConcurrentHashMap<String, CompletableFuture<LanDecision>>()

    fun start(): Result<Unit> {
        if (running) return Result.success(Unit)
        return try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port))
            serverSocket = socket
            running = true
            val exec = Executors.newCachedThreadPool()
            executor = exec
            exec.execute { acceptLoop(socket) }
            thread(name = "lovelog-lan-advertise", isDaemon = true) { advertiseLoop() }
            Result.success(Unit)
        } catch (e: Exception) {
            running = false
            runCatching { serverSocket?.close() }
            serverSocket = null
            Result.failure(IOException("无法启动局域网接收（端口 $port 可能被占用，或网络不可用）", e))
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        runCatching { advertiseSocket?.close() }
        serverSocket = null
        advertiseSocket = null
        waiting.values.forEach { runCatching { it.cancel(true) } }
        waiting.clear()
        executor?.shutdownNow()
        executor = null
    }

    /** Completes a pending incoming request. A null decision means the receiver cancelled. */
    fun resolve(token: String, decision: LanDecision?) {
        waiting.remove(token)?.complete(decision ?: LanDecision.cancelled())
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running) {
            try {
                val client = socket.accept()
                executor?.execute { handleClient(client) } ?: runCatching { client.close() }
            } catch (_: SocketException) {
                break
            } catch (_: Exception) {
                if (!running) break
            }
        }
    }

    private fun advertiseLoop() {
        val device = localDeviceName()
        val payload = "$DISCOVERY_MAGIC$device|$port".toByteArray(Charsets.UTF_8)
        try {
            val socket = DatagramSocket().apply { broadcast = true }
            advertiseSocket = socket
            while (running) {
                val targets = mutableSetOf("255.255.255.255")
                runCatching {
                    NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.forEach { nif ->
                        nif.interfaceAddresses.forEach { addr ->
                            addr.broadcast?.hostAddress?.let { targets += it }
                        }
                    }
                }
                targets.forEach { host ->
                    runCatching {
                        val address = java.net.InetAddress.getByName(host)
                        socket.send(DatagramPacket(payload, payload.size, address, LAN_DISCOVERY_PORT))
                    }
                }
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    break
                }
            }
        } catch (_: Exception) {
            // Advertisement is best-effort; manual IP entry still works.
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 15000
                val input = BufferedInputStream(client.getInputStream())
                val output = BufferedOutputStream(client.getOutputStream())
                val requestLine = readAsciiLine(input) ?: return@runCatching
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) headers[line.substring(0, colon).trim().lowercase(Locale.US)] = line.substring(colon + 1).trim()
                    if (headers.size > 64) break
                }
                val parts = requestLine.split(' ')
                val method = parts.getOrNull(0) ?: ""
                val path = parts.getOrNull(1)?.substringBefore('?') ?: ""
                when {
                    method == "GET" && path == "/api/info" -> {
                        val info = JSONObject()
                            .put("app", "LoveLog")
                            .put("protocol", 1)
                            .put("device", deviceName)
                            .put("requiresCode", true)
                        respondJson(output, 200, info)
                    }
                    method == "OPTIONS" -> respondJson(output, 204, JSONObject())
                    method == "POST" && path == "/api/backup" -> handleBackup(input, output, headers)
                    else -> respondJson(output, 404, JSONObject().put("ok", false).put("message", "未知接口"))
                }
                output.flush()
            }
        }
    }

    private fun handleBackup(input: InputStream, output: BufferedOutputStream, headers: Map<String, String>) {
        val suppliedCode = headers["x-lovelog-code"] ?: ""
        val codeOk = MessageDigest.isEqual(suppliedCode.toByteArray(Charsets.UTF_8), pairingCode.toByteArray(Charsets.UTF_8))
        if (!codeOk) {
            respondJson(output, 403, JSONObject().put("ok", false).put("status", "rejected").put("message", "配对码不正确，请在接收方屏幕上查看 6 位配对码"))
            return
        }
        val length = headers["content-length"]?.toIntOrNull() ?: -1
        if (length <= 0 || length > MAX_HTTP_BODY) {
            respondJson(output, 413, JSONObject().put("ok", false).put("status", "failed").put("message", "备份内容为空或超过 10MB 上限"))
            return
        }
        val bytes = readExactly(input, length)
        if (bytes.size != length) {
            respondJson(output, 400, JSONObject().put("ok", false).put("status", "failed").put("message", "备份内容传输不完整"))
            return
        }
        val json = bytes.toString(Charsets.UTF_8)
        val (plan, error) = planProvider(json)
        if (plan == null) {
            respondJson(output, 400, JSONObject().put("ok", false).put("status", "failed").put("message", error ?: "备份 JSON 未通过校验"))
            return
        }
        val token = UUID.randomUUID().toString()
        val future = CompletableFuture<LanDecision>()
        waiting[token] = future
        val senderDevice = headers["x-lovelog-device"]?.take(40) ?: "其他设备"
        onIncoming(LanIncomingRequest(token, plan, senderDevice))
        val decision = try {
            future.get(RECEIVER_CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            waiting.remove(token)
            LanDecision.failed("接收方未在 3 分钟内确认，本次传输已取消")
        } catch (_: Exception) {
            waiting.remove(token)
            LanDecision.failed("传输已中断")
        }
        val response = JSONObject()
            .put("ok", decision.ok)
            .put("status", decision.status)
            .put("message", decision.message)
        decision.counts?.let { counts ->
            response.put("counts", JSONObject()
                .put("newCount", counts.newCount)
                .put("updatedCount", counts.updatedCount)
                .put("keptCount", counts.keptCount)
                .put("conflictCount", counts.conflictCount))
        }
        respondJson(output, if (decision.ok) 200 else 500, response)
    }

    private fun respondJson(output: BufferedOutputStream, status: Int, body: JSONObject) {
        val statusText = when (status) {
            200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Payload Too Large"; 408 -> "Request Timeout"; else -> "Error"
        }
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Headers: Content-Type, X-LoveLog-Code, X-LoveLog-Device\r\n" +
            "Connection: close\r\n\r\n"
        output.write(head.toByteArray(Charsets.US_ASCII))
        if (status != 204) output.write(bytes)
        output.flush()
    }

    private fun readAsciiLine(input: InputStream, limit: Int = 8192): String? {
        val out = ByteArrayOutputStream()
        var readAny = false
        while (true) {
            val b = input.read()
            if (b < 0) return if (readAny) out.toString("UTF-8") else null
            readAny = true
            if (b == '\n'.code) break
            if (out.size() >= limit) throw IOException("请求头过长")
            if (b != '\r'.code) out.write(b)
        }
        return out.toString("UTF-8")
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray {
        val out = ByteArrayOutputStream(length)
        val buffer = ByteArray(8192)
        var remaining = length
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read < 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }
}

/**
 * Listens for LoveLog receiver broadcasts for [durationMs] and returns the receivers found.
 * Falls back gracefully with an empty list when the network blocks broadcast.
 */
suspend fun discoverLanReceivers(durationMs: Long = 3500L, onFound: (LanReceiver) -> Unit = {}): List<LanReceiver> =
    withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, LanReceiver>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(LAN_DISCOVERY_PORT))
            }
            val deadline = System.currentTimeMillis() + durationMs
            val buffer = ByteArray(1024)
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                socket.soTimeout = minOf(remaining, 400L).toInt().coerceAtLeast(1)
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Exception) {
                    break
                }
                val address = packet.address
                if (address !is Inet4Address) continue
                val message = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                if (!message.startsWith(DISCOVERY_MAGIC)) continue
                val rest = message.removePrefix(DISCOVERY_MAGIC)
                val separator = rest.lastIndexOf('|')
                if (separator <= 0) continue
                val name = rest.substring(0, separator).trim().ifEmpty { "LoveLog 设备" }
                val port = rest.substring(separator + 1).toIntOrNull() ?: continue
                if (port !in 1..65535) continue
                val host = address.hostAddress ?: continue
                val key = "$host:$port"
                if (key !in found) {
                    val receiver = LanReceiver(host, port, name)
                    found[key] = receiver
                    withContext(Dispatchers.Main) { onFound(receiver) }
                }
            }
        } catch (_: Exception) {
            // Discovery is best-effort; the UI offers manual IP entry.
        } finally {
            runCatching { socket?.close() }
        }
        found.values.toList()
    }

/**
 * Sends the backup JSON to a receiver and blocks (on IO) until the receiver confirms or cancels.
 * The pairing code is sent only in this unicast request; it is never broadcast.
 */
suspend fun sendLanBackup(
    host: String,
    port: Int,
    pairingCode: String,
    json: String,
    senderDevice: String = localDeviceName()
): LanSendResult = withContext(Dispatchers.IO) {
    var connection: HttpURLConnection? = null
    try {
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_HTTP_BODY) return@withContext LanSendResult(false, "failed", "备份内容超过 10MB 上限")
        connection = (URL("http://$host:$port/api/backup").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 6000
            readTimeout = (RECEIVER_CONFIRM_TIMEOUT_SECONDS + 20).toInt() * 1000
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-LoveLog-Code", pairingCode)
            setRequestProperty("X-LoveLog-Device", senderDevice)
        }
        connection.outputStream.use { out ->
            out.write(bytes)
            out.flush()
        }
        val statusCode = connection.responseCode
        val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val body = runCatching { JSONObject(text) }.getOrNull()
            ?: return@withContext LanSendResult(false, "failed", "对方返回了无法识别的内容（HTTP $statusCode）")
        val ok = body.optBoolean("ok", false)
        val status = body.optString("status", if (statusCode in 200..299) "applied" else "failed")
        val message = body.optString("message", if (ok) "完成" else "传输失败（HTTP $statusCode）")
        val countsJson = body.optJSONObject("counts")
        val counts = countsJson?.let {
            ImportCounts(
                newCount = it.optInt("newCount"),
                updatedCount = it.optInt("updatedCount"),
                keptCount = it.optInt("keptCount"),
                conflictCount = it.optInt("conflictCount")
            )
        }
        LanSendResult(ok, status, message, counts)
    } catch (_: SocketTimeoutException) {
        LanSendResult(false, "timeout", "等待接收方确认超时，或对方设备未响应")
    } catch (_: IOException) {
        LanSendResult(false, "failed", "无法连接到 $host:$port，请确认两台设备在同一 Wi-Fi、接收方已开启接收，并检查 IP 地址")
    } catch (_: Exception) {
        LanSendResult(false, "failed", "局域网传输失败，请重试或改用 JSON 导出/导入")
    } finally {
        connection?.disconnect()
    }
}
