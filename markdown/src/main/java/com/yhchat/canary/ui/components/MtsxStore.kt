package com.yhchat.canary.ui.components

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import androidx.core.util.writeBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

class MtsxEntry internal constructor(
    val id: String,
    val source: String,
    val enabled: Boolean,
    internal val engine: MtsxEngine
) {
    val name get() = engine.name
    val extensions get() = engine.extensions
}

internal fun List<MtsxEntry>.resolveSyntax(label: String): MtsxEngine? {
    val key = label.trim()
    if (key.isEmpty()) return null
    val suffix = key.removePrefix(".")
    return firstOrNull { it.enabled && it.name.equals(key, true) }?.engine
        ?: firstOrNull { entry -> entry.enabled && entry.extensions.any {
            it.removePrefix(".").equals(suffix, true)
        } }?.engine
}

object MtsxStore {
    private const val MAX_BYTES = 512 * 1024
    private val mutex = Mutex()
    private val state = MutableStateFlow<List<MtsxEntry>>(emptyList())
    val entries = state.asStateFlow()
    @Volatile private var loaded = false

    private fun storage(context: Context) = AtomicFile(File(context.filesDir, "mtsx-v1.json"))

    suspend fun load(context: Context) {
        if (loaded) return
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (loaded) return@withLock
                val json = try {
                    storage(context).readFully().decodeToString()
                } catch (_: FileNotFoundException) { "[]" }
                val array = JSONArray(json)
                state.value = List(array.length()) { index ->
                    val item = array.getJSONObject(index)
                    val source = item.getString("source")
                    MtsxEntry(item.getString("id"), source, item.getBoolean("enabled"), MtsxEngine(source))
                }
                loaded = true
            }
        }
    }

    private suspend fun update(context: Context, change: (List<MtsxEntry>) -> List<MtsxEntry>) {
        load(context)
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val next = change(state.value)
                val array = JSONArray()
                for (entry in next) {
                    array.put(JSONObject().put("id", entry.id).put("source", entry.source).put("enabled", entry.enabled))
                }
                storage(context).writeBytes(array.toString().encodeToByteArray())
                state.value = next
            }
        }
    }

    suspend fun importFile(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "请从文件选择器导入" }
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        require(name == null || name.endsWith(".mtsx", true)) { "请选择 .mtsx 文件" }
        val data = ByteArrayOutputStream()
        checkNotNull(resolver.openInputStream(uri)) { "无法打开文件" }.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(data.size() + count <= MAX_BYTES) { "单个文件不能超过 512 KB" }
                data.write(buffer, 0, count)
            }
        }
        save(context, null, data.toByteArray().decodeToString(throwOnInvalidSequence = true))
    }

    suspend fun save(context: Context, id: String?, source: String) = withContext(Dispatchers.IO) {
        require(source.length <= MAX_BYTES && source.encodeToByteArray().size <= MAX_BYTES) { "单个文件不能超过 512 KB" }
        val text = source.removePrefix("\uFEFF")
        val engine = MtsxEngine(text)
        update(context) { current ->
            val old = current.firstOrNull { it.id == id }
            require(id == null || old != null) { "该语法已删除" }
            require(current.none { it.id != id && it.name.equals(engine.name, true) }) {
                "已存在「${engine.name}」，请点按原条目编辑"
            }
            val entry = MtsxEntry(id ?: UUID.randomUUID().toString(), text, old?.enabled ?: true, engine)
            val next = listOf(entry) + current.filterNot { it.id == id }
            require(next.size <= 100 && next.sumOf { it.source.length } <= 4 * 1024 * 1024) { "语法库容量已满" }
            next
        }
    }

    suspend fun remove(context: Context, id: String) = update(context) { list -> list.filterNot { it.id == id } }

    suspend fun setEnabled(context: Context, id: String, enabled: Boolean) = update(context) { list ->
        list.map { if (it.id == id) MtsxEntry(it.id, it.source, enabled, it.engine) else it }
    }
}
