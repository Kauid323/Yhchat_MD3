package com.yhchat.canary.data.di

import android.content.Context
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.bot.GetBotInfo
import com.yhchat.canary.data.endpoint.community.posts.GetPostDetail
import com.yhchat.canary.data.endpoint.conversation.ListConversations
import com.yhchat.canary.data.endpoint.friend.ApplyFriend
import com.yhchat.canary.data.endpoint.group.GetGroupInfo
import com.yhchat.canary.data.endpoint.bot.GetBotGroupPermission
import com.yhchat.canary.data.endpoint.bot.EditBotGroupPermission
import com.yhchat.canary.data.endpoint.group.InviteToGroup
import com.yhchat.canary.data.endpoint.group.ListGroupMembers
import com.yhchat.canary.data.endpoint.group.ListGroupBots
import com.yhchat.canary.data.endpoint.group.RemoveGroupBot
import com.yhchat.canary.data.endpoint.msg.ListMessages
import com.yhchat.canary.data.endpoint.msg.RecallMessage
import com.yhchat.canary.data.endpoint.msg.SendMessage
import com.yhchat.canary.data.endpoint.share.CreateShare
import com.yhchat.canary.data.endpoint.sticker.GetStickerPackDetail
import com.yhchat.canary.data.endpoint.expression.CreateExpression
import com.yhchat.canary.data.endpoint.user.GetUserDetail
import com.yhchat.canary.data.store.DeviceStore
import com.yhchat.canary.data.sync.ContactSync
import com.yhchat.canary.data.sync.AccountSync
import com.yhchat.canary.data.sync.ProfileSync
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Bridge for legacy components not constructed by Hilt. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface EndpointAccess {
    fun getBotInfo(): GetBotInfo
    fun getPostDetail(): GetPostDetail
    fun sessionOwner(): SessionOwner
    fun deviceStore(): DeviceStore
    fun listMessages(): ListMessages
    fun recallMessage(): RecallMessage
    fun sendMessage(): SendMessage
    fun accountSync(): AccountSync
    fun listConversations(): ListConversations
    fun applyFriend(): ApplyFriend
    fun contactSync(): ContactSync
    fun profileSync(): ProfileSync
    fun getGroupInfo(): GetGroupInfo
    fun getUserDetail(): GetUserDetail
    fun listGroupMembers(): ListGroupMembers
    fun listGroupBots(): ListGroupBots
    fun inviteToGroup(): InviteToGroup
    fun removeGroupBot(): RemoveGroupBot
    fun getBotGroupPermission(): GetBotGroupPermission
    fun editBotGroupPermission(): EditBotGroupPermission
    fun createShare(): CreateShare
    fun getStickerPackDetail(): GetStickerPackDetail
    fun createExpression(): CreateExpression

    companion object {
        fun from(context: Context): EndpointAccess =
            EntryPointAccessors.fromApplication(context.applicationContext, EndpointAccess::class.java)
    }
}
