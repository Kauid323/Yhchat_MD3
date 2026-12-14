package com.yhchat.canary.ui.social

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.yhchat.canary.ui.chat.ChatActivity
import com.yhchat.canary.ui.components.ImageViewer
import com.yhchat.canary.ui.user.UserDetailActivity
import com.yhchat.oldchat.social.OldSocialScreen

@Composable
fun SocialScreen(account: String, target: Long?, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    OldSocialScreen(account, target, onBack,
        openChat = { chat, name, avatar ->
            context.startActivity(Intent(context, ChatActivity::class.java).apply {
                putExtra("chatId", chat)
                putExtra("chatType", 1)
                putExtra("chatName", name)
                putExtra("avatarUrl", avatar)
                putExtra("userId", account)
            })
        },
        openProfile = { UserDetailActivity.startProvider(context, account, it) },
        imageViewer = { urls, index, close -> ImageViewer(imageUrls = urls, initialIndex = index, onDismiss = close) }
    )
}
