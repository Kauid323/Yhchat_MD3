package com.yhchat.canary.data.di

import android.content.Context
import com.yhchat.canary.data.endpoint.conversation.ListConversations
import com.yhchat.canary.data.endpoint.group.FindGroupByKeyword
import com.yhchat.canary.data.endpoint.group.GetGroupInfo
import com.yhchat.canary.data.endpoint.group.ListGroupMembers
import com.yhchat.canary.data.endpoint.share.CreateShare
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Bridge for legacy components not constructed by Hilt. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface EndpointAccess {
    fun listConversations(): ListConversations
    fun findGroupByKeyword(): FindGroupByKeyword
    fun getGroupInfo(): GetGroupInfo
    fun listGroupMembers(): ListGroupMembers
    fun createShare(): CreateShare

    companion object {
        fun from(context: Context): EndpointAccess =
            EntryPointAccessors.fromApplication(context.applicationContext, EndpointAccess::class.java)
    }
}
