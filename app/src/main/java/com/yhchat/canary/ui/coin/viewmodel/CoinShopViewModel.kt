package com.yhchat.canary.ui.coin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.model.Product
import com.yhchat.canary.data.endpoint.coin.shop.ListProducts
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class CoinShopViewModel @Inject constructor(
    private val listProducts: ListProducts
) : ViewModel() {

    private val _uiState = MutableStateFlow(CoinShopUiState())
    val uiState: StateFlow<CoinShopUiState> = _uiState.asStateFlow()

    fun loadProducts() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)

            listProducts().fold(
                onSuccess = { productData ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        products = productData.list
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

data class CoinShopUiState(
    val isLoading: Boolean = false,
    val products: List<Product> = emptyList(),
    val error: String? = null
)
