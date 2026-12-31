package com.yhchat.canary.data.sync

import com.yhchat.canary.data.endpoint.github.repos.kauid323.yhchat_md3.ListReleases
import com.yhchat.canary.data.model.GitHubAsset
import com.yhchat.canary.data.model.UpdateInfo
import com.yhchat.canary.data.store.UpdateStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class UpdateSync @Inject constructor(
    private val releases: ListReleases,
    private val store: UpdateStore
) {
    suspend fun check(isLatestBuildPreview: Boolean): Result<UpdateInfo> = try {
        val latest = releases().getOrThrow().firstOrNull() ?: error("没有找到发布版本")
        val tag = normalizeTag(latest.tagName)
        val apk = latest.assets.firstOrNull {
            it.name.endsWith(".apk") && it.contentType == "application/vnd.android.package-archive"
        } ?: error("没有找到 APK 文件")
        Result.success(
            UpdateInfo(
                hasUpdate = isLatestBuildPreview || tag != normalizeTag(store.currentVersion),
                latestVersion = tag,
                updateTitle = latest.name.orEmpty().ifBlank { tag },
                updateContent = latest.body.orEmpty(),
                publishTime = formatTime(latest.publishedAt.orEmpty()),
                downloadUrl = apk.downloadUrl(latest.tagName)
            )
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    private fun normalizeTag(value: String): String {
        val tag = value.trim().removePrefix("refs/tags/")
        require(tag.isNotBlank()) { "版本号为空" }
        return if (tag.startsWith("v", ignoreCase = true)) "v${tag.drop(1)}" else "v$tag"
    }

    private fun formatTime(value: String): String = try {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault()).format(Instant.parse(value))
    } catch (_: DateTimeParseException) {
        value
    }

    /** Only hand a canonical download link for this release to the external browser. */
    private fun GitHubAsset.downloadUrl(tag: String): String {
        val url = browserDownloadUrl.toHttpUrlOrNull() ?: error("无效的更新链接")
        val path = url.pathSegments
        require(url.isHttps && url.host == "github.com" && url.port == 443 &&
            url.username.isEmpty() && url.password.isEmpty() && path.size >= 6 &&
            path[0].equals("Kauid323", ignoreCase = true) && path[1].equals("Yhchat_MD3", ignoreCase = true) &&
            path[2] == "releases" && path[3] == "download" &&
            path.subList(4, path.lastIndex).joinToString("/") == tag && path.last() == name
        ) { "无效的更新链接" }
        return url.toString()
    }
}
