package com.yhchat.canary.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yhchat.canary.ui.components.rememberSharedPreferences
import com.yhchat.canary.ui.conversation.ConversationSort
import com.yhchat.canary.ui.conversation.rememberConversationSort

@Composable
internal fun ConversationSortSettings() {
    val settings = rememberConversationSort()
    val prefs = rememberSharedPreferences(ConversationSort.PREFS)
    val order = settings.order
    fun move(from: Int, to: Int) {
        val updated = order.toMutableList().apply { add(to, removeAt(from)) }
        prefs.edit().putString(ConversationSort.ORDER, updated.joinToString(",") { it.id }).apply()
    }

    SettingsGroup(title = "会话列表 - 排序", items = buildList {
        add {
            SettingsSwitchItem(
                icon = Icons.AutoMirrored.Filled.List,
                title = "会话排序",
                subtitle = if (settings.enabled) "用上下箭头调整优先级。关闭单项会跳过该规则。" else "关闭时沿用原有顺序，仅在本机生效。",
                checked = settings.enabled,
                onCheckedChange = { prefs.edit().putBoolean(ConversationSort.ENABLED, it).apply() }
            )
        }
        if (settings.enabled) {
            order.forEachIndexed { index, rule ->
                add {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(rule.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        IconButton(enabled = index > 0, onClick = { move(index, index - 1) }) {
                            Icon(Icons.Default.KeyboardArrowUp, "上移${rule.label}")
                        }
                        IconButton(enabled = index < order.lastIndex, onClick = { move(index, index + 1) }) {
                            Icon(Icons.Default.KeyboardArrowDown, "下移${rule.label}")
                        }
                        Switch(checked = rule.id !in settings.disabled, onCheckedChange = { checked ->
                            val disabled = if (checked) settings.disabled - rule.id else settings.disabled + rule.id
                            prefs.edit().putString(ConversationSort.DISABLED, disabled.joinToString(",")).apply()
                        })
                    }
                }
            }
            add {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "普通和免打扰只区分未读消息。按顺序比较，时间越新越靠前，置顶区不变。", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        prefs.edit().remove(ConversationSort.ORDER).remove(ConversationSort.DISABLED).apply()
                    }) { Text("恢复默认") }
                }
            }
        }
    })
}
