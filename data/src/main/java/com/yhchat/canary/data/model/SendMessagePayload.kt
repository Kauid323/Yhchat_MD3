package com.yhchat.canary.data.model

data class SendMessageMedia(
    val fileKey: String,
    val fileType: String,
    val fileSize: Long? = null,
    val fileHash: String? = null,
    val fileSuffix: String? = null,
    val imageWidth: Long? = null,
    val imageHeight: Long? = null
)

data class SendMessagePayload(
    val contentType: Int,
    val text: String? = null,
    val buttons: String? = null,
    val imageKey: String? = null,
    val fileName: String? = null,
    val fileKey: String? = null,
    val fileSize: Long? = null,
    val form: String? = null,
    val postId: String? = null,
    val postTitle: String? = null,
    val postContent: String? = null,
    val postType: String? = null,
    val expressionId: String? = null,
    val videoKey: String? = null,
    val audioKey: String? = null,
    val audioTime: Long? = null,
    val stickerItemId: Long? = null,
    val stickerPackId: Long? = null,
    val roomName: String? = null,
    val quoteMsgId: String? = null,
    val quoteMsgText: String? = null,
    val quoteImageUrl: String? = null,
    val quoteImageName: String? = null,
    val quoteVideoUrl: String? = null,
    val quoteVideoTime: Long? = null,
    val commandId: Long? = null,
    val mentionedIds: List<String>? = null,
    val botLlmParams: String? = null,
    val media: SendMessageMedia? = null
)
