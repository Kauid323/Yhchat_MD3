package com.yhchat.canary.ui.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.di.EndpointAccess
import com.yhchat.canary.data.di.RepositoryFactory
import com.yhchat.canary.data.local.AvatarFrameImportResult
import com.yhchat.canary.data.local.AvatarFrameStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class AvatarFrameEditorState(
    val importing: Boolean = false,
    val deletingId: String? = null,
    val feedback: String? = null,
    val avatarUrl: String? = null,
    val accountName: String = "当前账号",
    val profileLoading: Boolean = true,
    val profileError: String? = null,
    val profileRevision: Int = 0
)

/** 让系统选择器返回后的导入任务和个人资料加载不随页面重组或旋转重复执行。 */
class AvatarFrameSettingsViewModel(application: Application) : AndroidViewModel(application) {
    val store = AvatarFrameStore.getInstance(application)
    val frames = store.state
    private val _editor = MutableStateFlow(AvatarFrameEditorState())
    internal val editor = _editor.asStateFlow()
    private val profiles = EndpointAccess.from(application).profileSync()
    private var profileJob: Job? = null
    private var profileGeneration = 0

    init {
        refreshProfile()
    }

    fun importFrames(uris: List<Uri>) {
        if (uris.isEmpty() || _editor.value.importing || _editor.value.deletingId != null) return
        _editor.update { it.copy(importing = true) }
        viewModelScope.launch {
            try {
                val result: AvatarFrameImportResult = store.importFrames(uris.distinct())
                val details = buildString {
                    append("已添加 ${result.added} 个头像框")
                    if (result.errors.isNotEmpty()) {
                        append("\n\n以下资源未导入：\n")
                        append(result.errors.joinToString("\n"))
                    }
                }
                _editor.update { it.copy(feedback = details) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _editor.update { it.copy(feedback = "导入失败：${error.message ?: "无法读取所选资源"}") }
            } finally {
                _editor.update { it.copy(importing = false) }
            }
        }
    }

    fun select(id: String?) = store.select(id)

    fun rename(id: String, name: String) = store.rename(id, name)

    fun setScale(id: String, scale: Float) = store.setScale(id, scale)

    fun setTransform(id: String, scale: Float, offsetX: Float, offsetY: Float, rotationDegrees: Float, cropInset: Float) =
        store.setTransform(id, scale, offsetX, offsetY, rotationDegrees, cropInset)

    fun remove(id: String) {
        if (_editor.value.importing || _editor.value.deletingId != null) return
        _editor.update { it.copy(deletingId = id) }
        viewModelScope.launch {
            try {
                store.remove(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _editor.update { it.copy(feedback = "移除失败：${error.message ?: "请重试"}") }
            } finally {
                _editor.update { it.copy(deletingId = null) }
            }
        }
    }

    fun dismissFeedback() {
        _editor.update { it.copy(feedback = null) }
    }

    fun refreshProfile() {
        val generation = ++profileGeneration
        profileJob?.cancel()
        profileJob = viewModelScope.launch {
            _editor.update {
                it.copy(profileLoading = true, profileError = null, profileRevision = it.profileRevision + 1)
            }
            try {
                val context = getApplication<Application>()
                val accountRepository = RepositoryFactory.getAccountRepository(context)
                val currentId = accountRepository.getCurrentUserId()
                check(profiles.isCurrent()) { "当前账号已切换" }
                // 只取当前账号缓存，绝不借用其他已保存账号的头像。
                val cached = accountRepository.getAllAccounts().first().firstOrNull { it.userId == currentId }
                ensureActive()
                check(profiles.isCurrent()) { "当前账号已切换" }
                _editor.update {
                    it.copy(avatarUrl = cached?.avatarUrl?.takeIf(String::isNotBlank),
                        accountName = cached?.name?.takeIf(String::isNotBlank) ?: "当前账号")
                }
                val result = profiles.refresh()
                ensureActive()
                check(profiles.isCurrent()) { "当前账号已切换" }
                result.fold(
                    onSuccess = { profile ->
                        if (currentId != null && profile.userId != currentId) {
                            _editor.update { it.copy(profileError = "账号已变化，请重新进入此页面") }
                        } else {
                            _editor.update {
                                it.copy(avatarUrl = profile.avatarUrl?.takeIf(String::isNotBlank),
                                    accountName = profile.nickname,
                                    profileError = if (profile.avatarUrl.isNullOrBlank()) "当前账号尚未设置头像" else null)
                            }
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        _editor.update {
                            it.copy(profileError = if (it.avatarUrl != null) "无法刷新资料，正在使用当前账号的缓存头像"
                                else "无法获取当前账号头像，请联网后重试")
                        }
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _editor.update {
                    if (profiles.isCurrent()) it.copy(profileError = "无法获取当前账号头像，请重试")
                    else it.copy(avatarUrl = null, accountName = "当前账号", profileError = "账号已变化，请重新进入此页面")
                }
            } finally {
                if (generation == profileGeneration) _editor.update { it.copy(profileLoading = false) }
            }
        }
    }
}
