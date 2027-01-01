package com.yhchat.canary.ui.settings

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.translation.TranslationClient
import com.yhchat.canary.data.translation.TranslationConfig
import com.yhchat.canary.data.translation.TranslationProtocol
import com.yhchat.canary.data.translation.TranslationProvider
import com.yhchat.canary.data.translation.TranslationStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

// 草稿只存在于当前 ViewModel 中，不把新密钥存入配置、Bundle 或 SavedStateHandle。
internal class TranslationProviderDraft(original: TranslationProvider?) {
    private val initial = original ?: TranslationProvider(
        id = UUID.randomUUID().toString(), name = "", baseUrl = "",
        protocol = TranslationProtocol.CHAT_COMPLETIONS
    )
    val isNew = original == null
    var provider by mutableStateOf(initial)
    var keyState by mutableStateOf(TextFieldState())
        private set
    val newKey get() = keyState.text.toString()
    var clearKey by mutableStateOf(false)
    var manualModel by mutableStateOf("")
    var fetching by mutableStateOf(false)
    private val addressChanged get() = provider.baseUrl.trim() != initial.baseUrl.trim()
    val needsKeyDecision get() = initial.hasApiKey && addressChanged && !clearKey && newKey.isBlank()
    val canFetch get() = provider.baseUrl.isNotBlank() && !needsKeyDecision
    val canSave get() = canFetch && provider.name.isNotBlank() && provider.model.isNotBlank() && manualModel.isBlank()

    fun changeAddress(value: String) {
        // 即使是刚填的密钥也不能跟随地址发往其他服务。
        if (value.trim() != provider.baseUrl.trim()) keyState = TextFieldState()
        provider = provider.copy(baseUrl = value)
    }

    fun keyUpdate(): String? = when {
        newKey.isNotBlank() -> newKey.trim()
        addressChanged || clearKey -> ""
        else -> null
    }

    fun snapshot() = provider.copy(name = provider.name.trim(), baseUrl = provider.baseUrl.trim())

    fun addModels(ids: List<String>, selectFirst: Boolean = false) {
        val incoming = ids.map { it.trim() }.filter { it.isNotEmpty() }
        if (incoming.isEmpty()) return
        val models = if (selectFirst) incoming + provider.models else provider.models + incoming
        provider = provider.copy(
            models = models.distinct(),
            model = if (selectFirst || provider.model.isBlank()) incoming.first() else provider.model
        )
        if (selectFirst) manualModel = ""
    }
}

@HiltViewModel
class TranslationSettingsViewModel @Inject constructor(
    private val store: TranslationStore,
    private val client: TranslationClient
) : ViewModel() {
    var config by mutableStateOf<TranslationConfig?>(null)
        private set
    internal var draft by mutableStateOf<TranslationProviderDraft?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    private var fetchJob: Job? = null

    init { load() }

    fun load() = applyConfig { store.load() }

    private fun applyConfig(operation: suspend () -> Result<TranslationConfig>) {
        if (busy || draft?.fetching == true) return
        busy = true
        error = null
        viewModelScope.launch {
            operation().onSuccess {
                config = it
                draft = null
            }.onFailure { error = it.message ?: "无法读写翻译设置" }
            busy = false
        }
    }

    fun setLanguage(value: String) {
        val current = config ?: return
        if (value.isNotBlank()) applyConfig { store.save(current.copy(targetLanguage = value.trim())) }
    }

    fun updateProviders(change: MutableList<TranslationProvider>.() -> Unit) {
        val current = config ?: return
        if (busy || draft != null) return
        val providers = current.providers.toMutableList().apply(change)
        applyConfig { store.save(current.copy(providers = providers)) }
    }

    fun edit(provider: TranslationProvider? = null) {
        if (!busy) draft = TranslationProviderDraft(provider)
    }

    fun cancelEdit() {
        if (busy) return
        fetchJob?.cancel()
        draft = null
        error = null
    }

    fun fetchModels() {
        val active = draft ?: return
        if (busy || active.fetching || !active.canFetch) return
        active.fetching = true
        fetchJob = viewModelScope.launch {
            val result = client.listModels(active.snapshot(), active.keyUpdate())
            if (draft !== active) return@launch
            active.fetching = false
            result.onSuccess { ids ->
                if (ids.none { it.isNotBlank() }) error = "未获取到模型，请手动添加模型 ID"
                else active.addModels(ids)
            }.onFailure { error = it.message ?: "获取模型失败，可手动添加模型 ID" }
        }
    }

    fun saveDraft() {
        val current = config ?: return
        val active = draft ?: return
        if (!active.canSave) return
        val provider = active.snapshot()
        val providers = if (active.isNew) current.providers + provider else current.providers.map {
            if (it.id == provider.id) provider else it
        }
        applyConfig { store.save(current.copy(providers = providers), provider.id, active.keyUpdate()) }
    }
}
