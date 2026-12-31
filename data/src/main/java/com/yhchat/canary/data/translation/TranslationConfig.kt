package com.yhchat.canary.data.translation

/** Protocol is independent of the provider's display name. */
enum class TranslationProtocol { CHAT_COMPLETIONS, RESPONSES, ANTHROPIC }

data class TranslationProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val protocol: TranslationProtocol,
    val models: List<String> = emptyList(),
    val model: String = "",
    val enabled: Boolean = true,
    val hasApiKey: Boolean = false
) {
    override fun toString() = "TranslationProvider(protocol=$protocol, enabled=$enabled)"
}

data class TranslationConfig(
    val providers: List<TranslationProvider> = emptyList(),
    val targetLanguage: String = "简体中文"
)

data class TranslationResult(val text: String, val providerName: String, val model: String) {
    override fun toString() = "TranslationResult(redacted)"
}
