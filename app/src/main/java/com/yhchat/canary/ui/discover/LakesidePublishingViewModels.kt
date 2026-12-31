package com.yhchat.canary.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.lakeside.ListMyLakesideCards
import com.yhchat.canary.data.endpoint.lakeside.PublishLakesideCard
import com.yhchat.canary.data.model.LakesideCard
import com.yhchat.canary.data.model.LakesideChoice
import com.yhchat.canary.data.model.LakesidePublishContent
import com.yhchat.canary.data.model.LakesidePublishRequest
import com.yhchat.canary.data.sync.LakesideSourceSync
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class LakesideMineState(
    val cards: List<LakesideCard> = emptyList(),
    val page: Int = 0,
    val more: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
internal class LakesideMineViewModel @Inject constructor(private val listMine: ListMyLakesideCards) : ViewModel() {
    private val state = MutableStateFlow(LakesideMineState())
    val uiState = state.asStateFlow()

    init { refresh() }

    fun refresh() = load(1)
    fun more() {
        if (state.value.more) load(state.value.page + 1)
    }

    private fun load(page: Int) {
        val before = state.value
        if (before.loading) return
        state.value = before.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val result = listMine(page).getOrThrow()
                val existing = if (page == 1) emptyList() else before.cards
                val cards = (existing + result.list.orEmpty()).filter { it.id.isNotBlank() }.distinctBy { it.id }
                state.value = LakesideMineState(cards, page, result.hasMore && cards.size > existing.size)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                state.value = before.copy(error = e.message ?: "我的发布加载失败")
            }
        }
    }
}

internal data class LakesideForm(
    val type: Int = 1,
    val origins: Map<Int, LakesideChoice> = emptyMap(),
    val caption: String = "",
    val coverMode: Int = 1,
    val name: String = "",
    val introduction: String = "",
    val description: String = "",
    val url: String = "",
    val purpose: Int = 1,
    val icon: String = "",
    val banner: String = "",
    val screenshots: String = "",
    val links: Map<Int, LakesideChoice> = emptyMap()
) {
    private fun webAddress(text: String, field: String): String {
        val address = text.trim()
        if (address.isEmpty()) return address
        val uri = runCatching { URI(address) }.getOrNull()
        require(uri != null && uri.scheme?.lowercase() in listOf("http", "https") && !uri.host.isNullOrBlank()) {
            "$field 请填写完整的 HTTP 或 HTTPS 地址"
        }
        return address
    }

    fun request(): LakesidePublishRequest {
        if (type != 4) {
            val source = requireNotNull(origins[type]) { "请先选择要分享的${lakesideTypeLabel(type)}" }
            return LakesidePublishRequest(
                type = type, sourceId = source.id,
                content = LakesidePublishContent(caption = caption.trim(), coverMode = coverMode)
            )
        }
        require(name.isNotBlank()) { "请填写产品名称" }
        require(introduction.isNotBlank()) { "请填写一句话介绍" }
        val boardId = links[2]?.let { requireNotNull(it.id.toLongOrNull()) { "请重新选择关联社区" } }
        return LakesidePublishRequest(
            type = 4,
            content = LakesidePublishContent(
                name = name.trim(), introduction = introduction.trim(), description = description.trim(),
                url = webAddress(url, "产品链接"), intent = purpose,
                icon = webAddress(icon, "图标"), banner = webAddress(banner, "横幅"),
                screenshots = screenshots.lines().filter(String::isNotBlank).map { webAddress(it, "截图") }.distinct(),
                groupId = links[1]?.id, boardId = boardId
            )
        )
    }
}

internal data class LakesidePickerState(
    val type: Int,
    val choices: List<LakesideChoice> = emptyList(),
    val page: Int = 0,
    val more: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null
)

internal data class LakesideEditorState(
    val form: LakesideForm = LakesideForm(),
    val picker: LakesidePickerState? = null,
    val confirmation: LakesidePublishRequest? = null,
    val sending: Boolean = false,
    val error: String? = null,
    val uncertain: Boolean = false,
    val outcome: String? = null,
    val publishedId: String? = null
)

@HiltViewModel
internal class LakesidePublishViewModel @Inject constructor(
    private val sourceSync: LakesideSourceSync,
    private val publishCard: PublishLakesideCard
) : ViewModel() {
    private val state = MutableStateFlow(LakesideEditorState())
    val uiState = state.asStateFlow()
    private var pickerJob: Job? = null

    fun edit(form: LakesideForm) {
        if (!state.value.sending) state.update { it.copy(form = form, error = null, uncertain = false, confirmation = null) }
    }

    fun openPicker(type: Int) {
        if (state.value.sending) return
        pickerJob?.cancel()
        state.update { it.copy(picker = LakesidePickerState(type), error = null) }
        loadChoices()
    }

    fun loadChoices() {
        val before = state.value.picker ?: return
        if (before.loading || !before.more) return
        val loading = before.copy(loading = true, error = null)
        state.update { it.copy(picker = loading) }
        pickerJob = viewModelScope.launch {
            val result = try {
                val page = sourceSync.sources(before.type, before.page + 1)
                val merged = (before.choices + page.choices).distinctBy { it.id }
                before.copy(
                    choices = merged, page = before.page + 1, error = null,
                    more = page.hasMore && (page.choices.isEmpty() || merged.size > before.choices.size)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                before.copy(error = e.message ?: "无法加载可选内容")
            }
            state.update { if (it.picker === loading) it.copy(picker = result) else it }
        }
    }

    fun closePicker() {
        pickerJob?.cancel()
        state.update { it.copy(picker = null) }
    }

    fun choose(choice: LakesideChoice) {
        val type = state.value.picker?.type ?: return
        val form = state.value.form
        closePicker()
        val selected = type to choice
        edit(if (form.type == 4) form.copy(links = form.links + selected) else form.copy(origins = form.origins + selected))
    }

    fun review() {
        val current = state.value
        if (current.sending || current.outcome != null) return
        state.value = try {
            current.copy(confirmation = current.form.request(), error = null, uncertain = false)
        } catch (e: IllegalArgumentException) {
            current.copy(error = e.message ?: "请检查填写的内容")
        }
    }

    fun cancelReview() = state.update { it.copy(confirmation = null) }

    fun publish() {
        val request = state.value.confirmation ?: return
        state.update { it.copy(confirmation = null, sending = true) }
        viewModelScope.launch {
            try {
                val id = publishCard(request).getOrThrow()
                state.update { it.copy(
                    publishedId = id,
                    outcome = if (id == null) "已提交，请到「我发布的」核对结果" else "已发布到湖畔"
                ) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: PublishLakesideCard.Rejected) {
                state.update { it.copy(sending = false, error = e.message ?: "发布失败") }
            } catch (_: Exception) {
                // A lost response is not proof of failure. Never automatically replay a write.
                state.update { it.copy(sending = false, uncertain = true, error = "未能确认发布结果，请先到「我发布的」核对，避免重复发布。") }
            }
        }
    }
}
