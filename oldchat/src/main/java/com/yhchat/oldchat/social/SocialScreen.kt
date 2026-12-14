@file:OptIn(ExperimentalMaterial3Api::class)

package com.yhchat.oldchat.social

import androidx.compose.foundation.background
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.yhchat.oldchat.api.Moment
import com.yhchat.oldchat.api.MomentComment
import java.text.DateFormat
import java.util.Date

private val audiences = listOf("公开", "仅好友", "仅自己")

@Composable
private fun MomentEditor(state: SocialState, post: (String, List<Uri>, Int) -> Unit, dismiss: () -> Unit) {
    var body by rememberSaveable { mutableStateOf("") }
    var photos by rememberSaveable { mutableStateOf(arrayListOf<Uri>()) }
    var audience by rememberSaveable { mutableIntStateOf(1) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selected ->
        photos = ArrayList((photos + selected).distinct().take(9))
    }
    EditorDialog("发动态", state, body.isNotBlank() || photos.isNotEmpty(), "发布",
        { post(body, photos, audience) }, dismiss) {
        OutlinedTextField(body, { body = it }, enabled = !state.busy, label = { Text("分享新鲜事") },
            minLines = 3, maxLines = 7, modifier = Modifier.fillMaxWidth())
        photos.chunked(3).forEach { group ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                group.forEach { photo ->
                    AsyncImage(photo, "移除图片", Modifier.size(68.dp).clip(MaterialTheme.shapes.small)
                        .clickable(enabled = !state.busy) { photos = ArrayList(photos - photo) }, contentScale = ContentScale.Crop)
                }
            }
        }
        TextButton(onClick = { picker.launch("image/*") }, enabled = !state.busy && photos.size < 9) {
            Text("添加图片 ${photos.size}/9" + if (photos.isEmpty()) "" else " · 点图移除")
        }
        Text("谁可以看", style = MaterialTheme.typography.labelLarge)
        audiences.forEachIndexed { index, label ->
            Row(Modifier.fillMaxWidth().clickable(enabled = !state.busy) { audience = index }.heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RadioButton(selected = audience == index, onClick = null)
                Text(label)
            }
        }
    }
}

@Composable
private fun MomentCard(post: Moment, self: Long, busy: Boolean, showUser: (Long) -> Unit,
                       onImage: (Int) -> Unit, onLike: () -> Unit, onComment: (Int) -> Unit, onDelete: () -> Unit) {
    val time = remember(post.timeMs) {
        if (post.timeMs <= 0) "" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(post.timeMs))
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { showUser(post.authorId) },
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(post.avatar, post.name, Modifier.size(44.dp))
                    Column {
                        Text(post.name, style = MaterialTheme.typography.titleMedium)
                        Text(listOfNotNull(time.takeIf { it.isNotBlank() }, audiences.getOrNull(post.visibility)).joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (post.authorId == self) TextButton(onClick = onDelete, enabled = !busy) { Text("删除") }
            }
            if (post.body.isNotBlank()) Text(post.body)
            post.images.chunked(3).forEachIndexed { row, images ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    images.forEachIndexed { col, url ->
                        val index = row * 3 + col
                        AsyncImage(url, "查看图片 ${index + 1}",
                            Modifier.weight(1f).aspectRatio(if (post.images.size == 1) 1.4f else 1f)
                                .clip(MaterialTheme.shapes.medium).clickable { onImage(index) }, contentScale = ContentScale.Crop)
                    }
                    if (post.images.size > 2) repeat(3 - images.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Row {
                TextButton(enabled = !busy, onClick = onLike) { Text((if (post.liked) "已赞 " else "赞 ") + post.likes) }
                TextButton(enabled = !busy, onClick = { onComment(-1) }) { Text("评论 ${post.commentCount}") }
            }
            post.comments.forEachIndexed { index, comment ->
                Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { onComment(index) },
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(comment.name, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.widthIn(max = 112.dp).clickable { showUser(comment.userId) })
                    Text((if (comment.replyTo.isBlank()) "" else "回复 ${comment.replyTo}：") + comment.body, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun OldSocialScreen(account: String, target: Long?, onBack: (() -> Unit)?,
    openChat: (String, String?, String?) -> Unit, openProfile: (Long) -> Unit,
    imageViewer: @Composable (List<String>, Int, () -> Unit) -> Unit) {
    val model: SocialViewModel = viewModel(key = "social:$account:$target")
    val state by model.state.collectAsStateWithLifecycle()
    val active by model.account.collectAsStateWithLifecycle()
    val self = account.substringAfter(':').toLongOrNull() ?: return
    val mine = target == self
    val title = when { target == null -> "朋友圈"; mine -> "我的朋友圈"; else -> "用户详情" }
    LaunchedEffect(model) { model.open(account, target) }
    LaunchedEffect(active, state.busy) {
        if (active != account && (active != null || state.error != null || state.profile != null)) onBack?.invoke()
    }
    if (active != account) return
    val profile = state.profile
    LaunchedEffect(state.directChat) {
        val chat = state.directChat ?: return@LaunchedEffect
        model.chatOpened()
        openChat(chat, profile?.name, profile?.avatar)
    }
    var showInfo by rememberSaveable(account, target) { mutableStateOf(false) }
    var composing by rememberSaveable(account, target, state.submitted) { mutableStateOf(false) }
    var commentId by rememberSaveable(account, target, state.submitted) { mutableStateOf<Long?>(null) }
    var replyIndex by rememberSaveable(account, target) { mutableIntStateOf(-1) }
    var deleting by rememberSaveable(account, target, state.submitted) { mutableStateOf<Long?>(null) }
    var preview by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    val showUser: (Long) -> Unit = { id -> if (id > 0 && id != target) openProfile(id) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        TopAppBar(title = { Text(title) }, navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        }, actions = {
            if (target == null) com.yhchat.oldchat.miniapp.MiniAppsEntry(account)
            IconButton(onClick = { model.refresh() }, enabled = !state.busy) { Icon(Icons.Default.Refresh, "刷新") }
            if (mine || target == null) TextButton(enabled = !state.busy, onClick = {
                model.clearError()
                composing = true
            }) { Text("发动态") }
        })
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.error != null) item {
                Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { model.refresh() }, enabled = !state.busy) { Text("重新加载") }
            }
            if (profile != null) item {
                val access = remember(account, model) { model.detailAccess(account) }
                Card(Modifier.fillMaxWidth()) {
                    if (profile.cover.isNotBlank()) AsyncImage(profile.cover, "个人封面",
                        Modifier.fillMaxWidth().height(156.dp).clickable { preview = listOf(profile.cover) to 0 },
                        contentScale = ContentScale.Crop)
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(profile.avatar, profile.name, Modifier.size(76.dp).clickable(enabled = profile.avatar.isNotBlank()) {
                            preview = listOf(profile.avatar) to 0
                        })
                        Column(Modifier.weight(1f).clickable { showInfo = true }) {
                            Text(profile.name, style = MaterialTheme.typography.titleLarge)
                            com.yhchat.oldchat.api.TitleLabel(profile.title, profile.titleColor)
                            Text("旧聊号：${profile.code.ifBlank { profile.id.toString() }}")
                            Text("用户名：${profile.username.ifBlank { "未设置" }}")
                            Text("连续签到 ${profile.streak} 天", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (!mine && profile.friend) Button(enabled = !state.busy, onClick = { model.startChat(profile) },
                        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) { Text("发消息") }
                }
                com.yhchat.oldchat.api.ProfileActions(access, profile, mine)
                if (profile.bio.isNotBlank()) Text(profile.bio, Modifier.padding(top = 12.dp))
                Spacer(Modifier.height(16.dp))
                Text(if (mine) "我的动态" else "对方的动态", style = MaterialTheme.typography.titleMedium)
            }
            if (target == null) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true, false).forEach { friends ->
                        FilterChip(selected = state.friendsOnly == friends, enabled = !state.busy,
                            onClick = { model.refresh(friends) }, label = { Text(if (friends) "好友" else "全部") })
                    }
                }
            }
            if (state.posts.isEmpty() && !state.busy && state.error == null) item {
                Text("暂无动态", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(state.posts, key = { it.id }) { post ->
                MomentCard(post, self, state.busy, showUser,
                    onImage = { preview = post.images to it }, onLike = { model.like(post) },
                    onComment = { index -> model.clearError(); replyIndex = index; commentId = post.id },
                    onDelete = { model.clearError(); deleting = post.id })
            }
            if (state.more) item {
                TextButton(onClick = model::loadMore, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("加载更多") }
            }
        }
    }
    if (showInfo && profile != null) AlertDialog(onDismissRequest = { showInfo = false },
        title = { Text("账号信息") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(profile.name)
                if (profile.username.isNotBlank()) Text("用户名：${profile.username}")
                Text("旧聊号 ${profile.code.ifBlank { profile.id.toString() }}")
                if (profile.title.isNotBlank()) Text(profile.title)
                Text(profile.bio.ifBlank { "暂无个性签名" })
            }
        }, confirmButton = { TextButton(onClick = { showInfo = false }) { Text("关闭") } })
    if (composing) MomentEditor(state, model::post) { composing = false }
    state.posts.firstOrNull { it.id == commentId }?.let { row ->
        val reply = row.comments.getOrNull(replyIndex)
        var text by rememberSaveable(row.id, replyIndex) { mutableStateOf("") }
        EditorDialog(reply?.let { "回复 ${it.name}" } ?: "评论", state, text.isNotBlank(), "发送",
            { model.comment(row, text, reply) }, { commentId = null }) {
            OutlinedTextField(text, { text = it }, enabled = !state.busy, label = { Text("写评论") }, maxLines = 6)
        }
    }
    state.posts.firstOrNull { it.id == deleting }?.let { row ->
        EditorDialog("删除这条动态？", state, true, "删除", { model.remove(row) }, { deleting = null }) {
            Text("删除后无法恢复。")
        }
    }
    preview?.let { (images, index) -> imageViewer(images, index) { preview = null } }
}

@Composable
private fun Avatar(url: String, name: String, modifier: Modifier) {
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        if (url.isEmpty()) Icon(Icons.Default.Person, name, Modifier.padding(8.dp))
        else AsyncImage(url, name, contentScale = ContentScale.Crop)
    }
}

@Composable
private fun EditorDialog(title: String, state: SocialState, valid: Boolean, label: String,
                         submit: () -> Unit, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest = { if (!state.busy) dismiss() }, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(enabled = valid && !state.busy, onClick = submit) { Text(label) } },
        dismissButton = { TextButton(enabled = !state.busy, onClick = dismiss) { Text("取消") } })
}
