package com.yhchat.canary.data.endpoint.translation.chat

import com.yhchat.canary.data.core.network.TranslationTransport
import com.yhchat.canary.data.translation.objects
import com.yhchat.canary.data.translation.string
import com.yhchat.canary.data.translation.textBlocks

internal suspend fun TranslationTransport.chatCompletions(instructions: String, text: String): String {
    val response = request("chat/completions", mapOf(
        "messages" to listOf(
            mapOf("role" to "system", "content" to instructions),
            mapOf("role" to "user", "content" to text)
        )
    ))
    val choice = response.objects("choices").firstOrNull() ?: return ""
    if (choice.string("finish_reason") in listOf("length", "content_filter")) return ""
    val message = choice.getAsJsonObject("message") ?: return ""
    return message.string("content") ?: message.textBlocks("text")
}
