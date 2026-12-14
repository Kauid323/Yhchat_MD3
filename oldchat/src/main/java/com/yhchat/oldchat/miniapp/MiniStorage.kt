package com.yhchat.oldchat.miniapp

import android.net.Uri
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaString
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.LuaValue.*
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.io.StringWriter
import java.util.Calendar
import java.util.Collections
import java.util.Locale
import java.util.TimeZone
import java.util.WeakHashMap

private const val MIB = 1024 * 1024
private const val MAX_JSON = 4 * MIB
private const val MAX_FILE = 16 * MIB
private const val MAX_TOTAL = 48 * MIB
private const val MAX_FILES = 4096

/** Called on the mini program's single Lua worker. The host owns the per-app root. */
internal fun installMiniStorage(globals: Globals, root: File) = installMiniStorage(globals, root) { null }

/** Only return streams for URIs granted by the picker to this particular mini program. */
internal fun installMiniStorage(globals: Globals, root: File, openPicked: (String) -> InputStream?) {
    val files = PrivateFiles(root.canonicalFile)
    val json = MiniJson()
    globals.set("json", json.library())
    globals.set("storage", files.storage(json))
    globals.set("fs", files.library(json, openPicked))
    globals.set("os", timeLibrary())
}

private fun LuaTable.bind(name: String, block: (Varargs) -> Varargs) {
    set(name, object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = try {
            block(args)
        } catch (e: LuaError) {
            throw e
        } catch (e: Exception) {
            throw LuaError(if (e is IllegalArgumentException) e.message ?: "参数错误" else "$name 操作失败")
        }
    })
}

private fun Varargs.stringAt(index: Int): String {
    require(arg(index).type() == TSTRING) { "参数 $index 必须是字符串" }
    return arg(index).tojstring()
}

private class MiniJson {
    private val arrays = Collections.newSetFromMap(WeakHashMap<LuaTable, Boolean>())

    fun library() = LuaTable().apply {
        bind("array") { a -> a.checktable(1).also { arrays.add(it) } }
        bind("encode") { a -> valueOf(encode(a.arg1(), a.optboolean(2, false))) }
        bind("decode") { a ->
            try {
                if (a.arg1().type() == TSTRING && a.arg1().rawlen() <= MAX_JSON) decode(a.stringAt(1)) else NIL
            } catch (_: Exception) { NIL }
        }
    }

    fun encode(value: LuaValue, pretty: Boolean = false): String {
        val out = StringWriter()
        val writer = JsonWriter(out).apply {
            isLenient = true // Android's strict writer requires an object or array at the root.
            if (pretty) setIndent("  ")
        }
        var remaining = 100_000
        val active = HashSet<LuaTable>()
        fun write(v: LuaValue, depth: Int) {
            require(--remaining >= 0 && out.buffer.length <= MAX_JSON) { "JSON 过大" }
            when (v.type()) {
                TSTRING -> {
                    require(v.rawlen() <= MAX_JSON) { "字符串过长" }
                    writer.value(v.tojstring())
                }
                TNUMBER -> {
                    val number = v.todouble()
                    when {
                        !number.isFinite() -> writer.nullValue()
                        v.isint() -> writer.value(v.tolong())
                        else -> writer.value(number)
                    }
                }
                TBOOLEAN -> writer.value(v.toboolean())
                TTABLE -> {
                    val t = v.checktable()
                    require(depth < 64 && active.add(t)) { "表嵌套过深或循环引用" }
                    val keys = t.keys()
                    require(keys.size <= remaining) { "JSON 过大" }
                    val array = if (keys.isEmpty()) t in arrays else keys.all {
                        it.type() == TNUMBER && it.isint() && it.toint() in 1..keys.size
                    }
                    if (array) {
                        writer.beginArray()
                        for (i in 1..keys.size) write(t.rawget(i), depth + 1)
                        writer.endArray()
                    } else {
                        writer.beginObject()
                        for (key in keys) {
                            require(key.type() != TSTRING || key.rawlen() <= MAX_JSON) { "键过长" }
                            writer.name(key.tojstring())
                            write(t.rawget(key), depth + 1)
                        }
                        writer.endObject()
                    }
                    active.remove(t)
                }
                else -> writer.nullValue()
            }
        }
        write(value, 0)
        writer.close()
        require(out.buffer.length <= MAX_JSON) { "JSON 过大" }
        return out.toString()
    }

    fun decode(text: String): LuaValue {
        require(text.length <= MAX_JSON)
        // Wrap primitives to keep the reader strict on all supported Android releases.
        val reader = JsonReader(StringReader("[$text]"))
        var remaining = 100_000
        fun read(depth: Int): LuaValue {
            require(--remaining >= 0)
            return when (reader.peek()) {
                JsonToken.BEGIN_OBJECT -> {
                    require(depth < 64)
                    reader.beginObject()
                    val table = LuaTable()
                    while (reader.hasNext()) table.rawset(valueOf(reader.nextName()), read(depth + 1))
                    reader.endObject()
                    table
                }
                JsonToken.BEGIN_ARRAY -> {
                    require(depth < 64)
                    reader.beginArray()
                    val table = LuaTable()
                    arrays.add(table)
                    var index = 1
                    while (reader.hasNext()) table.rawset(index++, read(depth + 1))
                    reader.endArray()
                    table
                }
                JsonToken.NUMBER -> valueOf(reader.nextDouble().also { require(it.isFinite()) })
                JsonToken.BOOLEAN -> valueOf(reader.nextBoolean())
                JsonToken.STRING -> valueOf(reader.nextString())
                JsonToken.NULL -> { reader.nextNull(); NIL }
                else -> throw IllegalArgumentException("无效 JSON")
            }
        }
        reader.beginArray()
        val result = read(0)
        reader.endArray()
        require(reader.peek() == JsonToken.END_DOCUMENT)
        reader.close()
        return result
    }
}

private class PrivateFiles(private val root: File) {
    private val data = File(root, "data")
    private val prefs = File(root, "storage.json")
    private val staging = File(root, ".pending")

    init {
        require(root.mkdirs() || root.isDirectory)
        listOf(data, prefs, staging).forEach { checkEntry(it) }
        require(data.mkdir() || data.isDirectory)
    }

    // Reject links even when the target doesn't exist (canonicalFile alone misses these).
    private fun checkEntry(file: File) {
        try {
            val mode = Os.lstat(file.path).st_mode
            require(OsConstants.S_ISREG(mode) || OsConstants.S_ISDIR(mode)) { "不支持的文件类型" }
        } catch (e: ErrnoException) {
            if (e.errno != OsConstants.ENOENT) throw e
        }
    }

    private fun resolve(path: String): File {
        require(path.length in 1..1024 && '\u0000' !in path && '\\' !in path && ".." !in path) { "无效路径" }
        val parts = path.split('/')
        require(parts.size <= 32 && parts.all { it.isNotEmpty() && it != "." }) { "无效路径" }
        var file = data
        for (part in parts) {
            file = File(file, part)
            checkEntry(file)
        }
        require(file.canonicalPath.startsWith(data.path + File.separator)) { "无效路径" }
        return file
    }

    private fun quota(target: File): Long {
        var count = 0
        var used = 0L
        fun scan(dir: File) {
            for (child in checkNotNull(dir.listFiles())) {
                checkEntry(child)
                count++
                if (child.isDirectory) scan(child) else if (child != target) used += child.length()
            }
        }
        scan(data)
        var entry = target
        while (!entry.exists()) {
            count++
            entry = checkNotNull(entry.parentFile)
        }
        require(count <= MAX_FILES) { "文件数量超限" }
        return minOf(MAX_FILE.toLong(), MAX_TOTAL - used)
    }

    // Commit only after a complete, quota-checked write. No staging files are visible to Lua.
    private fun save(target: File, input: InputStream, append: Boolean = false) {
        val limit = if (target == prefs) MIB.toLong() else quota(target)
        require(!target.isDirectory) { "目标是目录" }
        val parent = checkNotNull(target.parentFile)
        require(parent.mkdirs() || parent.isDirectory) { "无法创建目录" }
        try {
            staging.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var size = 0L
                fun copy(source: InputStream) {
                    while (true) {
                        val n = source.read(buffer)
                        if (n < 0) break
                        size += n
                        require(size <= limit) { "存储容量超限" }
                        output.write(buffer, 0, n)
                    }
                }
                if (append && target.exists()) target.inputStream().use { copy(it) }
                copy(input)
            }
            Os.rename(staging.path, target.path)
        } finally {
            staging.delete()
        }
    }

    fun storage(json: MiniJson): LuaTable {
        fun load(): LuaTable {
            if (!prefs.exists()) return LuaTable()
            require(prefs.length() <= MIB) { "存储容量超限" }
            return json.decode(prefs.readText()).checktable()
        }
        fun put(key: String, value: LuaValue): Varargs {
            val table = load()
            table.rawset(valueOf(key), value)
            val encoded = json.encode(table)
            encoded.byteInputStream().use { save(prefs, it) }
            return NONE
        }
        return LuaTable().apply {
            bind("get") { a -> load().rawget(valueOf(a.stringAt(1))).let { if (it.isnil()) a.arg(2) else it } }
            bind("set") { a -> put(a.stringAt(1), a.arg(2)) }
            bind("remove") { a -> put(a.stringAt(1), NIL) }
            bind("clear") { check(!prefs.exists() || prefs.delete()); NONE }
            bind("all") { load() }
            bind("keys") {
                val result = LuaTable()
                load().keys().forEachIndexed { i, key -> result.rawset(i + 1, key) }
                result
            }
        }
    }

    private fun outcome(failure: LuaValue = FALSE, block: () -> LuaValue): Varargs = try {
        block()
    } catch (e: Exception) {
        val message = if (e is IllegalArgumentException) e.message ?: "参数错误" else "文件操作失败"
        varargsOf(failure, valueOf(message))
    }

    fun library(json: MiniJson, openPicked: (String) -> InputStream?) = LuaTable().apply {
        bind("read") { a -> outcome(NIL) {
            val file = resolve(a.stringAt(1))
            require(file.isFile) { "文件不存在" }
            require(file.length() <= MAX_FILE) { "文件过大" }
            LuaString.valueOf(file.readBytes())
        } }
        for (operation in listOf("write", "append")) {
            bind(operation) { a -> outcome {
                val file = resolve(a.stringAt(1))
                val v = a.arg(2)
                val input = when (v.type()) {
                    TSTRING -> v.checkstring().toInputStream()
                    TTABLE -> json.encode(v).byteInputStream()
                    else -> v.tojstring().byteInputStream()
                }
                input.use { save(file, it, operation == "append") }
                TRUE
            } }
        }
        bind("import") { a ->
            val result = outcome {
                val source = a.stringAt(1)
                val target = resolve(a.stringAt(2))
                val uri = Uri.parse(source)
                val stream = when (uri.scheme) {
                    "file" -> {
                        val path = uri.path.orEmpty()
                        require(path.startsWith(data.path + "/")) { "无效来源" }
                        resolve(path.removePrefix(data.path + "/")).inputStream()
                    }
                    "content" -> openPicked(source)
                    else -> null
                }
                requireNotNull(stream) { "未授权的文件" }.use { save(target, it) }
                TRUE
            }
            if (a.arg(3).isfunction()) { a.arg(3).invoke(result); NONE } else result
        }
        bind("exists") { a -> outcome { valueOf(resolve(a.stringAt(1)).exists()) } }
        bind("size") { a -> outcome(ZERO) { valueOf(resolve(a.stringAt(1)).length().toDouble()) } }
        bind("path") { a -> outcome(NIL) { valueOf(Uri.fromFile(resolve(a.stringAt(1))).toString()) } }
        bind("mkdir") { a -> outcome {
            val file = resolve(a.stringAt(1))
            quota(file)
            valueOf(file.mkdirs())
        } }
        bind("delete") { a -> outcome {
            fun remove(file: File) {
                checkEntry(file)
                if (file.isDirectory) checkNotNull(file.listFiles()).forEach { remove(it) }
                check(file.delete())
            }
            val file = resolve(a.stringAt(1))
            val existed = file.exists()
            if (existed) remove(file)
            valueOf(existed)
        } }
        bind("list") { a -> outcome(LuaTable()) {
            val dir = if (a.arg1().isnil() || a.stringAt(1).isEmpty()) data else resolve(a.stringAt(1))
            val result = LuaTable()
            dir.listFiles().orEmpty().forEachIndexed { i, file ->
                checkEntry(file)
                result.rawset(i + 1, LuaTable().apply {
                    set("name", valueOf(file.name))
                    set("dir", valueOf(file.isDirectory))
                    set("size", valueOf(file.length().toDouble()))
                    set("time", valueOf(file.lastModified().toDouble()))
                })
            }
            result
        } }
    }
}

private fun timeLibrary() = LuaTable().apply {
    bind("time") { a ->
        val millis = if (a.arg1().isnil()) System.currentTimeMillis() else {
            val t = a.checktable(1)
            Calendar.getInstance().apply {
                clear()
                set(t.get("year").checkint(), t.get("month").checkint() - 1, t.get("day").checkint(),
                    t.get("hour").optint(12), t.get("min").optint(0), t.get("sec").optint(0))
            }.timeInMillis
        }
        valueOf((millis / 1000).toDouble())
    }
    bind("date") { a ->
        val fmt = a.optjstring(1, "%c")
        val zone = if (fmt.startsWith('!')) TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
        val date = Calendar.getInstance(zone, Locale.US)
        if (!a.arg(2).isnil()) date.timeInMillis = (a.checkdouble(2) * 1000).toLong()
        formatDate(date, fmt.removePrefix("!"))
    }
    bind("clock") { valueOf(SystemClock.elapsedRealtime() / 1000.0) }
    bind("difftime") { a -> valueOf(a.checkdouble(1) - a.optdouble(2, 0.0)) }
    bind("getenv") { NIL }
}

private fun formatDate(c: Calendar, fmt: String): LuaValue {
    val year = c.get(Calendar.YEAR)
    val month = c.get(Calendar.MONTH) + 1
    val day = c.get(Calendar.DAY_OF_MONTH)
    val hour = c.get(Calendar.HOUR_OF_DAY)
    val minute = c.get(Calendar.MINUTE)
    val second = c.get(Calendar.SECOND)
    val weekDay = c.get(Calendar.DAY_OF_WEEK)
    val yearDay = c.get(Calendar.DAY_OF_YEAR)
    if (fmt == "*t") return LuaTable().apply {
        set("year", valueOf(year)); set("month", valueOf(month)); set("day", valueOf(day))
        set("hour", valueOf(hour)); set("min", valueOf(minute)); set("sec", valueOf(second))
        set("wday", valueOf(weekDay)); set("yday", valueOf(yearDay)); set("isdst", FALSE)
    }
    require(fmt.length <= 4096) { "日期格式过长" }
    fun Int.pad(width: Int = 2) = toString().padStart(width, '0')
    val date = "${year.pad(4)}-${month.pad()}-${day.pad()}"
    val time = "${hour.pad()}:${minute.pad()}:${second.pad()}"
    val tokens = mapOf(
        'Y' to year.pad(4), 'y' to (year % 100).pad(), 'm' to month.pad(), 'd' to day.pad(),
        'H' to hour.pad(), 'I' to ((hour + 11) % 12 + 1).pad(), 'M' to minute.pad(), 'S' to second.pad(),
        'p' to (if (hour < 12) "AM" else "PM"), 'j' to yearDay.pad(3), 'w' to (weekDay - 1).toString(),
        'a' to c.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.US),
        'b' to c.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.US),
        'x' to date, 'X' to time, 'c' to "$date $time", '%' to "%"
    )
    return valueOf(Regex("%.").replace(fmt) { tokens[it.value[1]] ?: it.value })
}
