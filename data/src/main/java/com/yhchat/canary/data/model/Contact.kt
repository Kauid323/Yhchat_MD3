package com.yhchat.canary.data.model

/** A contact row shared by the app shell and the OldChat module. */
data class Contact(
    val chatId: String,
    val name: String,
    val avatarUrl: String,
    val permissionLevel: Int = 0,
    val noDisturb: Boolean = false,
    val chatType: Int = 1,
    val providerPeer: Long? = null
)
