package com.yhchat.canary.utils.upload

import android.content.Context
import android.net.Uri
import com.yhchat.canary.data.sync.ProfileSync
import com.yhchat.canary.utils.ImageUploadUtil

internal suspend fun ProfileSync.uploadAvatar(context: Context, imageUri: Uri): Result<Unit> =
    changeAvatar { ticket ->
        ImageUploadUtil.uploadImage(context.applicationContext, imageUri, ticket).getOrThrow().key
    }
