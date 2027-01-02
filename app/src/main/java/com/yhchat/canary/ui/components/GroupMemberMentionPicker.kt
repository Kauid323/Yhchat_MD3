package com.yhchat.canary.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yhchat.canary.data.di.EndpointAccess
import com.yhchat.canary.data.model.GroupMemberInfo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

@Composable
fun GroupMemberMentionPicker(
    groupId: String,
    keyword: String?,
    selectedIds: Set<String>,
    onMemberSelected: (GroupMemberInfo) -> Unit,
    onDismiss: () -> Unit,
    enableAnimations: Boolean = true,
    modifier: Modifier = Modifier,
    inSearchSheet: Boolean = false
) {
    val context = LocalContext.current
    val listGroupMembers = remember(context) { EndpointAccess.from(context).listGroupMembers() }
    // 空字符串表示刚输入 @；null 表示正在退场，保留最后一帧并取消搜索。
    var lastKeyword by remember(groupId) { mutableStateOf("") }
    var members by remember(groupId) { mutableStateOf<List<GroupMemberInfo>>(emptyList()) }
    var isLoading by remember(groupId) { mutableStateOf(true) }
    var errorText by remember(groupId) { mutableStateOf<String?>(null) }
    val query = keyword ?: lastKeyword
    val loading = isLoading || query != lastKeyword
    val canSelect = keyword != null && !loading
    var page by remember(groupId, keyword) { mutableStateOf(1) }
    var hasMore by remember(groupId, keyword) { mutableStateOf(false) }
    var retry by remember(groupId, keyword) { mutableStateOf(0) }

    BackHandler(enabled = keyword != null) { onDismiss() }

    LaunchedEffect(groupId, keyword, page, retry) {
        if (keyword == null) return@LaunchedEffect
        lastKeyword = keyword
        isLoading = true
        errorText = null
        if (page == 1 && keyword.isNotEmpty()) delay(200)
        val result = listGroupMembers(groupId = groupId, keywords = keyword, page = page)
        currentCoroutineContext().ensureActive()
        result.fold(
            onSuccess = { list ->
                val previous = if (page == 1) emptyList() else members
                members = (previous + list).distinctBy { it.userId }
                hasMore = inSearchSheet && list.size >= 50 && members.size > previous.size
            },
            onFailure = { error ->
                if (page == 1) members = emptyList()
                errorText = error.message ?: "加载失败"
            }
        )
        isLoading = false
    }

    Surface(
        modifier = modifier.fillMaxWidth().heightIn(max = if (inSearchSheet) 480.dp else 240.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 2.dp
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().then(
                if (enableAnimations) Modifier.animateContentSize(tween(180), alignment = Alignment.BottomCenter)
                else Modifier
            )
        ) {
            // 标题随列表滚动，键盘展开后即使只剩一行高度也能滚到成员。
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (inSearchSheet) "选择群成员" else if (query.isEmpty()) "选择群成员 · 继续输入以筛选" else "选择群成员 · @$query",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = onDismiss, enabled = keyword != null) {
                        Icon(Icons.Default.Close, contentDescription = "取消选择群成员")
                    }
                }
                if (loading && members.isNotEmpty()) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                } else {
                    HorizontalDivider()
                }
            }

            when {
                loading && members.isEmpty() -> item {
                    Text(
                        text = "加载中...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                errorText != null && !inSearchSheet -> item {
                    Text(
                        text = errorText ?: "加载失败",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                members.isEmpty() && errorText == null -> item {
                    Text(
                        text = "没有匹配的群成员",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                else -> items(members, key = { member -> member.userId }) { member ->
                    GroupMemberMentionRow(
                        member = member,
                        isSelected = selectedIds.contains(member.userId),
                        enabled = canSelect,
                        onSelected = onMemberSelected
                    )
                }
            }
            if (inSearchSheet && !loading && (errorText != null || hasMore)) {
                item {
                    androidx.compose.material3.TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            isLoading = true
                            if (errorText != null) retry++ else page++
                        }
                    ) { Text(if (errorText != null) "加载失败，点击重试" else "加载更多成员") }
                }
            }
        }
    }
}

@Composable
private fun GroupMemberMentionRow(
    member: GroupMemberInfo,
    isSelected: Boolean,
    enabled: Boolean,
    onSelected: (GroupMemberInfo) -> Unit
) {
    val badgeText = when (member.permissionLevel) {
        100 -> "群主"
        2 -> "管理员"
        else -> null
    }
    val badgeColor = when (member.permissionLevel) {
        100 -> Color(0xFFFF9800)
        2 -> Color(0xFF2196F3)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled && !isSelected) { onSelected(member) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(
            checked = isSelected,
            enabled = enabled,
            onCheckedChange = null
        )

        AsyncImage(
            model = ImageUtils.createAvatarImageRequest(LocalContext.current, member.avatarUrl),
            contentDescription = member.name,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = member.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (badgeText != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = badgeColor
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}
