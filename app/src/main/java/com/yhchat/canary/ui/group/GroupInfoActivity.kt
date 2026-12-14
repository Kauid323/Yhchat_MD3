package com.yhchat.canary.ui.group

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yhchat.canary.ui.base.BaseActivity
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import dagger.hilt.android.AndroidEntryPoint
import com.yhchat.canary.messaging.ChatProvider
import com.yhchat.canary.ui.user.UserDetailActivity
import com.yhchat.oldchat.api.OldGroupDetailsScreen
import javax.inject.Inject

@AndroidEntryPoint
class GroupInfoActivity : BaseActivity() {

    @Inject lateinit var provider: ChatProvider

    companion object {
        const val EXTRA_GROUP_ID = "groupId"
        const val EXTRA_GROUP_NAME = "groupName"

        fun createIntent(context: android.content.Context, groupId: String, groupName: String) =
            Intent(context, GroupInfoActivity::class.java).apply {
                putExtra(EXTRA_GROUP_ID, groupId)
                putExtra(EXTRA_GROUP_NAME, groupName)
            }

        fun start(context: android.content.Context, groupId: String, groupName: String) {
            context.startActivity(createIntent(context, groupId, groupName))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val groupId = intent.getStringExtra(EXTRA_GROUP_ID)
        if (groupId.isNullOrBlank()) {
            finish()
            return
        }
        val groupName = intent.getStringExtra(EXTRA_GROUP_NAME) ?: "群聊"
        if (!provider.owns(groupId)) {
            setContent { GroupInfoScreen(groupId, groupName, onBackClick = { finish() }) }
            return
        }

        val account = groupId.substringBeforeLast(':')
        val chat = groupId.substringAfterLast(':').toLongOrNull()
        if (chat == null || account == "oldchat") {
            finish()
            return
        }
        val access = provider.access(groupId)
        setContent {
            YhchatCanaryTheme {
                OldGroupDetailsScreen(
                    access = access,
                    chat = chat,
                    groupName = groupName,
                    onClose = { finish() },
                    onUser = { id -> if (id > 0) UserDetailActivity.startProvider(this, account, id) },
                    onLeave = {
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_GROUP_ID, groupId))
                        finish()
                    }
                )
            }
        }
    }
}
