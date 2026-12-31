package com.yhchat.canary.data.endpoint.translation.models

import com.yhchat.canary.data.core.network.TranslationTransport
import com.yhchat.canary.data.translation.TranslationFailure
import com.yhchat.canary.data.translation.objects
import com.yhchat.canary.data.translation.string

/** OpenAI and Anthropic both return data[].id; auth is selected by the transport. */
internal suspend fun TranslationTransport.listModels(): List<String> {
    val ids = linkedSetOf<String>()
    val cursors = mutableSetOf<String>()
    var afterId: String? = null
    // Anthropic paginates. Only use the opaque cursor, never a server-supplied URL.
    while (cursors.size < 20) {
        val page = request("models", afterId = afterId)
        page.objects("data").mapNotNull { it.string("id")?.trim() }
            .filterTo(ids) { it.isNotEmpty() && it.none(Char::isISOControl) }
        if (page.get("has_more")?.takeIf { it.isJsonPrimitive }?.asBoolean != true) break
        val next = page.string("last_id")?.takeIf { it.isNotBlank() && it.length <= 512 } ?: break
        checkOutput(next)
        if (!cursors.add(next)) break
        afterId = next
    }
    if (ids.isEmpty()) throw TranslationFailure("未获取到可用模型，请手动填写模型 ID")
    ids.forEach { checkOutput(it) }
    return ids.toList()
}
