package com.yhchat.canary.ui.social

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.messaging.ChatProvider
import com.yhchat.canary.ui.contacts.Contact
import com.yhchat.oldchat.api.Moment
import com.yhchat.oldchat.api.MomentComment
import com.yhchat.oldchat.api.SocialProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class SocialState(
    val profile: SocialProfile? = null,
    val posts: List<Moment> = emptyList(),
    val friendsOnly: Boolean = true,
    val more: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val submitted: Int = 0,
    val directChat: String? = null
)

@HiltViewModel
class SocialViewModel @Inject constructor(private val provider: ChatProvider) : ViewModel() {
    private val mutable = MutableStateFlow(SocialState())
    internal val state = mutable.asStateFlow()
    fun detailAccess(user: String) = provider.access(user)
    val account = provider.account
    private lateinit var owner: String
    private var target: Long? = null

    fun open(user: String, peer: Long?) {
        owner = user
        target = peer
        refresh()
    }

    private fun runAction(action: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                provider.restore()
                check(account.value == owner) { "旧聊账号已切换" }
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.value = mutable.value.copy(error = e.message ?: "请求失败，请稍后重试")
            } finally {
                mutable.value = mutable.value.copy(busy = false)
            }
        }
    }

    fun refresh(friendsOnly: Boolean = mutable.value.friendsOnly) = runAction {
        target?.let { mutable.value = mutable.value.copy(profile = provider.profile(owner, it)) }
        loadPage(null, friendsOnly)
    }

    fun loadMore() = runAction {
        loadPage(mutable.value.posts.lastOrNull()?.id, mutable.value.friendsOnly)
    }

    private suspend fun loadPage(before: Long?, friendsOnly: Boolean) {
        val page = provider.moments(owner, target, before, friendsOnly)
        val rows = if (before == null) page else (mutable.value.posts + page).distinctBy { it.id }
        mutable.value = mutable.value.copy(posts = rows, more = page.size >= 20, friendsOnly = friendsOnly)
    }

    private fun submitted() {
        mutable.value = mutable.value.copy(submitted = mutable.value.submitted + 1)
    }

    fun startChat(profile: SocialProfile) = runAction {
        val peer = Contact("$owner:peer:${profile.id}", profile.name, profile.avatar)
        mutable.value = mutable.value.copy(directChat = provider.resolveChat(owner, peer))
    }

    fun chatOpened() { mutable.value = mutable.value.copy(directChat = null) }
    fun clearError() { mutable.value = mutable.value.copy(error = null) }

    fun post(body: String, photos: List<Uri>, visibility: Int) = runAction {
        provider.post(owner, body, photos, visibility)
        submitted()
        loadPage(null, mutable.value.friendsOnly)
    }

    private fun replace(row: Moment) {
        mutable.value = mutable.value.copy(posts = mutable.value.posts.map { if (it.id == row.id) row else it })
    }

    fun like(row: Moment) = runAction { replace(provider.like(owner, row)) }

    fun comment(row: Moment, body: String, reply: MomentComment?) = runAction {
        provider.comment(owner, row.id, body, reply?.userId)
        val comment = MomentComment(owner.substringAfter(':').toLong(), "我", reply?.name.orEmpty(), body.trim())
        replace(row.copy(comments = row.comments + comment, commentCount = row.commentCount + 1))
        submitted()
    }

    fun remove(row: Moment) = runAction {
        provider.removeMoment(owner, row)
        mutable.value = mutable.value.copy(posts = mutable.value.posts.filterNot { it.id == row.id })
        submitted()
    }
}
