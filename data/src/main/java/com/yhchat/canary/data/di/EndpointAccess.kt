package com.yhchat.canary.data.di

import android.content.Context
import com.yhchat.canary.data.endpoint.bot.SetBotStopped
import com.yhchat.canary.data.endpoint.conversation.ListConversations
import com.yhchat.canary.data.endpoint.friend.ApplyFriend
import com.yhchat.canary.data.endpoint.group.GetGroupInfo
import com.yhchat.canary.data.endpoint.group.ListGroupMembers
import com.yhchat.canary.data.endpoint.share.CreateShare
import com.yhchat.canary.data.endpoint.user.GetUserDetail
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
    fun accountSync(): AccountSync
    fun listConversations(): ListConversations
    fun applyFriend(): ApplyFriend
    fun contactSync(): ContactSync
    fun profileSync(): ProfileSync
    fun setBotStopped(): SetBotStopped
    fun getGroupInfo(): GetGroupInfo
    fun getUserDetail(): GetUserDetail
    fun listGroupMembers(): ListGroupMembers
    fun createShare(): CreateShare

    companion object {
        fun from(context: Context): EndpointAccess =
            EntryPointAccessors.fromApplication(context.applicationContext, EndpointAccess::class.java)
    }
}
