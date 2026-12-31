package com.yhchat.canary.data.endpoint.translation.messages

import com.yhchat.canary.data.core.network.TranslationTransport
import com.yhchat.canary.data.translation.string
import com.yhchat.canary.data.translation.textBlocks

internal suspend fun TranslationTransport.messages(instructions: String, text: String): String {
    val response = request("messages", mapOf(
        "system" to instructions,
        "max_tokens" to 4096,
        "messages" to listOf(mapOf("role" to "user", "content" to text))
    ))
    if (response.string("stop_reason") in listOf("max_tokens", "refusal")) return ""
    return response.textBlocks("text")
}
