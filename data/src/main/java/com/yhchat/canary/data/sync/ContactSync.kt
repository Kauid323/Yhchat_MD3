package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.friend.ApplyFriend
import com.yhchat.canary.data.endpoint.friend.DeleteFriend
import com.yhchat.canary.data.endpoint.friend.HandleFriendRequest
import com.yhchat.canary.data.endpoint.friend.ListAddressBook
import com.yhchat.canary.data.endpoint.friend.ListFriendRequests
import com.yhchat.canary.data.endpoint.group.HandleGroupInvite
import com.yhchat.canary.data.model.FriendRequestPage
import com.yhchat.canary.data.model.FriendRequestRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject

class ContactSync @Inject constructor(
    private val owner: SessionOwner,
    private val listAddressBook: ListAddressBook,
    private val listRequests: ListFriendRequests,
    private val handleFriend: HandleFriendRequest,
    private val handleInvite: HandleGroupInvite,
    private val deleteFriend: DeleteFriend,
    private val conversations: ConversationSync,
    private val applyFriend: ApplyFriend
) {
    suspend fun directory() = listAddressBook(owner)

    suspend fun invitableBots() = listAddressBook(owner, forGroupInvite = true).map { it.bots }

    suspend fun add(chatId: String, chatType: Int, remark: String): Result<Unit> =
        applyFriend(chatId, chatType, remark, owner.currentUserId().orEmpty())

    suspend fun delete(chatId: String, chatType: Int): Result<Unit> =
        deleteFriend(chatId, chatType, owner)

    suspend fun cachedNoNotify(chatId: String, chatType: Int): Boolean {
        val id = owner.currentUserId() ?: return false
        return conversations.cachedNoNotify(id, chatId, chatType) && id == owner.currentUserId()
    }

    suspend fun setNoNotify(chatId: String, enabled: Boolean): Result<Unit> =
        conversations.setNoNotify(owner, chatId, enabled)

    suspend fun requests(): Result<FriendRequestPage> = listRequests(owner)

    suspend fun respond(item: FriendRequestRecord, agree: Int): Result<Unit> =
        if (item.usesGroupAgreeInvite) handleInvite(item.requestId, agree, owner)
        else handleFriend(item.requestId, agree, owner)

    enum class Outcome { ALREADY_ADDED, SENT }

    suspend fun applyIfMissing(
        chatId: String,
        chatType: Int,
        remark: String = "",
        expectedUserId: String? = null,
        onApplying: () -> Unit = {}
    ): Result<Outcome> = try {
        val id = checkNotNull(owner.currentUserId()) { "当前账号已切换" }
        check(expectedUserId == null || expectedUserId == id) { "当前账号已切换" }
        val contacts = listAddressBook(owner).getOrThrow()
        currentCoroutineContext().ensureActive()
        check(owner.currentUserId() == id) { "当前账号已切换" }
        val present = contacts.contains(chatId, chatType)
        if (present) {
            Result.success(Outcome.ALREADY_ADDED)
        } else {
            onApplying()
            applyFriend(chatId, chatType, remark, id).map { Outcome.SENT }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}
