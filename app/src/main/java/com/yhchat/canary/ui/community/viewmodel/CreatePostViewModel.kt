package com.yhchat.canary.ui.community

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.community.posts.EditPost
import com.yhchat.canary.data.sync.CommunityDraftSync
import com.yhchat.canary.utils.upload.AttachmentUploader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 创建文章ViewModel
 */
@HiltViewModel
class CreatePostViewModel @Inject constructor(
    private val drafts: CommunityDraftSync,
    private val edit: EditPost,
    private val uploads: AttachmentUploader,
    private val owner: SessionOwner
) : ViewModel() {
    
    private val _createPostState = MutableStateFlow(CreatePostState())
    val createPostState: StateFlow<CreatePostState> = _createPostState.asStateFlow()
    
    /**
     * 创建文章
     */
    fun createPost(
        boardId: Int,
        title: String,
        content: String,
        contentType: Int,
        groupId: String = "",
        draftId: String? = null
    ) {
        if (_createPostState.value.isLoading || _createPostState.value.isSuccess) return
        _createPostState.value = CreatePostState(isLoading = true)
        viewModelScope.launch {
            drafts.publish(
                draftId = draftId.orEmpty(),
                boardId = boardId,
                title = title,
                content = content,
                contentType = contentType,
                groupId = groupId
            )
                .onSuccess { postId ->
                    _createPostState.value = CreatePostState(
                        isLoading = false,
                        isSuccess = true,
                        postId = postId,
                        error = null
                    )
                }
                .onFailure { error ->
                    _createPostState.value = _createPostState.value.copy(
                        isLoading = false,
                        error = error.message ?: "发布失败"
                    )
                }
        }
    }
    
    fun editPost(postId: Int, title: String, content: String, contentType: Int) {
        if (_createPostState.value.isLoading || _createPostState.value.isSuccess) return
        _createPostState.value = CreatePostState(isLoading = true)
        viewModelScope.launch {
            _createPostState.value = edit(postId, title, content, contentType).fold(
                onSuccess = { CreatePostState(isSuccess = true, postId = postId) },
                onFailure = { CreatePostState(error = it.message ?: "编辑文章失败") }
            )
        }
    }

    /**
     * 清除错误信息
     */
    fun clearError() {
        _createPostState.value = _createPostState.value.copy(error = null)
    }

    // ------------------------------------------------------------------
    // 正文插图
    // ------------------------------------------------------------------

    private val _insertImagesState = MutableStateFlow(InsertImagesState())
    val insertImagesState: StateFlow<InsertImagesState> = _insertImagesState.asStateFlow()

    /** Maintain picker order and deliver one Markdown insertion without retaining the editor. */
    fun uploadImages(uriList: List<Uri>) {
        if (uriList.isEmpty() || _insertImagesState.value.isUploading) return

        viewModelScope.launch {
            _insertImagesState.value = InsertImagesState(
                isUploading = true,
                total = uriList.size,
                uploaded = 0
            )

            val snippets = mutableListOf<String>()
            val failed = mutableListOf<String>()

            for ((index, uri) in uriList.withIndex()) {
                val result = uploads.image(uri)
                if (owner.currentUserId() == null) {
                    _insertImagesState.value = InsertImagesState()
                    _createPostState.value = _createPostState.value.copy(error = "当前账号已切换，请重新打开页面")
                    return@launch
                }
                result.onSuccess { snippets += "![图片]($IMAGE_BASE_URL${it.key})" }
                    .onFailure { failed += it.message ?: "未知错误" }
                _insertImagesState.value = _insertImagesState.value.copy(uploaded = index + 1)
            }

            _insertImagesState.value = InsertImagesState(
                isUploading = false,
                total = uriList.size,
                uploaded = uriList.size,
                failedCount = failed.size,
                pendingMarkdown = snippets.joinToString("\n")
            )

            if (failed.isNotEmpty()) {
                _createPostState.value = _createPostState.value.copy(
                    error = if (snippets.isEmpty()) {
                        "图片上传失败：${failed.first()}"
                    } else {
                        "${failed.size} 张图片上传失败，其余 ${snippets.size} 张已插入"
                    }
                )
            }
        }
    }

    fun imagesInserted() {
        _insertImagesState.value = _insertImagesState.value.copy(pendingMarkdown = "")
    }

    companion object {
        /** 图床访问前缀 */
        private const val IMAGE_BASE_URL = "https://chat-img.jwznb.com/"
    }
}

/**
 * 插图上传状态
 */
data class InsertImagesState(
    val isUploading: Boolean = false,
    val total: Int = 0,
    val uploaded: Int = 0,
    val failedCount: Int = 0,
    val pendingMarkdown: String = ""
) {
    val fraction: Float
        get() = if (total <= 0) 0f else (uploaded.toFloat() / total).coerceIn(0f, 1f)
}

/**
 * 创建文章状态
 */
data class CreatePostState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val postId: Int? = null,
    val error: String? = null
)
