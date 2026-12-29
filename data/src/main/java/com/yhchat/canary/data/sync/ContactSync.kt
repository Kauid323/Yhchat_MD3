package com.yhchat.canary.data.sync

import android.content.Context
import com.yhchat.canary.data.endpoint.friend.ApplyFriend
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.repository.FriendRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject

class ContactSync @Inject constructor(
    @ApplicationContext context: Context,
    private val friends: FriendRepository,
    private val applyFriend: ApplyFriend
) {
    private val storage = SecureTokenStorage.getInstance(context)

    enum class Outcome { ALREADY_ADDED, SENT }

    suspend fun applyIfMissing(
        chatId: String,
        chatType: Int,
        remark: String = "",
        expectedUserId: String? = null,
        onApplying: () -> Unit = {}
    ): Result<Outcome> = try {
        val session = storage.session(expectedUserId)
        val contacts = friends.getAddressBookList().getOrThrow()
        currentCoroutineContext().ensureActive()
        check(storage.isCurrent(session)) { "当前账号已切换" }
        val present = contacts.dataList.any { section ->
            // The legacy address book encodes type on the section, not the individual row.
            val type = when (section.listName) {
                "用户", "好友" -> 1
                "我加入的群聊", "群聊" -> 2
                "机器人" -> 3
                else -> null
            }
            (type == null || type == chatType) && section.dataList.any { it.chatId == chatId }
        }
        if (present) {
            Result.success(Outcome.ALREADY_ADDED)
        } else {
            onApplying()
            applyFriend(chatId, chatType, remark, session.userId).map { Outcome.SENT }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}
