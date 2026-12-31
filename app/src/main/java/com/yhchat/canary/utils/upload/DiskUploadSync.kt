package com.yhchat.canary.utils.upload

import android.net.Uri
import com.yhchat.canary.data.endpoint.disk.UploadDiskFile
import com.yhchat.canary.data.model.UploadFileRequest
import javax.inject.Inject

/** Upload bytes first, then register the object in the original group and folder. */
class DiskUploadSync @Inject constructor(
    private val uploads: AttachmentUploader,
    private val register: UploadDiskFile
) {
    suspend fun upload(groupId: String, folderId: Long, uri: Uri): Result<Unit> {
        val name = uploads.displayName(uri)
        val file = uploads.file(uri).getOrElse { return Result.failure(it) }
        return register(
            UploadFileRequest(
                chatId = groupId,
                chatType = 2,
                fileSize = file.fsize,
                fileName = name,
                fileMd5 = file.key.substringAfter("disk/").substringBefore("."),
                fileEtag = file.hash,
                qiniuKey = file.key,
                folderId = folderId
            )
        )
    }
}
