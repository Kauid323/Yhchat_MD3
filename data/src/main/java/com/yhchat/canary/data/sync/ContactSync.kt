package com.yhchat.canary.data.sync

import android.content.Context
import com.yhchat.canary.data.endpoint.friend.ApplyFriend
import com.yhchat.canary.data.endpoint.friend.DeleteFriend
import com.yhchat.canary.data.endpoint.friend.HandleFriendRequest
import com.yhchat.canary.data.endpoint.friend.ListAddressBook
import com.yhchat.canary.data.endpoint.friend.ListFriendRequests
import com.yhchat.canary.data.endpoint.group.HandleGroupInvite
import com.yhchat.canary.data.local.SecureTokenStorage
import com.yhchat.canary.data.model.FriendRequestPage
import com.yhchat.canary.data.model.FriendRequestRecord
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject

class ContactSync @Inject constructor(
    @ApplicationContext context: Context,
    private val listAddressBook: ListAddressBook,
    private val listRequests: ListFriendRequests,
    private val handleFriend: HandleFriendRequest,
    private val handleInvite: HandleGroupInvite,
    private val deleteFriend: DeleteFriend,
    private val conversations: ConversationSync,
    private val applyFriend: ApplyFriend
) {
    private val storage = SecureTokenStorage.getInstance(context)

    // One unscoped coordinator per screen. Bind its snapshots and decisions to the same account.
    private val ownerId = storage.getUserId()

    suspend fun directory() = listAddressBook(ownerId.orEmpty())

    suspend fun invitableBots() = listAddressBook(ownerId.orEmpty(), forGroupInvite = true).map { it.bots }

    suspend fun add(chatId: String, chatType: Int, remark: String): Result<Unit> =
        applyFriend(chatId, chatType, remark, ownerId.orEmpty())

    suspend fun delete(chatId: String, chatType: Int): Result<Unit> =
        deleteFriend(chatId, chatType, ownerId.orEmpty())

    suspend fun cachedNoNotify(chatId: String, chatType: Int): Boolean {
        val id = ownerId?.takeIf { it.isNotBlank() && it == storage.getUserId() } ?: return false
        return conversations.cachedNoNotify(id, chatId, chatType) && id == storage.getUserId()
    }

    suspend fun setNoNotify(chatId: String, enabled: Boolean): Result<Unit> =
        conversations.setNoNotify(ownerId.orEmpty(), chatId, enabled)

    suspend fun requests(): Result<FriendRequestPage> = listRequests(ownerId.orEmpty())

    suspend fun respond(item: FriendRequestRecord, agree: Int): Result<Unit> =
        if (item.usesGroupAgreeInvite) handleInvite(item.requestId, agree, ownerId.orEmpty())
        else handleFriend(item.requestId, agree, ownerId.orEmpty())

    enum class Outcome { ALREADY_ADDED, SENT }

    suspend fun applyIfMissing(
        chatId: String,
        chatType: Int,
        remark: String = "",
        expectedUserId: String? = null,
        onApplying: () -> Unit = {}
    ): Result<Outcome> = try {
        val session = storage.session(expectedUserId ?: ownerId.orEmpty())
        val contacts = listAddressBook(session.userId).getOrThrow()
        currentCoroutineContext().ensureActive()
        check(storage.isCurrent(session)) { "当前账号已切换" }
        val present = contacts.contains(chatId, chatType)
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
