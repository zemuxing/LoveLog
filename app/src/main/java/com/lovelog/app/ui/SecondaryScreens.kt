package com.lovelog.app.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import com.lovelog.app.AppViewModel
import com.lovelog.app.model.AppData

@Composable
fun ProfileAvatar(avatarBase64: String?, size: Dp = 46.dp, modifier: Modifier = Modifier) {
    val palette = LocalLovePalette.current
    val bitmap = remember(avatarBase64) {
        avatarBase64?.takeIf { it.isNotBlank() }?.let { encoded ->
            runCatching {
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier.size(size).clip(shape).background(palette.accent.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(shape)
            )
        } else {
            Icon(
                Icons.Rounded.Person,
                contentDescription = "头像",
                tint = palette.accent,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

@Composable
fun ProfileEditorScreen(
    vm: AppViewModel,
    data: AppData,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    var nickname by remember(data.settings.nickname) { mutableStateOf(data.settings.nickname.orEmpty()) }
    var picking by remember { mutableStateOf(false) }
    val avatarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            picking = true
            vm.applyAvatar(uri) { err ->
                picking = false
                onMessage(err ?: "头像已更新")
            }
        }
    }
    BounceScrollContainer(modifier = modifier.fillMaxSize().navigationBarsPadding()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") { BackHeader(title = "个人资料", onBack = onBack) }

            item(key = "profile_card") {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(28.dp))
                                .clickable(
                                    enabled = !picking,
                                    role = Role.Button,
                                    onClick = { avatarLauncher.launch("image/*") }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            ProfileAvatar(data.settings.avatarBase64, size = 96.dp)
                        }
                        Spacer(Modifier.height(14.dp))
                        OutlinedSoftButton(
                            text = if (picking) "正在处理…" else "更换头像",
                            icon = Icons.Rounded.PhotoCamera,
                            onClick = { if (!picking) avatarLauncher.launch("image/*") },
                            enabled = !picking,
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    Spacer(Modifier.height(16.dp))
                    SettingsHeader(icon = Icons.Rounded.Save, title = "昵称")
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = nickname,
                        onValueChange = { if (it.length <= 16) nickname = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("最多 16 个字") },
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = "保存昵称",
                        icon = Icons.Rounded.Save,
                        onClick = {
                            val name = nickname.trim()
                            vm.setNickname(name) { err ->
                                if (err == null) {
                                    onMessage("昵称已保存")
                                    onBack()
                                } else onMessage(err)
                            }
                        },
                        enabled = nickname.trim().isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun BackupScreen(
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onOpenLan: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BounceScrollContainer(modifier = modifier.fillMaxSize().navigationBarsPadding()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") { BackHeader(title = "备份与传输", onBack = onBack) }

            item(key = "json") {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SettingsHeader(icon = Icons.Rounded.Upload, title = "JSON 备份")
                    Spacer(Modifier.height(14.dp))
                    OutlinedSoftButton(
                        text = "导出 JSON",
                        icon = Icons.Rounded.Download,
                        onClick = onExportJson,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedSoftButton(
                        text = "导入 JSON",
                        icon = Icons.Rounded.Upload,
                        onClick = onImportJson,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    )
                }
            }

            item(key = "lan") {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SettingsHeader(icon = Icons.Rounded.Share, title = "局域网传输")
                    Spacer(Modifier.height(14.dp))
                    SoftButton(
                        text = "传输到附近设备",
                        icon = Icons.Rounded.Share,
                        onClick = onOpenLan,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    )
                }
            }
        }
    }
}
