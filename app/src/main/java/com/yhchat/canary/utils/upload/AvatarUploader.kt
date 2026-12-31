package com.yhchat.canary.utils.upload

import android.content.Context
import android.net.Uri
import com.yhchat.canary.data.sync.UploadSync
import com.yhchat.canary.utils.ImageUploadUtil
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AvatarUploader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val uploads: UploadSync
) {
    suspend fun upload(uri: Uri): Result<String> = uploads.image { ticket ->
        val key = ImageUploadUtil.uploadImage(context, uri, ticket).getOrThrow().key
        check(key.isNotBlank()) { "上传图片失败" }
        "https://chat-img.jwznb.com/$key"
    }
}
