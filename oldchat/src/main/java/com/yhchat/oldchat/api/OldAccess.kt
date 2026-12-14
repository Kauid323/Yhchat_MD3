package com.yhchat.oldchat.api

import android.net.Uri

/** Bound to the account which opened the page. The host validates it before each IO operation. */
interface OldAccess {
    suspend fun <T> run(block: (OldChatApi, Session) -> T): T
    suspend fun upload(uri: Uri): String
}
