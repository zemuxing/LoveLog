package com.lovelog.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lovelog.app.AppViewModel
import com.lovelog.app.model.ImportCounts
import com.lovelog.app.network.LanDecision
import com.lovelog.app.network.LanIncomingRequest
import com.lovelog.app.network.LanReceiver
import com.lovelog.app.network.LanSendResult
import com.lovelog.app.network.LoveLogLanServer
import com.lovelog.app.network.discoverLanReceivers
import com.lovelog.app.network.localIpv4Addresses
import com.lovelog.app.network.parseLanHostPort
import com.lovelog.app.network.sendLanBackup
import kotlinx.coroutines.launch

private data class LanSendTarget(
    val host: String,
    val port: Int,
    val deviceName: String,
    val manual: Boolean
)

private fun ImportCounts.summaryLine(): String =
    "新增 $newCount 条 · 更新 $updatedCount 条 · 保留较新版本 $keptCount 条 · 冲突保留本机 $conflictCount 条"

/**
 * LAN backup transfer. Both sending and receiving require the other side's in-app confirmation;
 * the receiver never writes anything until the user taps "确认导入" on the preview dialog.
 */
@Composable
fun LanTransferDialog(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) }
    var receivers by remember { mutableStateOf<List<LanReceiver>>(emptyList()) }
    var selectedReceiver by remember { mutableStateOf<LanReceiver?>(null) }
    var discovering by remember { mutableStateOf(false) }
    var discoverAttempted by remember { mutableStateOf(false) }
    var discoverError by remember { mutableStateOf<String?>(null) }
    var manualHost by remember { mutableStateOf("") }
    var pairingCodeInput by remember { mutableStateOf("") }
    var sendError by remember { mutableStateOf<String?>(null) }
    var confirmTarget by remember { mutableStateOf<LanSendTarget?>(null) }
    var sending by remember { mutableStateOf(false) }
    var sendResult by remember { mutableStateOf<LanSendResult?>(null) }

    var serverRunning by remember { mutableStateOf(false) }
    var receiveError by remember { mutableStateOf<String?>(null) }
    var ips by remember { mutableStateOf(localIpv4Addresses()) }
    var incoming by remember { mutableStateOf<LanIncomingRequest?>(null) }
    var applyingIncoming by remember { mutableStateOf(false) }

    val server = remember {
        LoveLogLanServer(
            planProvider = { json -> vm.planIncomingJson(json) },
            onIncoming = { request ->
                scope.launch { incoming = request }
            }
        )
    }
    DisposableEffect(Unit) {
        onDispose { server.stop() }
    }

    val manualParsed = if (manualHost.isNotBlank()) parseLanHostPort(manualHost) else null
    val effectiveTarget: LanSendTarget? = if (manualHost.isNotBlank()) {
        manualParsed?.let { (host, port) ->
            LanSendTarget(host, port, "手动地址", manual = true)
        }
    } else {
        selectedReceiver?.let { LanSendTarget(it.host, it.port, it.deviceName, manual = false) }
    }

    val stopServer: () -> Unit = {
        incoming?.let { server.resolve(it.token, null) }
        incoming = null
        applyingIncoming = false
        server.stop()
        serverRunning = false
    }

    val startSend: (LanSendTarget) -> Unit = { target ->
        sending = true
        sendResult = null
        sendError = null
        scope.launch {
            val json = vm.buildBackupJson()
            val result = runCatching {
                sendLanBackup(target.host, target.port, pairingCodeInput, json)
            }.getOrElse { error ->
                LanSendResult(false, "failed", error.message ?: "局域网传输失败")
            }
            sending = false
            sendResult = result
            when (result.status) {
                "applied" -> onMessage("接收方已确认并完成增量导入")
                "cancelled" -> onMessage("接收方取消了导入，数据没有变化")
                else -> onMessage("发送未完成：${result.message}")
            }
        }
    }

    LoveSheet(onDismiss = { if (!sending) onDismiss() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(46.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Lan,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "局域网传输",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "在同一 Wi-Fi 下把亲密与经期记录迁移到另一台设备",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        SegmentedControl(
            options = listOf("发送备份", "接收备份"),
            selectedIndex = mode,
            onSelect = { mode = it }
        )
        Spacer(Modifier.height(16.dp))

        if (mode == 0) {
            // ---------------- Send ----------------
            if (serverRunning) {
                InfoBanner(
                    text = "本机的接收服务仍在运行，你可以继续让对方发送；如需关闭请切到“接收备份”并点“停止接收”。",
                    icon = Icons.Rounded.Info,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(12.dp))
            }
            InfoBanner(
                text = "发送流程：接收方打开“接收备份” → 输入接收方屏幕上的配对码 → 发送后在对方设备上确认导入。接收方取消则不会修改任何数据。",
                icon = Icons.Rounded.Info,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(16.dp))

            Text("1. 选择接收设备", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            SoftButton(
                text = if (discovering) "正在查找附近设备…" else "查找附近设备",
                onClick = {
                    if (sending || discovering) return@SoftButton
                    discovering = true
                    discoverAttempted = false
                    discoverError = null
                    scope.launch {
                        val error = runCatching {
                            val found = discoverLanReceivers(3500)
                            receivers = found
                            if (selectedReceiver == null || found.none { it.host == selectedReceiver?.host && it.port == selectedReceiver?.port }) {
                                selectedReceiver = found.firstOrNull()
                            }
                        }.exceptionOrNull()
                        discovering = false
                        discoverAttempted = true
                        if (error != null) discoverError = error.message ?: "搜索附近设备失败"
                    }
                },
                enabled = !sending && !discovering,
                icon = if (discovering) Icons.Rounded.Refresh else Icons.Rounded.Search
            )
            if (receivers.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    receivers.forEach { receiver ->
                        val selected = selectedReceiver?.host == receiver.host && selectedReceiver?.port == receiver.port &&
                            (manualHost.isBlank() || manualParsed != null && manualParsed.first == receiver.host && manualParsed.second == receiver.port)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(enabled = !sending) {
                                    selectedReceiver = receiver
                                    manualHost = ""
                                    sendError = null
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    if (!sending) {
                                        selectedReceiver = receiver
                                        manualHost = ""
                                        sendError = null
                                    }
                                },
                                enabled = !sending
                            )
                            Column(Modifier.weight(1f)) {
                                Text(receiver.deviceName, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    text = "${receiver.host}:${receiver.port}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (discoverAttempted && !discovering) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "没有搜索到接收设备。请确认对方已开启“接收备份”，或请对方把“接收备份”页面显示的 IP 地址告诉你，然后在下方手动输入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (discoverError != null) {
                Spacer(Modifier.height(8.dp))
                InfoBanner(text = discoverError ?: "", icon = Icons.Rounded.ErrorOutline, tint = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = manualHost,
                onValueChange = {
                    manualHost = it.take(80)
                    sendError = null
                    sendResult = null
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !sending,
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                label = { Text("或手动输入接收方地址（优先使用）") },
                placeholder = { Text("例如 192.168.1.5 或 192.168.1.5:47821") },
                isError = manualHost.isNotBlank() && manualParsed == null
            )
            if (manualHost.isNotBlank() && manualParsed == null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "地址格式不正确，请输入 IPv4 地址或“IPv4:端口”；默认端口 47821。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(14.dp))

            Text("2. 输入配对码", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = pairingCodeInput,
                onValueChange = { value ->
                    pairingCodeInput = value.filter { it.isDigit() }.take(6)
                    sendError = null
                    sendResult = null
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !sending,
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                label = { Text("接收方屏幕上显示的 6 位配对码") },
                placeholder = { Text("6 位数字") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 20.sp,
                    letterSpacing = 5.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "配对码只用于本次局域网接收，不会出现在广播中，也不会被保存。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (sendError != null) {
                Spacer(Modifier.height(10.dp))
                InfoBanner(text = sendError ?: "", icon = Icons.Rounded.ErrorOutline, tint = MaterialTheme.colorScheme.error)
            }
            sendResult?.let { result ->
                Spacer(Modifier.height(10.dp))
                val error = result.status != "applied" && result.status != "cancelled"
                val text = when (result.status) {
                    "applied" -> "对方已确认并完成合并：${result.counts?.summaryLine() ?: result.message}"
                    "cancelled" -> "对方取消了本次导入，两端数据都没有变化。"
                    else -> result.message.ifBlank { "局域网传输失败，请重试或改用 JSON 导出/导入" }
                }
                InfoBanner(
                    text = text,
                    icon = when {
                        result.status == "applied" -> Icons.Rounded.CheckCircle
                        result.status == "cancelled" -> Icons.Rounded.Info
                        else -> Icons.Rounded.ErrorOutline
                    },
                    tint = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
            if (sending) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = "备份已发出，正在等待对方在屏幕上确认（最长约 3 分钟）…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = if (sending) "等待对方确认…" else "发送备份",
                onClick = {
                    if (sending) return@PrimaryButton
                    when {
                        manualHost.isNotBlank() && manualParsed == null -> sendError = "手动地址格式不正确，请输入 IP 或 IP:端口"
                        effectiveTarget == null -> sendError = "请先搜索并选择接收设备，或在上方手动输入接收方 IP 地址"
                        pairingCodeInput.length != 6 -> sendError = "请输入接收方屏幕上显示的 6 位数字配对码"
                        else -> {
                            sendError = null
                            confirmTarget = effectiveTarget
                        }
                    }
                },
                enabled = !sending,
                icon = Icons.Rounded.Send,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "发送前会再次确认。备份包含本机全部亲密记录与经期记录；不会发送主题设置、自定义背景或进行中的计时。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            // ---------------- Receive ----------------
            InfoBanner(
                text = "开启接收后，本机会在当前 Wi-Fi 内广播可被发现；对方发送后，请在本机核对备份预览并点“确认导入”才会写入数据。",
                icon = Icons.Rounded.Info,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(16.dp))
            if (!serverRunning) {
                Text(
                    text = "尚未开启接收服务。请确保两台设备连接到同一个 Wi-Fi（部分访客网络或路由器会隔离设备，此时请改用手动热点或 JSON 导入/导出）。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                PrimaryButton(
                    text = "开始接收",
                    onClick = {
                        if (sending) return@PrimaryButton
                        val result = server.start()
                        val error = result.exceptionOrNull()
                        if (error == null) {
                            serverRunning = true
                            receiveError = null
                            ips = localIpv4Addresses()
                        } else {
                            serverRunning = false
                            receiveError = error.message?.takeIf { it.isNotBlank() }?.let { "无法开启接收：$it" }
                                ?: "无法开启接收，请检查网络权限或端口是否被占用"
                        }
                    },
                    enabled = !sending,
                    icon = Icons.Rounded.Lan,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("本次配对码", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = server.pairingCode,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 9.sp
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "请把这 6 位数字告诉发送方；每次开启接收都会更新。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("本机地址（告诉发送方）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    SoftButton(
                        text = "刷新地址",
                        onClick = {
                            ips = localIpv4Addresses()
                            onMessage(if (ips.isEmpty()) "未检测到局域网 IPv4 地址，请检查 Wi-Fi 连接" else "已刷新本机地址")
                        },
                        enabled = !sending,
                        icon = Icons.Rounded.Refresh
                    )
                }
                Spacer(Modifier.height(4.dp))
                if (ips.isEmpty()) {
                    InfoBanner(
                        text = "暂未检测到可用的局域网 IPv4 地址。请确认本机已连接与发送方相同的 Wi-Fi，然后点“刷新地址”；如果仍为空，可让对方改用“手动热点”或 JSON 导出/导入。",
                        icon = Icons.Rounded.ErrorOutline,
                        tint = MaterialTheme.colorScheme.error
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ips.forEach { ip ->
                            Text(
                                text = "$ip:${server.port}",
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "通常填写 IP:${server.port}；如果对方只输入 IP 地址，应用会默认使用端口 ${server.port}。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(14.dp))
                SoftButton(
                    text = "停止接收",
                    onClick = {
                        if (sending) return@SoftButton
                        stopServer()
                        onMessage("已停止接收，其他设备暂时无法发现本机")
                    },
                    enabled = !sending,
                    contentColor = MaterialTheme.colorScheme.error,
                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
                )
            }
            if (receiveError != null) {
                Spacer(Modifier.height(10.dp))
                InfoBanner(text = receiveError ?: "", icon = Icons.Rounded.ErrorOutline, tint = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "保持此页面打开并停留在同一 Wi-Fi。关闭页面会自动停止接收；若长时间没有响应，请检查 Wi-Fi 是否开启了“AP 隔离/访客网络隔离”。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
    }

    confirmTarget?.let { target ->
        ConfirmDialog(
            title = "确认发送备份？",
            message = "将把本机的全部亲密与经期记录发送到「${target.deviceName}」（${target.host}:${target.port}）。\n\n对方需要核对配对码并在接收预览中点击“确认导入”才会写入数据；对方取消不会修改任何一方的数据。\n\n请确认这是你信任的设备，且两台设备处于同一局域网。",
            confirmLabel = "发送备份",
            onConfirm = {
                val toSend = target
                confirmTarget = null
                startSend(toSend)
            },
            onDismiss = { confirmTarget = null },
            confirmEnabled = !sending
        )
    }

    incoming?.let { request ->
        ConfirmDialog(
            title = "来自「${request.deviceName}」的备份",
            message = "对方请求向本机增量导入备份，预估合并结果：\n${request.plan.preview.summaryLine()}\n\n合并规则：同一 ID 以更新时间较新的版本为准，完全相同的记录只保留一份；较旧的版本不会覆盖较新的版本；同一时间戳内容不同的冲突保留本机版本并计入冲突。\n\n导入只合并亲密与经期记录，不会修改外观设置、自定义背景或进行中的计时。确认后才会写入本机。",
            confirmLabel = if (applyingIncoming) "正在导入…" else "确认导入",
            onConfirm = {
                if (applyingIncoming) return@ConfirmDialog
                applyingIncoming = true
                vm.applyImportPlan(request.plan, clearPreview = false) { outcome, error ->
                    applyingIncoming = false
                    incoming = null
                    if (outcome != null) {
                        server.resolve(request.token, LanDecision.applied(outcome))
                        onMessage("已导入：${outcome.counts.summaryLine()}")
                    } else {
                        val reason = error ?: "导入失败"
                        server.resolve(request.token, LanDecision.failed(reason))
                        onMessage("导入失败：$reason")
                    }
                }
            },
            onDismiss = {
                if (!applyingIncoming) {
                    incoming = null
                    server.resolve(request.token, null)
                    onMessage("已取消本次局域网导入，本机数据没有变化")
                }
            },
            dismissLabel = "拒绝",
            confirmEnabled = !applyingIncoming
        )
    }
}
