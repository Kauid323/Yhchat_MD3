package com.yhchat.canary.data.local

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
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
import java.util.UUID
import kotlin.coroutines.coroutineContext

data class AvatarFrameResource(
    val id: String,
    val name: String,
    val fileName: String,
    val width: Int,
    val height: Int,
    val scale: Float = 1.8f,
    /** Translation in avatar-diameter units, so previews and chat use the same relative placement. */
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotationDegrees: Float = 0f,
    /** Fraction removed from each edge of the original frame canvas, without resampling it. */
    val cropInset: Float = 0f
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
                        val suffix = extensionForMime(info.mimeType)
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
        if (!scale.isFinite()) return
        mutate(PendingMutation.SetScale(id, scale.coerceIn(MIN_SCALE, MAX_SCALE)))
    }

    fun setTransform(id: String, scale: Float, offsetX: Float, offsetY: Float, rotationDegrees: Float, cropInset: Float) {
        if (!scale.isFinite() || !offsetX.isFinite() || !offsetY.isFinite() || !rotationDegrees.isFinite() || !cropInset.isFinite()) return
        mutate(PendingMutation.SetTransform(
            id = id,
            scale = scale.coerceIn(MIN_SCALE, MAX_SCALE),
            offsetX = offsetX.coerceIn(-MAX_OFFSET, MAX_OFFSET),
            offsetY = offsetY.coerceIn(-MAX_OFFSET, MAX_OFFSET),
            rotationDegrees = normalizeRotation(rotationDegrees),
            cropInset = cropInset.coerceIn(0f, MAX_CROP_INSET)
        ))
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
        is PendingMutation.SetTransform -> current.copy(
            frames = current.frames.map { frame ->
                if (frame.id == mutation.id) frame.copy(
                    scale = mutation.scale,
                    offsetX = mutation.offsetX,
                    offsetY = mutation.offsetY,
                    rotationDegrees = mutation.rotationDegrees,
                    cropInset = mutation.cropInset
                ) else frame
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
                        .let { if (it.isFinite()) it.coerceIn(MIN_SCALE, MAX_SCALE) else DEFAULT_SCALE },
                    offsetX = item.optDouble("offsetX", 0.0).toFloat()
                        .let { if (it.isFinite()) it.coerceIn(-MAX_OFFSET, MAX_OFFSET) else 0f },
                    offsetY = item.optDouble("offsetY", 0.0).toFloat()
                        .let { if (it.isFinite()) it.coerceIn(-MAX_OFFSET, MAX_OFFSET) else 0f },
                    rotationDegrees = normalizeRotation(item.optDouble("rotationDegrees", 0.0).toFloat()),
                    cropInset = item.optDouble("cropInset", 0.0).toFloat()
                        .let { if (it.isFinite()) it.coerceIn(0f, MAX_CROP_INSET) else 0f }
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
                    .put("offsetX", frame.offsetX.takeIf(Float::isFinite)?.coerceIn(-MAX_OFFSET, MAX_OFFSET) ?: 0f)
                    .put("offsetY", frame.offsetY.takeIf(Float::isFinite)?.coerceIn(-MAX_OFFSET, MAX_OFFSET) ?: 0f)
                    .put("rotationDegrees", frame.rotationDegrees.takeIf(Float::isFinite)?.let(::normalizeRotation) ?: 0f)
                    .put("cropInset", frame.cropInset.takeIf(Float::isFinite)?.coerceIn(0f, MAX_CROP_INSET) ?: 0f)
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
        val svg = try {
            inspectSvg(file)
        } catch (_: org.xmlpull.v1.XmlPullParserException) {
            null // Raster files are not XML; let the platform decoder inspect their bytes.
        }
        svg?.let {
            validateDimensions(it.width, it.height)
            return it
        }

        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        FileInputStream(file).use { input -> BitmapFactory.decodeStream(BufferedInputStream(input), null, options) }
        val mimeType = options.outMimeType?.takeIf { it.startsWith("image/", ignoreCase = true) }
            ?: throw IOException("此图片格式无法由系统图片解码器读取")
        val width = options.outWidth
        val height = options.outHeight
        validateDimensions(width, height)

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

    /** SVG is validated without resolving external entities; Coil's registered SVG decoder renders it. */
    private fun inspectSvg(file: File): ImageInfo? {
        val prefix = FileInputStream(file).use { input ->
            val bytes = ByteArray(1024)
            val count = input.read(bytes)
            if (count > 0) String(bytes, 0, count, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t') else ""
        }
        if (!prefix.startsWith("<")) return null
        val parser = Xml.newPullParser()
        parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        FileInputStream(file).use { input ->
            parser.setInput(input, null)
            while (true) {
                when (parser.next()) {
                    org.xmlpull.v1.XmlPullParser.END_DOCUMENT -> return null
                    org.xmlpull.v1.XmlPullParser.START_TAG -> {
                        if (!parser.name.equals("svg", ignoreCase = true)) return null
                        val viewBox = parser.getAttributeValue(null, "viewBox")
                            ?.trim()
                            ?.split(Regex("[,\\s]+"))
                            ?.mapNotNull(String::toFloatOrNull)
                            ?.takeIf { it.size == 4 && it.all(Float::isFinite) }
                        val width = svgDimension(parser.getAttributeValue(null, "width")) ?: viewBox?.get(2)
                        val height = svgDimension(parser.getAttributeValue(null, "height")) ?: viewBox?.get(3)
                        val pixelWidth = width?.takeIf { it > 0f && it <= MAX_DIMENSION }?.let { kotlin.math.ceil(it).toInt() }
                            ?: throw IOException("SVG 缺少有效的宽度或 viewBox")
                        val pixelHeight = height?.takeIf { it > 0f && it <= MAX_DIMENSION }?.let { kotlin.math.ceil(it).toInt() }
                            ?: throw IOException("SVG 缺少有效的高度或 viewBox")
                        return ImageInfo(MIME_SVG, pixelWidth, pixelHeight)
                    }
                }
            }
        }
        return null
    }

    private fun svgDimension(value: String?): Float? = value
        ?.trim()
        ?.removeSuffix("px")
        ?.toFloatOrNull()
        ?.takeIf { it.isFinite() && it > 0f }

    private fun validateDimensions(width: Int, height: Int) {
        if (width <= 0 || height <= 0) throw IOException("图片无法解码")
        if (maxOf(width, height) > MAX_DIMENSION) throw IOException("图片最长边不能超过 $MAX_DIMENSION 像素")
        if (width.toLong() * height.toLong() > MAX_PIXELS) throw IOException("图片总像素不能超过 $MAX_PIXELS")
    }

    private fun extensionForMime(mimeType: String): String {
        val subtype = mimeType.substringAfter('/', "").substringBefore(';').lowercase(java.util.Locale.ROOT)
        return when (subtype) {
            "jpeg", "pjpeg" -> "jpg"
            "x-ms-bmp", "bmp" -> "bmp"
            "svg+xml" -> "svg"
            else -> subtype.filter { it in 'a'..'z' || it in '0'..'9' }
                .take(12)
                .takeIf { it.length >= 2 }
                ?: "img"
        }
    }

    private data class ImageInfo(val mimeType: String, val width: Int, val height: Int)

    private sealed interface PendingMutation {
        data class Select(val id: String?) : PendingMutation
        data class Rename(val id: String, val name: String) : PendingMutation
        data class SetScale(val id: String, val scale: Float) : PendingMutation
        data class SetTransform(
            val id: String,
            val scale: Float,
            val offsetX: Float,
            val offsetY: Float,
            val rotationDegrees: Float,
            val cropInset: Float
        ) : PendingMutation
    }

    companion object {
        const val MIN_SCALE = 0.75f
        const val MAX_SCALE = 3f
        const val DEFAULT_SCALE = 1.8f
        const val MAX_OFFSET = 2f
        const val MAX_CROP_INSET = 0.4f

        private fun normalizeRotation(degrees: Float): Float {
            if (!degrees.isFinite()) return 0f
            val wrapped = (degrees + 180f) % 360f
            return (if (wrapped < 0f) wrapped + 360f else wrapped) - 180f
        }

        private const val PREFS_NAME = "avatar_frame_store"
        private const val KEY_STATE = "state_json"
        private const val DIRECTORY_NAME = "avatar_frames"
        private const val MAX_FRAMES = 50
        private const val MAX_FILE_BYTES = 10L * 1024L * 1024L
        private const val MAX_DIMENSION = 2048
        private const val MAX_PIXELS = 4_194_304L
        private const val COPY_BUFFER_SIZE = 16 * 1024
        private const val MIME_SVG = "image/svg+xml"
        private val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
        private val FILE_NAME_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.[a-z0-9]{2,12}")

        @Volatile
        private var instance: AvatarFrameStore? = null

        fun getInstance(context: Context): AvatarFrameStore = instance ?: synchronized(this) {
            instance ?: AvatarFrameStore(context.applicationContext).also { instance = it }
        }
    }
}
