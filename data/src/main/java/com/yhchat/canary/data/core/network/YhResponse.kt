package com.yhchat.canary.data.core.network

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.protobuf.InvalidProtocolBufferException
import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.proto.yh.ResponseHeader
import com.yhchat.canary.proto.yh.ThinResponse
import okhttp3.ResponseBody
import retrofit2.Response

private const val MAX_ERROR_BYTES = 64L * 1024
private const val INVALID_RESPONSE = "服务器响应不完整或格式异常，请稍后重试"

/** The gateway can return JSON errors even on HTTP 200 protobuf routes. */
internal fun <T : MessageLite> ResponseBody.readProtobuf(parser: Parser<T>): T {
    val source = source()
    check(!source.exhausted()) { "服务器响应为空，请稍后重试" }
    // Field 1 (the nested header) starts with 0x0a, which is also a JSON newline.
    // Keep the original bytes available for error decoding; never repeat the request.
    val inspectable = contentLength() <= MAX_ERROR_BYTES
    if (inspectable && source.buffer[0].toInt() != 0x0a) {
        errorDetail()?.let { error(it) }
    }
    return try {
        if (inspectable) source.peek().inputStream().use { parser.parseFrom(it) }
        else parser.parseFrom(byteStream())
    } catch (_: InvalidProtocolBufferException) {
        error(errorDetail() ?: INVALID_RESPONSE)
    }
}

internal fun Response<*>.httpFailure(): String {
    val detail = errorBody()?.errorDetail()
    return if (detail == null) "请求失败: HTTP ${code()}" else "$detail（HTTP ${code()}）"
}

/** Expose only a structured error, never the raw response, a success message or account data. */
private fun ResponseBody.errorDetail(): String? {
    if (contentLength() > MAX_ERROR_BYTES) return null
    val bytes = source().peek().use { input ->
        if (input.request(MAX_ERROR_BYTES + 1)) return null
        input.readByteArray()
    }
    val text = bytes.decodeToString().removePrefix("\uFEFF").trimStart()
    if (text.startsWith('{')) {
        val obj = try {
            JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: JsonParseException) {
            null
        }
        if (obj != null) {
            val status = obj.get("header")?.takeIf { it.isJsonObject }?.asJsonObject ?: obj
            return detail(status.field("code")?.toIntOrNull(), status.field("msg") ?: status.field("message"))
        }
    }
    return try {
        val envelope = ThinResponse.parseFrom(bytes)
        val header = when {
            envelope.hasHeader() -> envelope.header
            bytes.firstOrNull()?.toInt() in listOf(0x08, 0x10) -> ResponseHeader.parseFrom(bytes)
            else -> return null
        }
        detail(header.codeValue.takeUnless { it == 0 }, header.message)
    } catch (_: InvalidProtocolBufferException) {
        null
    }
}

private fun JsonObject.field(name: String): String? = get(name)?.takeIf { it.isJsonPrimitive }
    ?.asString?.trim()?.takeIf { it.isNotEmpty() }

private fun detail(code: Int?, message: String?): String? {
    if (code == 1) return null
    return message?.trim()?.takeIf { it.length in 1..512 && !it.equals("success", ignoreCase = true) }
        ?: code?.let { "请求失败（错误码 $it）" }
}

// A server error can echo the supplied credential. Do not pass it to the UI or logs.
internal fun Response<*>.safeFailure(failure: Exception): Exception {
    val request = raw().request
    val credential = request.tag(PendingLogin::class.java)?.value
        ?: request.tag(AccountSession::class.java)?.token ?: return failure
    return if (credential.isNotEmpty() && failure.message?.contains(credential) == true) {
        IllegalStateException("请求失败，服务器返回了敏感信息")
    } else failure
}
