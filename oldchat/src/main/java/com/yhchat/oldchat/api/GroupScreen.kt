package com.yhchat.oldchat.api

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONArray

private data class MemberRow(val id: Long, val name: String, val role: Int, val banned: Boolean,
    val avatar: String, val title: String, val color: String)
private data class GroupOperation(val label: String, val method: String, val params: JSONObject)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OldGroupDetailsScreen(
    access: OldAccess,
    chat: Long,
    groupName: String,
    onClose: () -> Unit,
    onUser: (Long) -> Unit,
    onLeave: () -> Unit
) {
    var history by rememberSaveable(chat) { mutableStateOf(false) }
    val back: () -> Unit = { if (history) history = false else onClose() }
    BackHandler(onBack = back)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(if (history) "聊天记录" else groupName.ifBlank { "群聊详情" }) },
                navigationIcon = {
                    IconButton(onClick = back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (history) {
                OldChatHistory(access, chat, back, showHeader = false) { row ->
                    OldHistoryMessage(row, onUser)
                }
            } else {
                OldGroupContent(access, chat, onHistory = { history = true }, onUser = onUser, onLeave = onLeave)
            }
        }
    }
}

@Composable
private fun OldHistoryMessage(message: Message, onUser: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        coil.compose.AsyncImage(
            model = message.avatar,
            contentDescription = "${message.name}的头像",
            modifier = Modifier.size(38.dp).clickable { onUser(message.senderId) }
        )
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(message.name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.clickable { onUser(message.senderId) })
                TitleLabel(message.title, message.titleColor)
            }
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    message.quote?.let { Text("${it.name}：${it.text}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(message.displayText, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun OldGroupContent(access: OldAccess, chat: Long, onHistory: () -> Unit,
                   onUser: (Long) -> Unit, onLeave: () -> Unit) {
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf(JSONObject()) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var avatar by remember { mutableStateOf("") }
    var members by remember { mutableStateOf(emptyList<MemberRow>()) }
    var version by remember { mutableLongStateOf(0L) }
    var more by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<MemberRow?>(null) }
    var confirm by remember { mutableStateOf<GroupOperation?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    fun params() = JSONObject().put("chat_id", chat)
    suspend fun loadMembers(cursor: Long) {
        val page = access.call("chat.members.diff", params().put("since_ver", cursor).put("limit", 200))
        val users = page.rows("users").associateBy { it.optLong("user_id") }
        val urls = access.run { api, session -> api.avatars(session, users.values.map { it.avatarRef() }) }
        val merged = if (cursor == 0L) linkedMapOf<Long, MemberRow>() else members.associateByTo(linkedMapOf()) { it.id }
        for (row in page.rows("members")) {
            val id = row.optLong("user_id")
            if (id <= 0) continue
            if (row.optBoolean("left")) {
                merged.remove(id)
                continue
            }
            val user = users[id]
            val until = row.optLong("ban_until")
            merged[id] = MemberRow(id, row.text("group_nick").ifBlank { user?.name().orEmpty() }.ifBlank { id.toString() },
                row.optInt("role"), until > (if (until < 10000000000L) System.currentTimeMillis() / 1000 else System.currentTimeMillis()),
                urls[user?.avatarRef().orEmpty()].orEmpty(), row.text("group_title").ifBlank { user?.text("title").orEmpty() },
                user?.text("title_color").orEmpty())
        }
        members = merged.values.sortedByDescending { it.role }
        version = page.optLong("next_ver")
        more = page.optBoolean("has_more") && version > cursor
    }
    suspend fun refresh() {
        info = access.call("chats.getInfo", params())
        val ref = info.optJSONObject("chat")?.optJSONObject("ext")?.avatarRef().orEmpty()
        avatar = access.run { api, session -> api.avatars(session, listOf(ref))[ref].orEmpty() }
        loadMembers(0)
        dialog = access.run { api, session -> api.dialogs(session).firstOrNull { it.id == chat } }
    }
    fun execute(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try { action() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }
    fun update(body: JSONObject, method: String = "chats.updateGroup") = execute {
        access.call(method, body)
        refresh()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) execute {
            val id = access.upload(uri).toLong()
            access.call("chats.updateGroup", params().put("avatar_media_id", id).put("avatar_url", "ocmedia://pub/$id/orig"))
            refresh()
        }
    }
    LaunchedEffect(chat) { execute { refresh() } }
    if (files) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { files = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) { GroupFiles(access, chat) { files = false } }
        }
        return
    }
    val group = info.optJSONObject("chat")
    val ext = group?.optJSONObject("ext") ?: JSONObject()
    val role = info.optInt("my_role", info.optJSONObject("my_member")?.optInt("role") ?: 0)
    val nick = info.optJSONObject("my_member")?.optJSONObject("ext")?.text("group_nick").orEmpty()
    val fields = mapOf("title" to "群名称", "announcement" to "群公告", "group_nick" to "我的群昵称", "invite" to "邀请好友")
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row {
            Text("群聊详情", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(enabled = !busy, onClick = { execute { refresh() } }) { Text("刷新") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        LazyColumn {
            item {
                ListItem(headlineContent = { Text(ext.text("title").ifBlank { dialog?.title ?: "群聊" }) },
                    leadingContent = { AsyncImage(avatar, "群头像", Modifier.size(56.dp)) },
                    supportingContent = { Text("群号 $chat · ${group?.optInt("member_count") ?: members.size} 人") })
                Row {
                    TextButton(onHistory) { Text("搜索聊天记录") }
                    TextButton({ files = true }) { Text("群文件") }
                }
                Text(ext.text("announcement").ifBlank { "暂无群公告" })
                HorizontalDivider()
                Text("群聊设置", style = MaterialTheme.typography.titleMedium)
                TextButton(enabled = !busy, onClick = { editing = "group_nick" }) { Text("我的群昵称：${nick.ifBlank { "未设置" }}") }
                dialog?.let { current ->
                    GroupToggle("消息免打扰", current.muted, !busy) { value ->
                        execute {
                            access.run { api, session -> api.setMuted(session, current, value) }
                            dialog = current.copy(muted = value)
                        }
                    }
                    GroupToggle("折叠会话", current.folded, !busy) { value ->
                        execute {
                            access.call("dialogs.setSettings", params().put("muted", current.muted).put("folded", value).put("mute_until", 0))
                            dialog = current.copy(folded = value)
                        }
                    }
                }
                if (role >= 1) {
                    Text("群管理", style = MaterialTheme.typography.titleMedium)
                    Row {
                        TextButton(enabled = !busy, onClick = { editing = "announcement" }) { Text("编辑公告") }
                        if (role == 2) {
                            TextButton(enabled = !busy, onClick = { editing = "title" }) { Text("改群名") }
                            TextButton(enabled = !busy, onClick = { picker.launch("image/*") }) { Text("换群头像") }
                        }
                    }
                    mapOf("global_mute" to "全员禁言", "join_approval" to "入群审核", "discoverable" to "允许公开搜索").forEach { (key, label) ->
                        if (role == 2 || key == "global_mute") GroupToggle(label, ext.optBoolean(key), !busy) { update(params().put(key, it)) }
                    }
                }
                if (group != null) {
                    TextButton(enabled = !busy, onClick = { editing = "invite" }) { Text("邀请好友") }
                    TextButton(enabled = !busy, onClick = {
                        confirm = if (role == 2) GroupOperation("解散该群（无法恢复）", "chats.dissolve", params())
                        else GroupOperation("退出该群", "chats.leave", params())
                    }) { Text(if (role == 2) "解散群聊" else "退出群聊", color = MaterialTheme.colorScheme.error) }
                }
                HorizontalDivider()
                Text("群成员", style = MaterialTheme.typography.titleMedium)
            }
            items(members, key = { it.id }) { member ->
                ListItem(headlineContent = { Text(member.name) },
                    leadingContent = { AsyncImage(member.avatar, "${member.name}的头像", Modifier.size(42.dp)) },
                    supportingContent = { Column { TitleLabel(member.title, member.color); Text(member.id.toString()) } },
                    trailingContent = { Text(when (member.role) { 2 -> "群主"; 1 -> "管理员"; else -> if (member.banned) "已禁言" else "" }) },
                    modifier = Modifier.clickable { if (role > member.role) selected = member else onUser(member.id) })
            }
            if (more) item { TextButton(enabled = !busy, onClick = { execute { loadMembers(version) } }) { Text("更多成员") } }
        }
    }
    editing?.let { key ->
        var value by remember(key) { mutableStateOf(if (key == "group_nick") nick else ext.text(key)) }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(fields.getValue(key)) }, text = {
            OutlinedTextField(value, { value = it }, singleLine = key != "announcement", label = { Text(if (key == "invite") "好友数字用户 ID" else fields.getValue(key)) })
        }, confirmButton = { TextButton(enabled = when (key) {
            "invite" -> (value.trim().toLongOrNull() ?: 0) > 0
            "title" -> value.isNotBlank()
            else -> true
        }, onClick = {
            editing = null
            when (key) {
                "invite" -> update(params().put("user_ids", JSONArray().put(value.trim().toLong())), "chats.invite")
                "group_nick" -> update(params().put(key, value.trim()), "chats.updateMember")
                else -> update(params().put(key, value.trim()))
            }
        }) { Text("确定") } }, dismissButton = { TextButton({ editing = null }) { Text("取消") } })
    }
    selected?.let { member ->
        fun operation(label: String, method: String, body: JSONObject) {
            selected = null
            confirm = GroupOperation("$label · ${member.name} (${member.id})", method, body)
        }
        fun target() = params().put("user_id", member.id)
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(member.name) }, text = {
            Column {
                TextButton({ selected = null; onUser(member.id) }) { Text("查看资料") }
                if (role == 2) {
                    val label = if (member.role == 1) "取消管理员" else "设为管理员"
                    TextButton({ operation(label, "chats.updateMember", target().put("role", if (member.role == 1) 0 else 1)) }) { Text(label) }
                    TextButton({ operation("转让群主", "chats.transferOwner", params().put("new_owner_id", member.id)) }) { Text("转让群主") }
                }
                val label = if (member.banned) "解除禁言" else "禁言 10 分钟"
                TextButton({ operation(label, "chats.banMember", target().put("minutes", if (member.banned) 0 else 10)) }) { Text(label) }
                TextButton({ operation("移出群聊", "chats.kick", target()) }) { Text("移出群聊") }
            }
        }, confirmButton = { TextButton({ selected = null }) { Text("关闭") } })
    }
    confirm?.let { op ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("确认操作") }, text = { Text(op.label) },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                confirm = null
                execute {
                    access.call(op.method, op.params)
                    if (op.method in setOf("chats.dissolve", "chats.leave")) onLeave() else refresh()
                }
            }) { Text("确认") } }, dismissButton = { TextButton({ confirm = null }) { Text("取消") } })
    }
}

@Composable
private fun GroupToggle(label: String, value: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    ListItem(headlineContent = { Text(label) }, trailingContent = { Switch(value, change, enabled = enabled) })
}

@Composable
private fun GroupFiles(access: OldAccess, chat: Long, close: () -> Unit) {
    val handler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var keyword by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var busy by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    fun load(before: Long) {
        busy = true
        error = ""
        scope.launch {
            try {
                val page = access.call("messages.listFiles", JSONObject().put("chat_id", chat).put("keyword", keyword)
                    .put("before_seq", before).put("limit", 30).put("include_expired", false))
                val files = page.rows("files").filter { it.optLong("seq") > 0 && (before == 0L || it.optLong("seq") < before) }
                rows = (if (before == 0L) files else rows + files).distinctBy { it.optLong("seq") }.sortedByDescending { it.optLong("seq") }
                more = files.isNotEmpty() && page.optBoolean("has_more", files.size >= 30)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "文件加载失败" }
            finally { busy = false }
        }
    }
    LaunchedEffect(chat) { load(0) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row {
            TextButton(close) { Text("返回") }
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), singleLine = true, label = { Text("群文件") })
            TextButton(enabled = !busy, onClick = { keyword = input.trim(); rows = emptyList(); load(0) }) { Text("搜索") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        if (rows.isEmpty() && !busy && error.isBlank()) Text("暂无文件")
        LazyColumn {
            items(rows, key = { it.optLong("seq") }) { row ->
                ListItem(headlineContent = { Text(row.text("name").ifBlank { "文件" }) }, supportingContent = { Text("${row.optLong("size")} 字节") },
                    modifier = Modifier.clickable(enabled = !busy) {
                        scope.launch {
                            try {
                                val ref = "ocmedia://$chat/${row.getLong("media_id")}/orig"
                                val link = access.run { api, session -> api.avatars(session, listOf(ref))[ref] }
                                check(!link.isNullOrBlank()) { "文件不可用或已过期" }
                                handler.openUri(link)
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { error = "无法打开该文件，请检查文件是否过期" }
                        }
                    })
            }
            if (more && rows.isNotEmpty()) item { TextButton(enabled = !busy, onClick = { load(rows.last().getLong("seq")) }) { Text("加载更多") } }
        }
    }
}
