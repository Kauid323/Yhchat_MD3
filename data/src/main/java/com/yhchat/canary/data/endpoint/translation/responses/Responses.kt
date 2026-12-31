package com.yhchat.canary.data.endpoint.translation.responses

import com.yhchat.canary.data.core.network.TranslationTransport
import com.yhchat.canary.data.translation.objects
import com.yhchat.canary.data.translation.string
import com.yhchat.canary.data.translation.textBlocks

internal suspend fun TranslationTransport.responses(instructions: String, text: String): String {
    val response = request("responses", mapOf(
        "instructions" to instructions, "input" to text, "store" to false
    ))
    if (response.string("status")?.let { it != "completed" } == true) return ""
    return response.string("output_text")?.takeIf { it.isNotBlank() }
        ?: response.objects("output").filter { it.string("type") == "message" }
            .joinToString("") { it.textBlocks("output_text") }
}
