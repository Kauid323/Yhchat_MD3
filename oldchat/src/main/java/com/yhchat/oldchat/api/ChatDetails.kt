package com.yhchat.oldchat.api

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import java.text.DateFormat
import java.util.Date

@Composable
fun ResolveChatPeer(access: OldAccess, chat: Long, close: () -> Unit, openUser: (Long) -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface {
            var error by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(access, chat) {
                try {
                    val id = access.run { api, session ->
                        session.friendSnapshot?.second?.firstOrNull { it.chatId == chat }?.id
                            ?: api.dialogs(session).firstOrNull { it.id == chat && !it.group }?.peer?.takeIf { it > 0 }
                            ?: api.dialogFriends(session).firstOrNull { it.chatId == chat }?.id
                            ?: api.history(session, chat).firstOrNull { it.senderId > 0 && it.senderId != session.userId }?.senderId
                            ?: error("没有找到该会话的用户")
                    }
                    openUser(id)
                    close()
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "加载用户失败" }
            }
            Column(Modifier.padding(24.dp)) {
                TextButton(onClick = close) { Text("返回") }
                if (error == null) CircularProgressIndicator() else Text(error.orEmpty())
            }
        }
    }
}

@Composable
fun OldChatHistory(access: OldAccess, chat: Long, back: () -> Unit, showHeader: Boolean = true, messageContent: @Composable (Message) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var before by remember { mutableLongStateOf(0L) }
    var generation by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<Message>()) }
    var more by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<String?>(null) }
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(chat, generation) {
        busy = true
        failure = null
        try {
            val page = access.run { api, session ->
                val result = if (query.isBlank()) api.history(session, chat, before) else api.search(session, chat, query, before)
                val avatars = api.avatars(session, result.map { it.avatar })
                result.map { it.copy(avatar = avatars[it.avatar].orEmpty()) }
            }
            val next = page.filter { before == 0L || it.seq < before }
            rows = if (before == 0L) next else rows + next
            more = page.size >= OldChatApi.PAGE_SIZE && next.isNotEmpty()
            if (before == 0L && rows.isNotEmpty()) list.scrollToItem(0)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failure = e.message ?: "获取聊天记录失败" }
        finally { busy = false }
    }
    Column(Modifier.fillMaxSize().padding(16.dp).imePadding()) {
        if (showHeader) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            TextButton(onClick = back) { Text("返回") }
            Text("聊天记录", style = MaterialTheme.typography.titleLarge)
        }
        Row {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), singleLine = true, label = { Text("搜索聊天记录") })
            TextButton(onClick = { query = input.trim(); before = 0; rows = emptyList(); generation++ }) { Text("搜索") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(state = list) {
            items(rows, key = { it.seq }) { row ->
                Text(formatter.format(Date(row.createdMs)), style = MaterialTheme.typography.labelSmall)
                messageContent(row)
                HorizontalDivider()
            }
            if (!busy) item {
                when {
                    failure != null -> { Text(failure.orEmpty()); TextButton({ generation++ }) { Text("重试") } }
                    rows.isEmpty() -> Text("没有找到消息")
                    more -> TextButton({ before = rows.last().seq; generation++ }) { Text("加载更早的消息") }
                }
            }
        }
    }
}

@Composable
fun TitleLabel(title: String, raw: String) {
    if (title.isBlank()) return
    val color = remember(raw) { raw.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { Color(it or 0xff000000.toInt()) } }
        ?: MaterialTheme.colorScheme.primary
    Surface(shape = MaterialTheme.shapes.small, color = color.copy(alpha = .15f)) {
        Text(title, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), color = color, style = MaterialTheme.typography.labelMedium)
    }
}
