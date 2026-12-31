package com.yhchat.canary.data.api

import com.google.gson.annotations.SerializedName

/**
 * 七牛上传token响应
 */
internal class QiniuTokenResponse(
    @SerializedName("code")
    val code: Int,

    @SerializedName("data")
    val data: QiniuTokenData?,

    @SerializedName("msg")
    val msg: String
)

internal class QiniuTokenData(
    @SerializedName("token")
    val token: String?
)

/**
 * 七牛上传响应
 */
data class QiniuUploadResponse(
    @SerializedName("key")
    val key: String,

    @SerializedName("hash")
    val hash: String,

    @SerializedName("fsize")
    val fsize: Long,

    @SerializedName("avinfo")
    val avinfo: QiniuAvInfo? = null
)

data class QiniuAvInfo(
    @SerializedName("video")
    val video: QiniuVideoInfo? = null,

    @SerializedName("format")
    val format: QiniuAudioFormat? = null
)

data class QiniuAudioFormat(
    @SerializedName("duration")
    val duration: String? = null
)

data class QiniuVideoInfo(
    @SerializedName("width")
    val width: Int = 0,

    @SerializedName("height")
    val height: Int = 0
)
