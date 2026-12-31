package com.yhchat.canary.ui.coin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.MyTaskInfo
import com.yhchat.canary.data.endpoint.coin.task.GetMyTaskInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class CoinDetailViewModel @Inject constructor(
    private val getMyTaskInfo: GetMyTaskInfo
) : ViewModel() {

    private val _uiState = MutableStateFlow(CoinDetailUiState())
    val uiState: StateFlow<CoinDetailUiState> = _uiState.asStateFlow()

    fun loadTaskInfo() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)

            getMyTaskInfo().fold(
                onSuccess = { taskInfo ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        taskInfo = taskInfo
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = error.message
                    )
                }
            )
        }
    }
}

data class CoinDetailUiState(
    val isLoading: Boolean = false,
    val taskInfo: MyTaskInfo? = null,
    val error: String? = null
)
