package com.yhchat.canary.data.di

import android.content.Context
import com.yhchat.canary.data.endpoint.conversation.ListConversations
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Bridge for legacy components not constructed by Hilt. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface EndpointAccess {
    fun listConversations(): ListConversations

    companion object {
        fun from(context: Context): EndpointAccess =
            EntryPointAccessors.fromApplication(context.applicationContext, EndpointAccess::class.java)
    }
}
