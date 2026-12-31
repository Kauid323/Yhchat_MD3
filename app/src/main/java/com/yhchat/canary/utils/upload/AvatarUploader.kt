package com.yhchat.canary.utils.upload

import android.content.Context
import android.net.Uri
import com.yhchat.canary.data.sync.ImageUploadSync
import com.yhchat.canary.utils.ImageUploadUtil
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AvatarUploader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val images: ImageUploadSync
) {
    suspend fun upload(uri: Uri): Result<String> = images.upload { ticket ->
        ImageUploadUtil.uploadImage(context, uri, ticket).getOrThrow().key
    }
}
