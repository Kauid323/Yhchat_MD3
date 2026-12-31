package com.yhchat.canary.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.bot.GetStoreBotDetail
import com.yhchat.canary.data.endpoint.bot.ListBotBanners
import com.yhchat.canary.data.endpoint.bot.ListNewBots
import com.yhchat.canary.data.model.BotBanner
import com.yhchat.canary.data.model.BotDetailData
import com.yhchat.canary.data.model.BotNewItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BotStoreState(
    val bots: List<BotNewItem> = emptyList(),
    val banners: List<BotBanner> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null
)

@HiltViewModel
class BotStoreViewModel @Inject constructor(
    listBots: ListNewBots,
    listBanners: ListBotBanners
) : ViewModel() {
    private val state = MutableStateFlow(BotStoreState())
    val uiState = state.asStateFlow()

    init {
        // Banners are optional and must not block the list.
        viewModelScope.launch {
            listBanners().onSuccess { banners -> state.update { it.copy(banners = banners) } }
        }
        viewModelScope.launch {
            val result = listBots()
            state.update {
                it.copy(
                    bots = result.getOrNull().orEmpty().distinctBy { bot -> bot.chatId },
                    loading = false,
                    error = result.exceptionOrNull()?.let { failure -> failure.message ?: "加载失败" }
                )
            }
        }
    }
}

data class StoreBotState(val data: BotDetailData? = null, val loading: Boolean = true, val error: String? = null)

@HiltViewModel
class StoreBotViewModel @Inject constructor(private val getDetail: GetStoreBotDetail) : ViewModel() {
    private val state = MutableStateFlow(StoreBotState())
    val uiState = state.asStateFlow()
    private var started = false

    fun load(botId: String) {
        if (started) return
        started = true
        viewModelScope.launch {
            state.value = getDetail(botId).fold(
                onSuccess = { StoreBotState(data = it, loading = false) },
                onFailure = { StoreBotState(loading = false, error = it.message ?: "加载失败") }
            )
        }
    }
}
