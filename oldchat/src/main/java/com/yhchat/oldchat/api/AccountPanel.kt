package com.yhchat.oldchat.api

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun OldAccountPanel(access: OldAccess, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var data by remember(access) { mutableStateOf(JSONObject()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var uid by remember { mutableStateOf<String?>(null) }
    var titles by remember { mutableStateOf<List<JSONObject>?>(null) }
    var scratch by remember { mutableStateOf(false) }
    var remaining by remember { mutableIntStateOf(-1) }
    suspend fun refresh() {
        data = access.call("users.me")
        remaining = data.optInt("scratch_remaining", -1)
        if (remaining < 0) {
            val info = access.call("me.scratch.status")
            remaining = info.optInt("remaining", info.optInt("remaining_count", -1))
        }
    }
    fun perform(change: Boolean = true, action: suspend () -> String) {
        if (busy) return
        busy = true
        status = ""
        scope.launch {
            try {
                status = action()
                if (change) {
                    onChanged()
                    refresh()
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = listOf(status, e.message ?: "操作失败").filter(String::isNotBlank).joinToString(" · ") }
            finally { busy = false }
        }
    }
    LaunchedEffect(access) { perform(false) { refresh(); "" } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { photo ->
        if (photo != null) perform {
            val id = access.upload(photo)
            access.call("users.updateProfile", JSONObject().put("cover_url", "ocmedia://pub/$id/orig"))
            "封面已更新"
        }
    }
    val user = data.optJSONObject("user") ?: data
    fun field(key: String) = data.text(key).ifBlank { user.text(key) }.ifBlank { "—" }
    val checked = data.optBoolean("checked_in_today", user.optBoolean("checked_in_today"))
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("旧币 ${field("coins")}    信誉分 ${field("reputation_score")}", style = MaterialTheme.typography.titleMedium)
        Text("连续签到 ${field("checkin_streak")} 天")
        Row {
            Button(enabled = !busy && !checked, onClick = { perform { access.call("me.checkin"); "签到成功" } }) {
                Text(if (checked) "今日已签到" else "签到")
            }
            TextButton(enabled = !busy && remaining != 0, onClick = { scratch = true }) {
                Text(if (remaining == 0) "今日已刮完" else "每日刮刮乐")
            }
        }
        Text("用户名：${field("username")}")
        TitleLabel(user.text("title").ifBlank { "未佩戴称号" }, user.text("title_color"))
        Row {
            TextButton(enabled = !busy, onClick = { picker.launch("image/*") }) { Text("设置封面") }
            TextButton(enabled = !busy, onClick = { uid = "" }) { Text("修改 UID") }
            TextButton(enabled = !busy, onClick = { perform(false) {
                titles = access.call("titles.catalog").rows("owned"); ""
            } }) { Text("我的称号") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) {
            Text(status)
            TextButton(enabled = !busy, onClick = { perform(false) { refresh(); "" } }) { Text("刷新账户") }
        }
    }
    uid?.let { value ->
        val valid = value.matches(Regex("[A-Za-z0-9]{3,20}")) && value.any { it.isDigit() } && value != field("uid_code")
        AlertDialog(onDismissRequest = { uid = null }, title = { Text("修改 UID") }, text = {
            Column {
                Text("当前 UID ${field("uid_code")}。修改后 30 天内不能再次修改。")
                OutlinedTextField(value, { uid = it.trim() }, singleLine = true, label = { Text("3–20 位字母和数字，须含数字") })
            }
        }, confirmButton = { TextButton(enabled = valid, onClick = {
            uid = null
            perform { access.call("users.updateUid", JSONObject().put("uid_code", value)); "UID 已修改" }
        }) { Text("确认修改") } }, dismissButton = { TextButton({ uid = null }) { Text("取消") } })
    }
    titles?.let { owned ->
        AlertDialog(onDismissRequest = { titles = null }, title = { Text("我的称号") }, text = {
            if (owned.isEmpty()) Text("暂无已获得的称号") else LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(owned) { item ->
                    val equipped = item.optBoolean("equipped")
                    ListItem(headlineContent = { TitleLabel(item.text("name"), item.text("color")) },
                        trailingContent = { Text(if (equipped) "卸下" else "佩戴") }, modifier = Modifier.clickable {
                            titles = null
                            perform {
                                access.call("titles.equip", JSONObject().put("title_id", if (equipped) "" else item.getString("title_id")))
                                "称号已更新"
                            }
                        })
                }
            }
        }, confirmButton = { TextButton({ titles = null }) { Text("关闭") } })
    }
    if (scratch) AlertDialog(onDismissRequest = { scratch = false }, title = { Text("每日刮刮乐") },
        text = { Text(if (remaining > 0) "今天还可刮 $remaining 次" else "刮开查看今天的旧币奖励") },
        confirmButton = { Button({ scratch = false; perform {
            val result = access.call("me.scratch.play")
            "获得 ${result.optInt("total_reward")} 旧币"
        } }) { Text("刮开") } }, dismissButton = { TextButton({ scratch = false }) { Text("取消") } })
}
