package com.yhchat.oldchat.api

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
import java.security.SecureRandom

internal suspend fun OldAccess.call(method: String, params: JSONObject = JSONObject()) =
    run { api, session -> api.rpc.call(method, params, session.token) }

@Composable
fun ProfileActions(access: OldAccess, profile: SocialProfile, mine: Boolean) {
    val scope = rememberCoroutineScope()
    var friends by remember { mutableStateOf<List<Friend>?>(null) }
    var recipient by remember { mutableStateOf<Friend?>(null) }
    var sent by remember(profile.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    fun submit(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        notice = ""
        scope.launch {
            try { action() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }
    Row {
        if (!mine && !profile.friend) OutlinedButton(enabled = !sent && !busy, onClick = {
            submit {
                access.call("friends.request", JSONObject().put("to_user_id", profile.id))
                sent = true
            }
        }) { Text(if (sent) "已发送申请" else "添加好友") }
        TextButton(enabled = !busy, onClick = {
            submit { friends = access.run { api, session -> api.friends(session) } }
        }) { Text("推荐给朋友") }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (notice.isNotBlank()) Text(notice)
    friends?.let { list ->
        AlertDialog(onDismissRequest = { friends = null }, title = { Text("选择好友") }, text = {
            if (list.isEmpty()) Text("暂无好友") else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(list, key = { it.id }) { friend ->
                    ListItem(headlineContent = { Text(friend.name) }, supportingContent = { Text(friend.id.toString()) },
                        modifier = Modifier.clickable { friends = null; recipient = friend })
                }
            }
        }, confirmButton = { TextButton({ friends = null }) { Text("取消") } })
    }
    recipient?.let { friend ->
        AlertDialog(onDismissRequest = { recipient = null }, title = { Text("发送名片") },
            text = { Text("将 ${profile.name} 推荐给 ${friend.name}？") },
            dismissButton = { TextButton({ recipient = null }) { Text("取消") } },
            confirmButton = { TextButton({
                recipient = null
                submit {
                    val chat = access.run { api, session -> api.openDirect(session, friend).id }
                    val card = JSONObject().put("kind", "user").put("id", profile.id.toString())
                    if (profile.code.isNotBlank()) card.put("ncuid", profile.code)
                    access.call("messages.send", JSONObject().put("chat_id", chat).put("type", 7)
                        .put("random_id", (SecureRandom().nextLong() and Long.MAX_VALUE).coerceAtLeast(1L))
                        .put("body", JSONObject().put("card", card).toString()))
                    notice = "已向 ${friend.name} 发送名片"
                }
            }) { Text("发送") } })
    }
}
