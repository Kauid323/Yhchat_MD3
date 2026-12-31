package com.yhchat.canary.data.store

import android.content.Context
import androidx.room.withTransaction
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.local.AppDatabase
import com.yhchat.canary.data.local.SHARE_TARGET_SCOPE_CHAT
import com.yhchat.canary.data.local.SHARE_TARGET_SCOPE_GLOBAL
import com.yhchat.canary.data.local.ShareTargetPreference
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** A manager page or share action belongs to the login that created it. */
class ExternalShareStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val owner: SessionOwner
) {
    // Used only in the private chooser callback. A later login must not inherit its selection.
    val chooserScope: String? get() = owner.currentUserId()?.let { "${owner.version}:$it" }

    private fun database(): AppDatabase {
        val id = checkNotNull(owner.currentUserId()) { "当前账号已切换，请重新打开页面" }
        return AppDatabase.getDatabase(context, id)
    }

    fun observe(): Flow<List<ShareTargetPreference>> = flow {
        emitAll(database().shareTargetPreferenceDao().getAll().map { rows ->
            if (owner.currentUserId() == null) emptyList() else rows
        })
    }

    suspend fun preferredPackage(chatId: String?): String? {
        val db = database()
        return db.withTransaction {
            val dao = db.shareTargetPreferenceDao()
            val chat = chatId?.takeIf { it.isNotBlank() }?.let { dao.getForChat(it) }
            (chat ?: dao.getGlobal())?.packageName
        }?.takeIf { owner.currentUserId() != null && it != context.packageName }
    }

    suspend fun save(chatId: String?, packageName: String, label: String) {
        require(packageName.isNotBlank() && packageName != context.packageName)
        val chat = chatId?.takeIf { it.isNotBlank() }
        val target = ShareTargetPreference(
            id = if (chat == null) "global" else "chat:$chat",
            scope = if (chat == null) SHARE_TARGET_SCOPE_GLOBAL else SHARE_TARGET_SCOPE_CHAT,
            chatId = chat,
            packageName = packageName,
            label = label.ifBlank { packageName }
        )
        database().shareTargetPreferenceDao().upsert(target)
    }

    suspend fun delete(id: String) = database().shareTargetPreferenceDao().deleteById(id)
}
