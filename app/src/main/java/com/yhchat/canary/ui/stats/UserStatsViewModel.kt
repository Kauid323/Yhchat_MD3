package com.yhchat.canary.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.user.invite.GetUserStats
import com.yhchat.canary.data.model.UserStatsData
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 用户统计ViewModel
 */
@HiltViewModel
class UserStatsViewModel @Inject constructor(
    private val getUserStats: GetUserStats
) : ViewModel() {

    private val _uiState = MutableStateFlow(UserStatsUiState())
    val uiState: StateFlow<UserStatsUiState> = _uiState.asStateFlow()

    /**
     * 加载用户统计数据
     */
    fun loadUserStats() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            getUserStats().fold(
                onSuccess = { stats ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        userStats = stats,
                        error = null
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = error.message ?: "加载失败"
                    )
                }
            )
        }
    }
}

/**
 * 用户统计UI状态
 */
data class UserStatsUiState(
    val isLoading: Boolean = false,
    val userStats: UserStatsData? = null,
    val error: String? = null
)
