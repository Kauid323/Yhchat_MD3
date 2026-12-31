package com.yhchat.canary.ui.expression

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.expression.CreateExpression
import com.yhchat.canary.data.endpoint.expression.DeleteExpression
import com.yhchat.canary.data.endpoint.expression.ListExpressions
import com.yhchat.canary.data.endpoint.expression.TopExpression
import com.yhchat.canary.data.model.Expression
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltViewModel
class ExpressionViewModel @Inject constructor(
    private val list: ListExpressions,
    private val create: CreateExpression,
    private val delete: DeleteExpression,
    private val top: TopExpression
) : ViewModel() {
    private val _uiState = MutableStateFlow(ExpressionUiState())
    val uiState = _uiState.asStateFlow()
    private val writes = Mutex()
    private var loading: Job? = null

    init {
        loadExpressions()
    }

    fun loadExpressions() {
        loading?.cancel()
        _uiState.update { it.copy(isLoading = true, error = null) }
        loading = viewModelScope.launch {
            val result = list()
            _uiState.update { state ->
                state.copy(
                    expressions = result.getOrElse { state.expressions },
                    isLoading = false,
                    error = result.exceptionOrNull()?.let { it.message ?: "表情加载失败" }
                )
            }
        }
    }

    fun addExpression(imageUrl: String) = write { create(imageUrl) }
    fun deleteExpression(expressionId: Long) = write { delete(expressionId) }
    fun topExpression(expressionId: Long) = write { top(expressionId) }

    private fun write(action: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            writes.withLock {
                action().fold(
                    onSuccess = { loadExpressions() },
                    onFailure = { error -> _uiState.update { it.copy(error = error.message ?: "操作失败") } }
                )
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}

data class ExpressionUiState(
    val expressions: List<Expression> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

