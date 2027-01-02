package com.yhchat.canary.ui.components

import androidx.compose.runtime.*
import com.yhchat.canary.data.model.ChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal data class GalleryPicture(val id: String, val url: String, val seq: Long, val stickerPackId: Long? = null)

/** Chat APIs may return a bare key or a host without its URL scheme. */
internal fun normalizeChatImageViewerUrl(value: String): String {
    val raw = value.trim()
    if (raw.isEmpty()) return raw
    if (raw.startsWith("//")) return "https:$raw"
    if (Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE).containsMatchIn(raw)) return raw
    val imageHost = "chat-img.jwznb.com"
    if (raw.startsWith(imageHost, ignoreCase = true) &&
        raw.getOrNull(imageHost.length)?.let { it == '/' || it == '?' || it == '#' } != false) {
        return "https://$raw"
    }
    return "https://$imageHost/${raw.trimStart('/')}"
}

internal fun ChatMessage.galleryPicture(): GalleryPicture? {
    if (msgDeleteTime != null || contentType !in setOf(2, 7)) return null
    val url = content.imageUrl?.takeIf { it.isNotBlank() }?.let(::normalizeChatImageViewerUrl)
        ?: content.stickerUrl?.takeIf { it.isNotBlank() }?.let {
            normalizeChatImageViewerUrl(it)
        } ?: return null
    val seq = msgSeq ?: 0L
    val id = msgId.takeIf { it.isNotBlank() }?.let { "msg:$it" } ?: "seq:$seq:$url"
    val packId = content.stickerPackId?.takeIf { contentType == 7 && it > 0L }
    return GalleryPicture(id, url, seq, packId)
}

/** Independent viewer pagination: does not prepend messages to the visible chat list. */
@Composable
fun ChatImageViewer(
    chatId: String,
    chatType: Int,
    initialMessages: List<ChatMessage>,
    initialMessageId: String,
    fallbackUrl: String,
    loadPictures: suspend (String, Int, Long, Boolean) -> List<ChatMessage>,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val normalizedFallbackUrl = remember(fallbackUrl) { normalizeChatImageViewerUrl(fallbackUrl) }
    val seeds = remember(chatId, chatType, initialMessageId, normalizedFallbackUrl) {
        val available = initialMessages.mapNotNull { it.galleryPicture() }.distinctBy { it.id }
            .sortedWith(compareBy<GalleryPicture> { it.seq }.thenBy { it.id })
        if (available.any { it.id == "msg:$initialMessageId" || it.url == normalizedFallbackUrl }) available
        else emptyList()
    }
    val initialIndex = remember(seeds, initialMessageId, normalizedFallbackUrl) {
        seeds.indexOfFirst { it.id == "msg:$initialMessageId" }.takeIf { it >= 0 }
            ?: seeds.indexOfFirst { it.url == normalizedFallbackUrl }.coerceAtLeast(0)
    }
    var pictures by remember(seeds) { mutableStateOf(seeds) }
    var olderCursor by remember(seeds) { mutableStateOf(seeds.map { it.seq }.filter { it > 0 }.minOrNull()) }
    var newerCursor by remember(seeds) { mutableStateOf(seeds.map { it.seq }.filter { it > 0 }.maxOrNull()) }
    var loadingOlder by remember(seeds) { mutableStateOf(false) }
    var loadingNewer by remember(seeds) { mutableStateOf(false) }
    var endOlder by remember(seeds) { mutableStateOf(olderCursor == null) }
    var endNewer by remember(seeds) { mutableStateOf(newerCursor == null) }
    var olderError by remember(seeds) { mutableStateOf<String?>(null) }
    var newerError by remember(seeds) { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf(false) }

    fun load(older: Boolean, retry: Boolean = false) {
        if (closing) return
        if (older && (loadingOlder || endOlder || (!retry && olderError != null))) return
        if (!older && (loadingNewer || endNewer || (!retry && newerError != null))) return
        val reference = (if (older) olderCursor else newerCursor) ?: return
        if (older) { loadingOlder = true; olderError = null }
        else { loadingNewer = true; newerError = null }
        scope.launch {
            try {
                var cursor = reference
                // Deleted or duplicate-only pages can still advance the cursor. Scan a bounded
                // number of pages, then offer an explicit retry rather than loop indefinitely.
                var found = false
                for (attempt in 0 until 5) {
                    val messages = loadPictures(chatId, chatType, cursor, older)
                    ensureActive()
                    val beyond = messages.filter { message ->
                        val seq = message.msgSeq ?: 0L
                        seq > 0 && (if (older) seq < cursor else seq > cursor)
                    }
                    if (beyond.isEmpty()) {
                        if (older) endOlder = true else endNewer = true
                        found = true
                        break
                    }
                    cursor = if (older) beyond.minOf { it.msgSeq!! } else beyond.maxOf { it.msgSeq!! }
                    if (older) olderCursor = cursor else newerCursor = cursor
                    val known = pictures.mapTo(hashSetOf()) { it.id }
                    val added = beyond.mapNotNull { it.galleryPicture() }.filter { it.id !in known }.distinctBy { it.id }
                    if (added.isNotEmpty()) {
                        pictures = (pictures + added).distinctBy { it.id }
                            .sortedWith(compareBy<GalleryPicture> { it.seq }.thenBy { it.id })
                        found = true
                        break
                    }
                }
                if (!found) error("暂未找到可显示的图片，点击继续加载")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = error.message?.takeIf { it.isNotBlank() } ?: "加载更多图片失败"
                if (older) olderError = message else newerError = message
            } finally {
                if (older) loadingOlder = false else loadingNewer = false
            }
        }
    }

    if (pictures.isEmpty()) {
        ImageViewer(normalizedFallbackUrl, onDismiss)
        return
    }
    // Stable message IDs retain the viewed picture when older pictures are inserted at the front.
    ImageViewer(
        imageUrls = pictures.map { it.url },
        initialIndex = initialIndex,
        imageKeys = pictures.map { it.id },
        stickerPackIds = pictures.mapNotNull { picture -> picture.stickerPackId?.let { picture.id to it } }.toMap(),
        onPageSettled = { index ->
            if (index == 0) load(older = true)
            if (index == pictures.lastIndex) load(older = false)
        },
        isLoadingMore = loadingOlder || loadingNewer,
        loadMoreError = listOfNotNull(olderError, newerError).distinct().joinToString("\n").takeIf { it.isNotBlank() },
        onRetryLoadMore = {
            if (olderError != null) load(older = true, retry = true)
            if (newerError != null) load(older = false, retry = true)
        },
        onDismiss = { closing = true; onDismiss() }
    )
}
