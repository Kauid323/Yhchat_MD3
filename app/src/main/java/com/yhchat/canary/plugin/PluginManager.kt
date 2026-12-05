package com.yhchat.canary.plugin

import android.content.Context
import android.net.Uri
import com.yhchat.canary.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

/** ZIP import and persisted enable state for unmodified Murexide Lua packages. */
object PluginManager {
    private val _manifests = MutableStateFlow<List<PluginManifest>>(emptyList())
    val manifests = _manifests.asStateFlow()
    private val _functions = MutableStateFlow<List<PluginPage>>(emptyList())
    val functions = _functions.asStateFlow()
    @Volatile private var initialized = false

    @Synchronized
    fun init(context: Context, loadedPlugins: List<Plugin>? = null) {
        if (initialized) return
        reload(context, loadedPlugins = loadedPlugins)
        initialized = true
        PluginDispatcher.dispatchAppEvent(context, "onLaunched")
    }

    fun reload(
        context: Context,
        changedPluginId: String? = null,
        restoreActivity: Boolean = true,
        loadedPlugins: List<Plugin>? = null
    ) {
        LuaPluginDataStorage.getInstance(context).invalidate(changedPluginId)
        val previous = PluginSession.allPlugins().associateBy { it.manifest.id }
        val plugins = (loadedPlugins ?: PluginLoader.load(context)).map { plugin ->
            if (changedPluginId != null && plugin.manifest.id != changedPluginId && plugin.manifest.enabled)
                previous[plugin.manifest.id] ?: plugin else plugin
        }
        val enabled = plugins.filter { it.manifest.enabled }
        PluginSession.update(enabled)
        PluginScripts.invalidateStaleSessions()
        _manifests.value = plugins.map { it.manifest }
        _functions.value = enabled.flatMap { it.pages }
        if (restoreActivity) {
            PluginDispatcher.refreshActivityPlugins(enabled.filter { previous[it.manifest.id] !== it }.map { it.manifest.id }.toSet())
        }
    }

    fun copyImport(context: Context, uri: Uri): File {
        val destination = File.createTempFile("murexide-import-", ".zip", context.cacheDir)
        try {
            checkNotNull(context.contentResolver.openInputStream(uri)) { "无法读取插件包" }.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 32L * 1024 * 1024) { "插件包超过 32MB" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            return destination
        } catch (error: Throwable) {
            destination.delete()
            throw error
        }
    }

    fun inspect(zipFile: File): PluginManifest = ZipFile(zipFile).use { zip ->
        val entry = requireNotNull(zip.getEntry("manifest.json")) { "插件包根目录缺少 manifest.json" }
        val bytes = zip.getInputStream(entry).use { it.readBytesLimited(256 * 1024) }
        val meta = JSONObject(bytes.toString(Charsets.UTF_8))
        val id = meta.getString("id")
        require(validId(id)) { "插件 id 格式无效" }
        PluginManifest(id, meta.optString("name", id), meta.optString("author"), meta.optString("description"),
            meta.optInt("version", 1), meta.optInt("minVersion", 0), meta.optBoolean("enabled", true),
            meta.optJSONArray("permissions")?.let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() }.orEmpty())
    }

    fun install(context: Context, zipFile: File): Result<Unit> = runCatching {
        val manifest = inspect(zipFile)
        require(manifest.minVersion <= 0 || BuildConfig.VERSION_CODE >= manifest.minVersion) {
            "需要应用版本 ${manifest.minVersion}，当前 ${BuildConfig.VERSION_CODE}"
        }
        val root = File(context.filesDir, "lua_plugins").apply { mkdirs() }.canonicalFile
        val destination = File(root, manifest.id)
        val stage = File(root, ".install-${UUID.randomUUID()}").apply { mkdirs() }
        val backup = File(root, ".backup-${UUID.randomUUID()}")
        try {
            ZipFile(zipFile).use { zip ->
                var total = 0L
                var count = 0
                val paths = hashSetOf<String>()
                zip.entries().asSequence().forEach { entry ->
                    require(++count <= 2048) { "插件文件数超过 2048" }
                    val target = File(stage, entry.name).canonicalFile
                    require(!entry.name.startsWith("/") && target.path.startsWith(stage.canonicalPath + File.separator)) { "插件包含非法路径" }
                    require(paths.add(target.path)) { "插件包含重复路径" }
                    if (entry.isDirectory) { target.mkdirs(); return@forEach }
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val size = input.read(buffer)
                                if (size < 0) break
                                total += size
                                require(total <= 32L * 1024 * 1024) { "解压后超过 32MB" }
                                output.write(buffer, 0, size)
                            }
                        }
                    }
                }
            }
            // A replacement uses the new package's enabled state and data, as in Murexide.
            // Stage extraction first so an invalid archive cannot erase the installed plugin.
            if (destination.exists()) check(destination.renameTo(backup)) { "无法备份旧插件" }
            if (!stage.renameTo(destination)) {
                if (backup.exists()) backup.renameTo(destination)
                error("无法安装插件")
            }
            reload(context, manifest.id, restoreActivity = false)
            require(_manifests.value.any { it.id == manifest.id }) { "插件加载失败，manifest.json 格式错误" }
            PluginLoader.executeInstalledScript(context, manifest.id, destination)
            PluginDispatcher.refreshActivityPlugins(setOf(manifest.id))
        } finally {
            stage.deleteRecursively()
            if (destination.isDirectory) backup.deleteRecursively()
        }
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        require(validId(id))
        val file = File(context.filesDir, "lua_plugins/$id/manifest.json")
        val meta = JSONObject(file.readText()).put("enabled", enabled)
        val atomic = android.util.AtomicFile(file)
        val stream = atomic.startWrite()
        try { stream.write(meta.toString(2).toByteArray()); atomic.finishWrite(stream) }
        catch (error: Throwable) { atomic.failWrite(stream); throw error }
        reload(context, id)
    }

    fun uninstall(context: Context, id: String) {
        require(validId(id))
        val root = File(context.filesDir, "lua_plugins").canonicalFile
        val directory = File(root, id).canonicalFile
        require(directory.parentFile == root)
        LuaPluginDataStorage.getInstance(context).invalidate(id)
        PluginSession.clearPlugin(id)
        PluginScripts.enqueue(context.applicationContext, id) {
            PluginCallTraceStorage.getInstance(context).clear(id)
        }
        check(directory.deleteRecursively()) { "删除插件失败" }
        reload(context, id)
    }

    fun pluginDirSize(context: Context, id: String): Long {
        require(validId(id))
        val directory = File(context.filesDir, "lua_plugins/$id")
        if (!directory.exists()) return 0L
        return directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun pluginById(id: String): Plugin? = PluginSession.findPlugin(id)

    fun manifestForEntry(entryId: String): String? = PluginSession.allPlugins()
        .firstOrNull { plugin -> plugin.pages.any { it.id == entryId } }?.manifest?.id

    fun scanZipForReplace(zipFile: File): Boolean = runCatching {
        manifestById(inspect(zipFile).id) != null
    }.getOrDefault(false)

    fun manifestById(id: String): PluginManifest? = _manifests.value.firstOrNull { it.id == id }
    fun entryById(id: String): PluginPage? = _functions.value.firstOrNull { it.id == id }
    private fun validId(id: String) = id.matches(Regex("[A-Za-z0-9_][A-Za-z0-9_.-]*"))
    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= limit) { "manifest.json 过大" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}
