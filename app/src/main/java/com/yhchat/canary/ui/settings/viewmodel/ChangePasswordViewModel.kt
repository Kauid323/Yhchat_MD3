package com.yhchat.canary.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.user.GetCaptcha
import com.yhchat.canary.data.endpoint.user.ResetPassword
import com.yhchat.canary.data.endpoint.verification.GetEmailVerificationCode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChangePasswordUiState(
    val email: String = "",
    val captchaCode: String = "",
    val captchaId: String = "",
    val captchaImage: String? = null,
    val emailVerificationCode: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val showPassword: Boolean = false,
    val showConfirmPassword: Boolean = false,
    val isLoading: Boolean = false,
    val message: String? = null,
    val success: Boolean = false
)

@HiltViewModel
class ChangePasswordViewModel @Inject constructor(
    private val captchaEndpoint: GetCaptcha,
    private val verificationEndpoint: GetEmailVerificationCode,
    private val resetPasswordEndpoint: ResetPassword
) : ViewModel() {
    private val _uiState = MutableStateFlow(ChangePasswordUiState())
    val uiState: StateFlow<ChangePasswordUiState> = _uiState.asStateFlow()

    fun initialize(email: String) {
        if (_uiState.value.email.isBlank()) {
            _uiState.update { it.copy(email = email) }
            getCaptcha()
        }
    }
    fun updateCaptchaCode(value: String) = _uiState.update { it.copy(captchaCode = value) }
    fun updateEmailVerificationCode(value: String) = _uiState.update { it.copy(emailVerificationCode = value) }
    fun updateNewPassword(value: String) = _uiState.update { it.copy(newPassword = value) }
    fun updateConfirmPassword(value: String) = _uiState.update { it.copy(confirmPassword = value) }
    fun togglePasswordVisibility() = _uiState.update { it.copy(showPassword = !it.showPassword) }
    fun toggleConfirmPasswordVisibility() = _uiState.update { it.copy(showConfirmPassword = !it.showConfirmPassword) }
    fun clearMessage() = _uiState.update { it.copy(message = null) }
    fun consumeSuccess() = _uiState.update { it.copy(success = false) }

    fun getCaptcha() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, message = null) }
            captchaEndpoint().onSuccess { captcha ->
                _uiState.update { it.copy(isLoading = false, captchaImage = captcha.b64s, captchaId = captcha.id, captchaCode = "") }
            }.onFailure { error ->
                _uiState.update { it.copy(isLoading = false, message = error.message ?: "获取验证码失败") }
            }
        }
    }

    fun sendEmailVerificationCode() {
        val state = _uiState.value
        if (state.captchaCode.isBlank()) {
            _uiState.update { it.copy(message = "请输入图片验证码") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, message = null) }
            verificationEndpoint(state.email, state.captchaCode, state.captchaId)
                .onSuccess { _uiState.update { it.copy(isLoading = false, message = "验证码已发送到邮箱，请查收") } }
                .onFailure { error -> _uiState.update { it.copy(isLoading = false, message = error.message ?: "发送验证码失败") } }
        }
    }

    fun changePassword() {
        val state = _uiState.value
        when {
            state.emailVerificationCode.isBlank() -> { _uiState.update { it.copy(message = "请输入邮箱验证码") }; return }
            state.newPassword.isBlank() -> { _uiState.update { it.copy(message = "请输入新密码") }; return }
            state.newPassword != state.confirmPassword -> { _uiState.update { it.copy(message = "两次输入的密码不一样") }; return }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, message = null) }
            resetPasswordEndpoint(state.email, state.emailVerificationCode, state.newPassword)
                .onSuccess { _uiState.update { it.copy(isLoading = false, success = true) } }
                .onFailure { error -> _uiState.update { it.copy(isLoading = false, message = error.message ?: "更改密码失败") } }
        }
    }
}
