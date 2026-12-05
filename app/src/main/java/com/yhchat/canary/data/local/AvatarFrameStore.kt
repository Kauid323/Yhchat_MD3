package com.yhchat.canary.data.local

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import kotlin.coroutines.coroutineContext

data class AvatarFrameResource(
    val id: String,
    val name: String,
    val fileName: String,
    val width: Int,
    val height: Int,
    val scale: Float = 1.8f
)

data class AvatarFrameState(
    val frames: List<AvatarFrameResource> = emptyList(),
    val selectedId: String? = null
) {
    val selected: AvatarFrameResource? get() = frames.firstOrNull { it.id == selectedId }
}

data class AvatarFrameImportResult(val added: Int, val errors: List<String>)

class AvatarFrameStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val root = File(appContext.filesDir, DIRECTORY_NAME)
    private val lock = Any()
    private val mutationMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow(AvatarFrameState())
    private val pendingMutations = mutableListOf<PendingMutation>()
    private var initialized = false
    private val initializedSignal = CompletableDeferred<Unit>()

    val state: StateFlow<AvatarFrameState> = mutableState.asStateFlow()

    init {
        scope.launch {
            try {
                val loaded = loadState()
                synchronized(lock) {
                    var merged = loaded
                    pendingMutations.forEach { merged = applyMutationLocked(merged, it) }
                    pendingMutations.clear()
                    mutableState.value = merged
                    initialized = true
                    if (merged != loaded) persistLocked(merged)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                synchronized(lock) {
                    pendingMutations.clear()
                    mutableState.value = AvatarFrameState()
                    initialized = true
                }
            } finally {
                initializedSignal.complete(Unit)
            }
        }
    }

    fun fileFor(frame: AvatarFrameResource): File {
        require(FILE_NAME_PATTERN.matches(frame.fileName)) { "非法头像框文件名" }
        val canonicalRoot = root.canonicalFile
        val candidate = File(canonicalRoot, frame.fileName).canonicalFile
        require(candidate.parentFile == canonicalRoot) { "非法头像框路径" }
        return candidate
    }

    suspend fun importFrames(uris: List<Uri>): AvatarFrameImportResult = withContext(Dispatchers.IO) {
        initializedSignal.await()
        mutationMutex.withLock {
            val staged = mutableListOf<Pair<File, AvatarFrameResource>>()
            val errors = mutableListOf<String>()
            var committed = false
            try {
                if (uris.isEmpty()) return@withLock AvatarFrameImportResult(0, emptyList())
                if (!root.exists() && !root.mkdirs()) {
                    return@withLock AvatarFrameImportResult(
                        0,
                        uris.indices.map { "第 ${it + 1} 张图片：无法创建头像框目录" }
                    )
                }

                for ((index, uri) in uris.withIndex()) {
                    coroutineContext.ensureActive()
                    val currentCount = synchronized(lock) { mutableState.value.frames.size + staged.size }
                    if (currentCount >= MAX_FRAMES) {
                        errors += "第 ${index + 1} 张图片：最多保存 $MAX_FRAMES 个头像框"
                        continue
                    }

                    var temp: File? = null
                    var destination: File? = null
                    try {
                        val id = UUID.randomUUID().toString()
                        temp = File(root, ".$id.tmp")
                        val displayName = readDisplayName(uri)
                        copyToPrivateFile(uri, temp)
                        val info = inspectImage(temp)
                        val suffix = if (info.mimeType == MIME_PNG) "png" else "webp"
                        destination = File(root, "$id.$suffix")
                        if (!temp.renameTo(destination)) throw IOException("无法保存图片文件")
                        val frame = AvatarFrameResource(
                            id = id,
                            name = displayName,
                            fileName = destination.name,
                            width = info.width,
                            height = info.height
                        )
                        staged += destination to frame
                        destination = null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        errors += "第 ${index + 1} 张图片：${error.message?.takeIf { it.isNotBlank() } ?: "导入失败"}"
                    } finally {
                        temp?.delete()
                        destination?.delete()
                    }
                }

                coroutineContext.ensureActive()
                val addedFrames = staged.map { it.second }
                if (addedFrames.isNotEmpty()) {
                    synchronized(lock) {
                        val current = mutableState.value
                        val allFrames = current.frames + addedFrames
                        val selectedId = current.selectedId
                            ?.takeIf { selected -> allFrames.any { it.id == selected } }
                            ?: addedFrames.first().id
                        val updated = AvatarFrameState(allFrames, selectedId)
                        persistLocked(updated)
                        mutableState.value = updated
                    }
                }
                committed = true
                AvatarFrameImportResult(addedFrames.size, errors)
            } finally {
                if (!committed) staged.forEach { (file, _) -> file.delete() }
            }
        }
    }

    fun select(id: String?) {
        mutate(PendingMutation.Select(id))
    }

    fun rename(id: String, name: String) {
        val normalized = name.filterNot { it.isISOControl() }.trim().take(120)
        if (normalized.isBlank()) return
        mutate(PendingMutation.Rename(id, normalized))
    }

    fun setScale(id: String, scale: Float) {
        if (scale.isNaN()) return
        mutate(PendingMutation.SetScale(id, scale.coerceIn(MIN_SCALE, MAX_SCALE)))
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        initializedSignal.await()
        mutationMutex.withLock {
            val frame = synchronized(lock) { mutableState.value.frames.firstOrNull { it.id == id } }
                ?: return@withLock
            val file = fileFor(frame)
            if (file.exists() && !file.delete() && file.exists()) {
                throw IOException("无法删除头像框文件")
            }
            synchronized(lock) {
                val current = mutableState.value
                val removedIndex = current.frames.indexOfFirst { it.id == id }
                if (removedIndex < 0) return@synchronized
                val remaining = current.frames.filterNot { it.id == id }
                val selectedId = if (current.selectedId == id) {
                    remaining.getOrNull(removedIndex)?.id ?: remaining.lastOrNull()?.id
                } else {
                    current.selectedId?.takeIf { selected -> remaining.any { it.id == selected } }
                }
                val updated = AvatarFrameState(remaining, selectedId)
                persistLocked(updated)
                mutableState.value = updated
            }
        }
    }

    private fun mutate(mutation: PendingMutation) {
        synchronized(lock) {
            if (!initialized) {
                pendingMutations += mutation
                return
            }
            val updated = applyMutationLocked(mutableState.value, mutation)
            if (updated != mutableState.value) {
                persistLocked(updated)
                mutableState.value = updated
            }
        }
    }

    private fun applyMutationLocked(
        current: AvatarFrameState,
        mutation: PendingMutation
    ): AvatarFrameState = when (mutation) {
        is PendingMutation.Select -> {
            if (mutation.id == null || current.frames.any { it.id == mutation.id }) {
                current.copy(selectedId = mutation.id)
            } else current
        }
        is PendingMutation.Rename -> current.copy(
            frames = current.frames.map { frame ->
                if (frame.id == mutation.id) frame.copy(name = mutation.name) else frame
            }
        )
        is PendingMutation.SetScale -> current.copy(
            frames = current.frames.map { frame ->
                if (frame.id == mutation.id) frame.copy(scale = mutation.scale) else frame
            }
        )
    }

    private fun loadState(): AvatarFrameState {
        val json = prefs.getString(KEY_STATE, null) ?: return AvatarFrameState()
        return try {
            val rootObject = JSONObject(json)
            val framesJson = rootObject.optJSONArray("frames") ?: JSONArray()
            val loadedFrames = mutableListOf<AvatarFrameResource>()
            val seenIds = mutableSetOf<String>()
            for (index in 0 until framesJson.length()) {
                val item = framesJson.optJSONObject(index) ?: continue
                val id = item.optString("id").takeIf { UUID_PATTERN.matches(it) } ?: continue
                val fileName = item.optString("fileName")
                if (!FILE_NAME_PATTERN.matches(fileName) || !seenIds.add(id)) continue
                val frame = AvatarFrameResource(
                    id = id,
                    name = item.optString("name").take(120).ifBlank { "头像框" },
                    fileName = fileName,
                    width = item.optInt("width", 0),
                    height = item.optInt("height", 0),
                    scale = item.optDouble("scale", DEFAULT_SCALE.toDouble())
                        .toFloat()
                        .let { if (it.isFinite()) it.coerceIn(MIN_SCALE, MAX_SCALE) else DEFAULT_SCALE }
                )
                val imageFile = fileFor(frame)
                if (!imageFile.isFile) continue
                loadedFrames += frame
            }
            val requestedSelection = rootObject.optString("selectedId").takeIf { it != "null" }
            AvatarFrameState(
                frames = loadedFrames,
                selectedId = requestedSelection?.takeIf { selected -> loadedFrames.any { it.id == selected } }
            )
        } catch (_: Exception) {
            AvatarFrameState()
        }
    }

    private fun persistLocked(value: AvatarFrameState) {
        val framesJson = JSONArray()
        value.frames.forEach { frame ->
            framesJson.put(
                JSONObject()
                    .put("id", frame.id)
                    .put("name", frame.name)
                    .put("fileName", frame.fileName)
                    .put("width", frame.width)
                    .put("height", frame.height)
                    .put("scale", frame.scale.takeIf { it.isFinite() }?.coerceIn(MIN_SCALE, MAX_SCALE) ?: DEFAULT_SCALE)
            )
        }
        val json = JSONObject()
            .put("frames", framesJson)
            .put("selectedId", value.selectedId ?: JSONObject.NULL)
            .toString()
        prefs.edit().putString(KEY_STATE, json).apply()
    }

    private fun readDisplayName(uri: Uri): String {
        val providedName = try {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
        return providedName
            ?.substringAfterLast('/')
            ?.trim()
            ?.filterNot { it.isISOControl() }
            ?.take(120)
            ?.takeIf { it.isNotBlank() }
            ?: "头像框"
    }

    private suspend fun copyToPrivateFile(uri: Uri, destination: File) {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException("无法读取所选图片")
        input.use { source ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val count = source.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_FILE_BYTES) throw IOException("图片文件不能超过 10 MiB")
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
                if (total == 0L) throw IOException("图片文件为空")
            }
        }
    }

    private suspend fun inspectImage(file: File): ImageInfo {
        if (file.length() > MAX_FILE_BYTES) throw IOException("图片文件不能超过 10 MiB")
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        FileInputStream(file).use { input -> BitmapFactory.decodeStream(BufferedInputStream(input), null, options) }
        val mimeType = options.outMimeType
        if (mimeType != MIME_PNG && mimeType != MIME_WEBP) {
            throw IOException("仅支持静态 PNG 或 WebP 图片")
        }
        val width = options.outWidth
        val height = options.outHeight
        if (width <= 0 || height <= 0) throw IOException("图片无法解码")
        if (maxOf(width, height) > MAX_DIMENSION) throw IOException("图片最长边不能超过 $MAX_DIMENSION 像素")
        if (width.toLong() * height.toLong() > MAX_PIXELS) throw IOException("图片总像素不能超过 $MAX_PIXELS")
        if (isAnimated(file, mimeType)) throw IOException("不支持动态图片")

        coroutineContext.ensureActive()
        val decoded = BitmapFactory.decodeFile(file.absolutePath)
            ?: throw IOException("图片无法解码")
        try {
            if (decoded.width != width || decoded.height != height) throw IOException("图片尺寸校验失败")
        } finally {
            decoded.recycle()
        }
        return ImageInfo(mimeType, width, height)
    }

    private fun isAnimated(file: File, mimeType: String): Boolean = when (mimeType) {
        MIME_PNG -> hasApngAnimationChunk(file)
        MIME_WEBP -> hasWebpAnimationChunk(file)
        else -> true
    }

    private fun hasApngAnimationChunk(file: File): Boolean {
        RandomAccessFile(file, "r").use { input ->
            if (input.length() < 8) return false
            input.seek(8)
            while (input.filePointer + 8 <= input.length()) {
                val length = input.readInt().toLong() and 0xffffffffL
                val type = ByteArray(4)
                input.readFully(type)
                if (String(type, Charsets.US_ASCII) == "acTL") return true
                val next = input.filePointer + length + 4L
                if (next > input.length() || next <= input.filePointer) return false
                input.seek(next)
            }
        }
        return false
    }

    private fun hasWebpAnimationChunk(file: File): Boolean {
        RandomAccessFile(file, "r").use { input ->
            if (input.length() < 12) return false
            input.seek(12)
            while (input.filePointer + 8 <= input.length()) {
                val typeBytes = ByteArray(4)
                input.readFully(typeBytes)
                val type = String(typeBytes, Charsets.US_ASCII)
                val size = readLittleEndianUInt(input)
                val payloadStart = input.filePointer
                val payloadEnd = payloadStart + size
                if (payloadEnd > input.length() || payloadEnd < payloadStart) return false
                if (type == "ANIM" || type == "ANMF") return true
                if (type == "VP8X" && size > 0) {
                    input.seek(payloadStart)
                    if ((input.readUnsignedByte() and WEBP_ANIMATION_FLAG) != 0) return true
                }
                input.seek(payloadEnd + (size and 1L))
            }
        }
        return false
    }

    private fun readLittleEndianUInt(input: RandomAccessFile): Long {
        val b0 = input.readUnsignedByte().toLong()
        val b1 = input.readUnsignedByte().toLong()
        val b2 = input.readUnsignedByte().toLong()
        val b3 = input.readUnsignedByte().toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private data class ImageInfo(val mimeType: String, val width: Int, val height: Int)

    private sealed interface PendingMutation {
        data class Select(val id: String?) : PendingMutation
        data class Rename(val id: String, val name: String) : PendingMutation
        data class SetScale(val id: String, val scale: Float) : PendingMutation
    }

    companion object {
        const val MIN_SCALE = 0.75f
        const val MAX_SCALE = 3f
        const val DEFAULT_SCALE = 1.8f

        private const val PREFS_NAME = "avatar_frame_store"
        private const val KEY_STATE = "state_json"
        private const val DIRECTORY_NAME = "avatar_frames"
        private const val MAX_FRAMES = 50
        private const val MAX_FILE_BYTES = 10L * 1024L * 1024L
        private const val MAX_DIMENSION = 2048
        private const val MAX_PIXELS = 4_194_304L
        private const val COPY_BUFFER_SIZE = 16 * 1024
        private const val MIME_PNG = "image/png"
        private const val MIME_WEBP = "image/webp"
        private const val WEBP_ANIMATION_FLAG = 0x02
        private val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
        private val FILE_NAME_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.(png|webp)")

        @Volatile
        private var instance: AvatarFrameStore? = null

        fun getInstance(context: Context): AvatarFrameStore = instance ?: synchronized(this) {
            instance ?: AvatarFrameStore(context.applicationContext).also { instance = it }
        }
    }
}
