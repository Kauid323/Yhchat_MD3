package com.yhchat.oldchat.miniapp

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipFile

internal data class MiniPackage(
    val id: String,
    val name: String,
    val version: Int,
    val versionName: String,
    val entry: String,
    val dir: File,
    val icon: File?,
    val description: String
)

/** Blocking operations. The caller owns the input stream and should use Dispatchers.IO. */
internal class MiniPackages(context: Context, account: String) {
    private val root: File

    init {
        require(account.isNotBlank()) { "缺少旧聊账号" }
        val key = MessageDigest.getInstance("SHA-256").digest(account.toByteArray())
            .joinToString("") { "%02x".format(it) }
        root = File(context.filesDir, "oldchat/miniapps/$key")
    }

    fun install(input: InputStream): MiniPackage = synchronized(lock) {
        recover()
        val stage = File(root, ".stage")
        check(stage.mkdir()) { "无法创建小程序临时目录" }
        try {
            val archive = File(stage, "package.cip")
            val buffer = ByteArray(8192)
            archive.outputStream().use { copyLimited(input, it, buffer, MAX_FILE) }
            val content = File(stage, "content")
            check(content.mkdir())
            ZipFile(archive).use { extract(it, content, buffer) }
            val pkg = manifest(content)
            val target = File(root, pkg.id)
            val previous = File(root, ".previous-${pkg.id}")
            if (target.exists()) {
                val current = manifest(target)
                require(current.id == pkg.id && pkg.version >= current.version) { "不能安装较低版本的小程序" }
                check(target.renameTo(previous)) { "无法备份旧版本" }
            }
            if (!content.renameTo(target)) {
                if (previous.exists()) check(previous.renameTo(target)) { "无法恢复旧版本，请重新打开小程序列表" }
                error("无法安装小程序")
            }
            if (previous.exists()) previous.deleteRecursively()
            pkg.copy(dir = target, icon = pkg.icon?.let { File(target, it.relativeTo(content).path) })
        } finally {
            stage.deleteRecursively()
        }
    }

    fun installed(): List<MiniPackage> = synchronized(lock) {
        recover()
        root.listFiles().orEmpty().mapNotNull { dir ->
            if (!dir.isDirectory || !validId(dir.name)) return@mapNotNull null
            try {
                manifest(dir).takeIf { it.id == dir.name }
            } catch (_: Exception) {
                null // A damaged package should not hide the remaining apps.
            }
        }.sortedWith(compareBy({ it.name }, { it.id }))
    }

    fun remove(pkg: MiniPackage) = synchronized(lock) {
        require(validId(pkg.id))
        val target = File(root, pkg.id)
        require(pkg.dir == target) { "小程序不属于当前账号" }
        recover()
        if (target.exists()) {
            val trash = File(root, ".removed")
            check(target.renameTo(trash)) { "无法卸载小程序" }
            check(trash.deleteRecursively()) { "无法清理已卸载的小程序" }
        }
    }

    // The presence of the target is the commit marker after a process interruption.
    private fun recover() {
        check(root.isDirectory || root.mkdirs()) { "无法创建小程序目录" }
        for (file in checkNotNull(root.listFiles())) {
            when {
                file.name == ".stage" || file.name == ".removed" -> check(file.deleteRecursively())
                file.name.startsWith(".previous-") -> {
                    val id = file.name.removePrefix(".previous-")
                    if (!validId(id)) continue
                    val target = File(root, id)
                    if (target.exists()) check(file.deleteRecursively()) else check(file.renameTo(target))
                }
            }
        }
    }

    private fun extract(zip: ZipFile, content: File, buffer: ByteArray) {
        require(zip.size() in 1..4096) { "小程序包为空或条目超过 4096 个" }
        val names = HashSet<String>()
        val files = zip.entries().asSequence().filter { entry ->
            val name = entry.name.removeSuffix("/")
            require(validPath(name) && names.add(name)) { "小程序包内路径非法或重复" }
            !entry.isDirectory && "__MACOSX" !in name.split('/') && name.substringAfterLast('/') != ".DS_Store"
        }.toList()
        val prefix = if (files.any { it.name == MANIFEST }) "" else {
            val first = files.firstOrNull()?.name ?: error("小程序包为空")
            val parent = first.substringBefore('/') + "/"
            require(files.all { it.name.startsWith(parent) } && files.any { it.name == parent + MANIFEST }) {
                "小程序包根目录缺少 manifest.json"
            }
            parent
        }
        var remaining = MAX_TOTAL
        for (entry in files) {
            val path = entry.name.removePrefix(prefix)
            require(path.substringAfterLast('.', "").lowercase() in EXTENSIONS) { "不支持的文件类型：$path" }
            val limit = minOf(remaining, if (path == MANIFEST) MAX_MANIFEST else MAX_FILE)
            require(entry.size in 0L..limit) { "小程序解压大小超过限制" }
            val file = File(content, path)
            val parent = checkNotNull(file.parentFile)
            check(parent.isDirectory || parent.mkdirs()) { "小程序包内路径冲突" }
            check(file.createNewFile()) { "小程序包内文件重复" }
            val crc = CRC32()
            val bytes = zip.getInputStream(entry).use { source ->
                file.outputStream().use { copyLimited(source, it, buffer, limit, crc) }
            }
            require(bytes == entry.size && crc.value == entry.crc) { "小程序文件损坏：$path" }
            remaining -= bytes
        }
    }

    private fun copyLimited(input: InputStream, out: OutputStream, buffer: ByteArray, limit: Long, crc: CRC32? = null): Long {
        var bytes = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return bytes
            bytes += count
            require(bytes <= limit) { "小程序包或解压文件超过大小限制" }
            crc?.update(buffer, 0, count)
            out.write(buffer, 0, count)
        }
    }

    private fun manifest(dir: File): MiniPackage {
        val file = File(dir, MANIFEST)
        require(file.isFile && file.length() in 1L..MAX_MANIFEST) { "小程序清单无效" }
        val json = JSONObject(file.readText().removePrefix("\uFEFF"))
        val id = json.opt("id") as? String ?: error("缺少小程序 ID")
        require(validId(id)) { "小程序 ID 无效" }
        val name = (json.opt("name") as? String).orEmpty().trim().take(40)
        require(name.isNotEmpty()) { "缺少小程序名称" }
        val version = if (json.has("version")) json.get("version").toString().toIntOrNull() else 1
        require(version != null && version > 0) { "小程序版本必须为正整数" }
        val entry = json.optString("entry", "main.lua")
        require(validPath(entry) && entry.endsWith(".lua", true) && File(dir, entry).isFile) { "小程序入口无效" }
        val iconPath = json.optString("icon").ifBlank { json.optString("icon_url") }
        val icon = iconPath.takeIf { validPath(it) && it.substringAfterLast('.').lowercase() in ICONS }
            ?.let { File(dir, it) }?.takeIf { it.isFile && it.length() in 1L..524288L && validImage(it) }
        return MiniPackage(
            id, name, version, json.optString("version_name").take(24).ifBlank { "v$version" },
            entry, dir, icon, json.optString("description").take(300)
        )
    }

    private fun validImage(file: File): Boolean {
        val header = ByteArray(12)
        val size = file.inputStream().use { it.read(header) }
        if (size < 3) return false
        val magic = String(header, 0, size, Charsets.ISO_8859_1)
        return when (file.extension.lowercase()) {
            "png" -> magic.startsWith("\u0089PNG\r\n\u001a\n")
            "jpg", "jpeg" -> magic.startsWith("\u00ff\u00d8\u00ff")
            "webp" -> magic.startsWith("RIFF") && magic.startsWith("WEBP", 8)
            "gif" -> magic.startsWith("GIF87a") || magic.startsWith("GIF89a")
            else -> false
        }
    }

    private fun validId(id: String) = ID.matches(id) && ".." !in id

    private fun validPath(path: String) = '\\' !in path && '\u0000' !in path && ".." !in path &&
        !path.substringBefore('/').endsWith(':') && path.split('/').none { it.isEmpty() || it == "." }

    private companion object {
        val lock = Any()
        val ID = Regex("[a-z0-9_-][a-z0-9_.-]{0,63}")
        const val MANIFEST = "manifest.json"
        const val MAX_FILE = 16L * 1024 * 1024
        const val MAX_TOTAL = 48L * 1024 * 1024
        const val MAX_MANIFEST = 1024L * 1024
        val ICONS = setOf("png", "jpg", "jpeg", "webp", "gif")
        val EXTENSIONS = ICONS + setOf(
            "lua", "json", "txt", "md", "csv", "xml", "bmp", "svg", "ttf", "otf", "html", "htm", "css", "js",
            "mp3", "ogg", "wav", "m4a", "aac", "mid", "bin", "dat", "wasm", "obj", "glsl", "vert", "frag"
        )
    }
}
