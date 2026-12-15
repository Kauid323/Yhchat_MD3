package com.yhchat.canary.ui.group

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yhchat.canary.ui.base.BaseActivity
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class GroupInfoActivity : BaseActivity() {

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
        setContent {
            GroupInfoScreen(groupId, groupName, onBackClick = { finish() })
        }
    }
}
