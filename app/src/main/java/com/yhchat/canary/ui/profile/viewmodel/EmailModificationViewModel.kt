package com.yhchat.canary.ui.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.endpoint.user.ChangeEmail
import com.yhchat.canary.data.endpoint.user.GetCaptcha
import com.yhchat.canary.data.endpoint.verification.GetEmailVerificationCode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 邮箱换绑页面绑定到打开页面时的账号版本。 */
@HiltViewModel
class EmailModificationViewModel @Inject constructor(
    private val captchaEndpoint: GetCaptcha,
    private val verificationEndpoint: GetEmailVerificationCode,
    private val changeEndpoint: ChangeEmail
) : ViewModel() {
    fun getCaptcha(onResult: (String, Bitmap?) -> Unit) {
        viewModelScope.launch {
            captchaEndpoint()
                .onSuccess { captcha -> onResult(captcha.id, decodeBase64ToBitmap(captcha.b64s)) }
                .onFailure { onResult("", null) }
        }
    }

    suspend fun getEmailVerificationCode(
        email: String, captchaCode: String, captchaId: String,
        onSuccess: () -> Unit, onError: (String) -> Unit
    ) = verificationEndpoint(email, captchaCode, captchaId).fold(
        onSuccess = { onSuccess() },
        onFailure = { onError(it.message ?: "获取验证码失败") }
    )

    suspend fun changeEmail(
        email: String, captcha: String,
        onSuccess: () -> Unit, onError: (String) -> Unit
    ) = changeEndpoint(email, captcha).fold(
        onSuccess = { onSuccess() },
        onFailure = { onError(it.message ?: "邮箱修改失败") }
    )

    private fun decodeBase64ToBitmap(value: String): Bitmap? = try {
        val data = value.substringAfter(',', value)
        val bytes = Base64.decode(data, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) { null }
}
