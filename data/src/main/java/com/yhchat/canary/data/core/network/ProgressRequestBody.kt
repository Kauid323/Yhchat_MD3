package com.yhchat.canary.data.core.network

import com.yhchat.canary.data.core.session.SessionOwner
import kotlinx.coroutines.Job
import okhttp3.MediaType
import okhttp3.RequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.Sink
import okio.buffer
import java.io.IOException

internal class ProgressRequestBody(
    private val owner: SessionOwner,
    private val job: Job,
    private val delegate: RequestBody,
    private val onProgress: (Float) -> Unit
) : RequestBody() {

    override fun contentType(): MediaType? = delegate.contentType()

    override fun isOneShot(): Boolean = true

    override fun contentLength(): Long {
        return try {
            delegate.contentLength()
        } catch (e: IOException) {
            -1L
        }
    }

    override fun writeTo(sink: BufferedSink) {
        val countingSink = CountingSink(sink)
        val bufferedSink = countingSink.buffer()
        delegate.writeTo(bufferedSink)
        bufferedSink.flush()
    }

    private inner class CountingSink(delegate: Sink) : ForwardingSink(delegate) {
        private var bytesWritten = 0L
        private val totalBytes = contentLength()

        override fun write(source: Buffer, byteCount: Long) {
            if (!job.isActive || owner.currentUserId() == null) throw IOException("上传已取消或账号已切换")
            super.write(source, byteCount)
            bytesWritten += byteCount
            if (totalBytes > 0) {
                val progress = bytesWritten.toFloat() / totalBytes
                try {
                    onProgress(progress.coerceIn(0f, 1f))
                } catch (failure: RuntimeException) {
                    throw IOException("上传进度更新失败", failure)
                }
            }
        }
    }
}
