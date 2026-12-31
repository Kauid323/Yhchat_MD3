package com.yhchat.canary.data.local

import android.content.Context
import com.yhchat.canary.data.core.session.SessionOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * 聊天草稿存储
 * 用于保存用户在聊天输入框中未发送的内容，按用户账号隔离
 */
class DraftStore @Inject constructor(
    @ApplicationContext context: Context,
    private val owner: SessionOwner
) {
    private val prefs = context.getSharedPreferences(
        "chat_draft_prefs",
        Context.MODE_PRIVATE
    )
    
    /**
     * 保存草稿
     * @param chatId 会话ID
     * @param chatType 会话类型
     * @param content 草稿内容
     */
    fun saveDraft(chatId: String, chatType: Int, content: String) {
        val key = getKey(chatId, chatType) ?: return
        val pending = pendingKey(chatId) ?: return
        val editor = prefs.edit().remove(pending)
        if (content.isNotEmpty()) {
            editor.putString(key, content).apply()
        } else {
            editor.remove(key).apply()
        }
    }

    // MsgInput contains no chat type. Do not borrow the foreground conversation's type.
    // An empty remote input is an explicit clear, not a missing update.
    fun saveRemoteDraft(chatId: String, content: String) {
        val pending = pendingKey(chatId) ?: return
        prefs.edit().putString(pending, content).apply()
    }

    private fun pendingKey(chatId: String) = owner.currentUserId()?.let { "remote_${it.length}:${it}:$chatId" }
    
    /**
     * 获取草稿
     * @param chatId 会话ID
     * @param chatType 会话类型
     * @return 草稿内容，如果没有则返回 null
     */
    fun getDraft(chatId: String, chatType: Int): String? {
        val key = getKey(chatId, chatType) ?: return null
        val pending = pendingKey(chatId) ?: return null
        prefs.getString(pending, null)?.let { return it }
        return prefs.getString(key, null)
    }
    
    /**
     * 清除草稿
     */
    fun clearDraft(chatId: String, chatType: Int) {
        saveDraft(chatId, chatType, "")
    }
    
    /**
     * 生成唯一的key（附带用户ID实现隔离）
     */
    private fun getKey(chatId: String, chatType: Int): String? {
        // Never let a delayed save from an old chat write to the newly active account.
        val userId = owner.currentUserId() ?: return null
        return "${userId}_${chatType}_${chatId}"
    }
}
