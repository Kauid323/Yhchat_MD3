package com.yhchat.canary.ui.components

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.model.GroupMemberInfo
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupMemberMentionPicker(
    groupId: String,
    keyword: String,
    selectedIds: Set<String>,
    onMemberSelected: (GroupMemberInfo) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val groupRepository = remember { RepositoryFactory.getGroupRepository(context) }
    var members by remember(groupId, keyword) { mutableStateOf<List<GroupMemberInfo>>(emptyList()) }
    var isLoading by remember(groupId, keyword) { mutableStateOf(true) }
    var errorText by remember(groupId, keyword) { mutableStateOf<String?>(null) }
    // Capture the chat window's insets; a non-focusable dialog has no IME target of its own.
    val inputInsets = WindowInsets.ime.union(WindowInsets.navigationBars)

    BackHandler { onDismiss() }

    LaunchedEffect(groupId, keyword) {
        if (keyword.isNotEmpty()) delay(200)
        val result = groupRepository.getGroupMembers(groupId = groupId, keywords = keyword, page = 1)
        currentCoroutineContext().ensureActive()
        result.fold(
            onSuccess = { list ->
                members = list.distinctBy { it.userId }
            },
            onFailure = { error ->
                errorText = error.message ?: "加载失败"
            }
        )
        isLoading = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier.fillMaxWidth(),
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
        contentWindowInsets = { inputInsets }
    ) {
        // Material3 1.5 ignores isFocusable. Keep the IME attached to the original
        // BasicTextField and place this touchable window behind the keyboard.
        val sheetView = LocalView.current
        DisposableEffect(sheetView) {
            val window = (sheetView.parent as? DialogWindowProvider)?.window
            window?.addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
            )
            // The window belongs to this sheet. Don't take focus again during disposal.
            onDispose { }
        }
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("选择群成员", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (keyword.isEmpty()) "继续输入群成员名称以筛选" else "@$keyword",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "取消选择群成员")
                }
            }

            HorizontalDivider()

            when {
                isLoading -> {
                    Text(
                        text = "加载中...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                errorText != null -> {
                    Text(
                        text = errorText ?: "加载失败",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                members.isEmpty() -> {
                    Text(
                        text = "没有匹配的群成员",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(members, key = { member -> member.userId }) { member ->
                            GroupMemberMentionRow(
                                member = member,
                                isSelected = selectedIds.contains(member.userId),
                                onSelected = onMemberSelected
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupMemberMentionRow(
    member: GroupMemberInfo,
    isSelected: Boolean,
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
            .clickable(enabled = !isSelected) { onSelected(member) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(
            checked = isSelected,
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
