package com.yhchat.canary.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yhchat.canary.ui.components.ImageLoadPolicy
import com.yhchat.canary.ui.components.ImageNetwork
import com.yhchat.canary.ui.components.ImageRules

@Composable
internal fun ImageLoadingSettings() {
    val policy = ImageLoadPolicy.get(LocalContext.current)
    val rules by policy.rules.collectAsStateWithLifecycle()
    val connection by policy.current.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf(ImageNetwork.WIFI) }
    var editing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(policy) { policy.refresh() }
    Column {
        SettingsSwitchItem(Icons.Default.DataSaverOn, "省流量模式",
            if (rules.enabled) "按网络和图片类型控制自动下载" else "关闭时沿用默认加载方式，保留自定义规则",
            rules.enabled, { policy.save(rules.copy(enabled = it)) })
        if (!rules.enabled) return@Column
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("当前：${connection.label}", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge)
            Note("选择要设置的网络。勾选的图片可以自动下载，未勾选的只读缓存。聊天图片和表情可点按单独加载。")
            ImageNetwork.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { network ->
                        val count = ImageRules.kinds.count { ImageRules.key(network, it) in rules.allowed }
                        FilterChip(selected == network, onClick = { selected = network }, modifier = Modifier.weight(1f),
                            label = { Text("${network.title}  $count/${ImageRules.kinds.size}") })
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${selected.title}自动加载", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                val keys = ImageRules.kinds.map { ImageRules.key(selected, it) }.toSet()
                TextButton(onClick = { policy.save(rules.copy(allowed = rules.allowed + keys)) }) { Text("全选") }
                TextButton(onClick = { policy.save(rules.copy(allowed = rules.allowed - keys)) }) { Text("全关") }
            }
            ImageRules.kinds.chunked(2).forEach { pair ->
                Row {
                    pair.forEach { kind ->
                        val key = ImageRules.key(selected, kind)
                        val checked = key in rules.allowed
                        Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable {
                            policy.save(rules.copy(allowed = if (checked) rules.allowed - key else rules.allowed + key))
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp))
                            Text(kind.title, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (selected == ImageNetwork.OTHER) Note("包括有线网络，以及无法识别底层连接的 VPN。")
            if (selected == ImageNetwork.WIFI) {
                RuleToggle("计费 Wi-Fi 只读缓存", rules.skipMeteredWifi) { policy.save(rules.copy(skipMeteredWifi = it)) }
            }
            HorizontalDivider()
            Text("所有网络的附加限制", style = MaterialTheme.typography.titleSmall)
            RuleToggle("遵循系统流量节省设置", rules.followSystem) { policy.save(rules.copy(followSystem = it)) }
            Note("系统限制此应用的后台数据时，计费网络不自动下载。附加限制优先于上方勾选。")
            RuleToggle("跳过 GIF、TGS、APNG 动图", rules.skipAnimated) { policy.save(rules.copy(skipAnimated = it)) }
            Note("按图片链接后缀识别。无后缀或使用其他格式的动图按普通图片处理。")
            Row(Modifier.fillMaxWidth().clickable { editing = true }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("单张消息图片上限", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(if (rules.limitKb == 0) "不限" else "${rules.limitKb} KB", color = MaterialTheme.colorScheme.primary)
            }
            if (rules.limitKb > 0) {
                RuleToggle("大小未知时也不自动下载", rules.skipUnknown) { policy.save(rules.copy(skipUnknown = it)) }
            }
            Note("大小以消息提供的数据为准，不额外联网探测。已缓存的图片、本地文件、主动查看原图和导出不受影响。")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { policy.save(ImageRules(enabled = true, allowed = ImageRules.wifi)) }) { Text("恢复仅 Wi-Fi") }
                TextButton(onClick = { policy.save(rules.copy(allowed = emptySet())) }) { Text("全部只读缓存") }
            }
        }
    }
    if (editing && rules.enabled) {
        var value by rememberSaveable { mutableStateOf(rules.limitKb.toString()) }
        val amount = value.toIntOrNull()?.takeIf { it in 0..1048576 }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("单张消息图片上限") },
            text = {
                OutlinedTextField(value, { if (it.length <= 7 && it.all(Char::isDigit)) value = it },
                    singleLine = true, isError = amount == null, label = { Text("大小（KB）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("0 表示不限，最大 1048576 KB。1024 KB = 1 MB。") })
            }, confirmButton = {
                TextButton(enabled = amount != null, onClick = {
                    amount?.let { policy.save(rules.copy(limitKb = it)) }; editing = false
                }) { Text("保存") }
            }, dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } })
    }
}

@Composable
private fun RuleToggle(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, change)
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
