@file:OptIn(coil.annotation.ExperimentalCoilApi::class)

package com.yhchat.canary.cache

import android.content.Context
import android.content.SharedPreferences
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import coil.imageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class CacheCleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        CacheCleanup.check(applicationContext)
        return Result.success()
    }
}

internal data class CleanupRules(
    val byTime: Boolean = false,
    val bySize: Boolean = false,
    val minutes: Long = 7 * 24 * 60L,
    val megabytes: Long = 128L
) {
    val active get() = byTime || bySize
}

internal data class CleanupStats(val images: Long, val imageLimit: Long, val media: Long) {
    val total get() = images + media
}

internal data class CleanupRecord(
    val at: Long, val reason: String, val before: Long, val after: Long, val failed: Boolean
)

/** Both triggers and manual cleanup use the same allowlist, lock and measured byte counts. */
internal object CacheCleanup {
    private const val WORK = "canary.regenerable-cache.check"
    private const val ANCHOR = "interval_start"
    private const val HISTORY = "history"
    private val lock = Mutex()
    private val audioName = Regex("[0-9a-f]{64}\\.m4a")
    private val liveName = Regex("live_(?:net_[0-9a-f]{32}\\.tmp|video_[0-9a-f]{32}\\.mp4)")

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("cache_cleanup", Context.MODE_PRIVATE)

    fun rules(prefs: SharedPreferences) = CleanupRules(
        byTime = prefs.getBoolean("by_time", false),
        bySize = prefs.getBoolean("by_size", false),
        minutes = prefs.getLong("minutes", 10080L).coerceIn(15L, 525600L),
        megabytes = prefs.getLong("megabytes", 128L).coerceIn(1L, 1048576L)
    )

    @Synchronized
    fun configure(context: Context, next: CleanupRules) {
        val prefs = preferences(context)
        val old = rules(prefs)
        val edit = prefs.edit().putBoolean("by_time", next.byTime).putBoolean("by_size", next.bySize)
            .putLong("minutes", next.minutes).putLong("megabytes", next.megabytes)
        if (next.byTime && (!old.byTime || old.minutes != next.minutes)) {
            edit.putLong(ANCHOR, System.currentTimeMillis())
        }
        edit.apply()
        schedule(context, next)
    }

    @Synchronized
    fun restore(context: Context) {
        val current = rules(preferences(context))
        if (current.active) schedule(context, current)
    }

    private fun schedule(context: Context, rules: CleanupRules) {
        val manager = WorkManager.getInstance(context)
        if (!rules.active) {
            manager.cancelUniqueWork(WORK)
            return
        }
        // WorkManager persists a single check across restarts. Read the latest rules in the worker;
        // KEEP avoids postponing an existing check each time the app is opened.
        val request = PeriodicWorkRequestBuilder<CacheCleanupWorker>(15, TimeUnit.MINUTES).build()
        manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private fun eligible(file: File, cutoff: Long): Boolean =
        file.isFile && file.canonicalFile == file && file.lastModified() in 1L..cutoff

    // Only files written by AudioCacheManager and LivePhotoUtil. Never walk subtrees, touch
    // recordings, follow links, or remove local-source copies, exports, uploads or split transfers.
    private fun media(context: Context, cutoff: Long): List<File> = buildList {
        val root = context.cacheDir.canonicalFile
        val audio = File(root, "audio_cache")
        if (audio.isDirectory && audio.canonicalFile == audio) {
            audio.listFiles().orEmpty().forEach { file ->
                if (!audioName.matches(file.name) || !eligible(file, cutoff)) return@forEach
                val hash = File(audio, "${file.nameWithoutExtension}.hash")
                if (hash.exists() && !eligible(hash, cutoff)) return@forEach
                add(file)
                if (hash.isFile) add(hash)
            }
        }
        root.listFiles().orEmpty().forEach { file ->
            if (liveName.matches(file.name) && eligible(file, cutoff)) add(file)
        }
    }

    private fun measure(context: Context, files: List<File>): CleanupStats {
        val disk = context.imageLoader.diskCache
        return CleanupStats(disk?.size ?: 0L, disk?.maxSize ?: 0L, files.sumOf { it.length() })
    }

    suspend fun usage(context: Context): CleanupStats = withContext(Dispatchers.IO) {
        lock.withLock { measure(context, media(context, System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1))) }
    }

    suspend fun check(context: Context, manual: Boolean = false) = withContext(Dispatchers.IO) {
        lock.withLock {
            val prefs = preferences(context)
            val rule = rules(prefs)
            val now = System.currentTimeMillis()
            val anchor = prefs.getLong(ANCHOR, 0L)
            if (rule.byTime && (anchor <= 0L || anchor > now)) prefs.edit().putLong(ANCHOR, now).apply()
            val due = rule.byTime && anchor > 0L && now - anchor >= TimeUnit.MINUTES.toMillis(rule.minutes)
            if (!manual && !due && !rule.bySize) return@withLock

            val cutoff = now - TimeUnit.DAYS.toMillis(1)
            var before = -1L
            var after = -1L
            var failed = false
            var reason = if (manual) "手动清理" else if (due) "按时间清理" else "按容量清理"
            try {
                val files = media(context, cutoff)
                before = measure(context, files).total
                val large = rule.bySize && before >= rule.megabytes * 1024L * 1024L
                if (!manual && !due && !large) return@withLock
                if (!manual && (rule != rules(prefs) || anchor != prefs.getLong(ANCHOR, 0L))) return@withLock
                if (!manual && due && large) reason = "时间和容量均已达到"
                // Coil owns its journal and active snapshots. Never delete files beneath its directory.
                context.imageLoader.diskCache?.clear()
                files.forEach { file ->
                    if (eligible(file, cutoff) && !file.delete() && file.exists()) failed = true
                }
                after = measure(context, media(context, cutoff)).total
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            }
            val record = CleanupRecord(now, reason, before, after, failed)
            val history = JSONArray()
            (listOf(record) + records(prefs).take(9)).forEach {
                history.put(JSONObject().put("time", it.at).put("reason", it.reason)
                    .put("before", it.before).put("after", it.after).put("failed", it.failed))
            }
            val edit = prefs.edit().putString(HISTORY, history.toString())
            if (!failed && anchor == prefs.getLong(ANCHOR, 0L)) edit.putLong(ANCHOR, now)
            edit.apply()
        }
    }

    fun records(prefs: SharedPreferences): List<CleanupRecord> = runCatching {
        val array = JSONArray(prefs.getString(HISTORY, "[]") ?: "[]")
        List(minOf(array.length(), 10)) { index ->
            val entry = array.getJSONObject(index)
            CleanupRecord(entry.getLong("time"), entry.getString("reason"), entry.getLong("before"),
                entry.getLong("after"), entry.getBoolean("failed"))
        }
    }.getOrDefault(emptyList())
}
