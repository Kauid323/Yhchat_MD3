package com.yhchat.canary.htmltext.javascript

import org.mozilla.javascript.RhinoException

/** Original, unformatted source. Line numbers passed to Rhino are one-based. */
internal data class JavaScriptSource(
    val name: String,
    val text: String,
    val firstLine: Int = 1,
    val firstColumn: Int = 1,
    val requestedUrl: String? = null
) {
    fun excerpt(line: Int, column: Int = 0): String {
        val localLine = line - firstLine + 1
        if (localLine < 1) return ""
        // Do not split an entire multi-megabyte bundle for a three-line preview.
        val lines = text.lineSequence().drop((localLine - 2).coerceAtLeast(0)).take(3).toList()
        val startLine = (line - 1).coerceAtLeast(firstLine)
        return buildString {
            if (requestedUrl != null && requestedUrl != name) appendLine("请求地址：$requestedUrl")
            for ((index, sourceLine) in lines.withIndex()) {
                val number = startLine + index
                val at = if (number == line && column > 0) (column - 1).coerceAtMost(sourceLine.length) else 0
                val from = (at - 160).coerceAtLeast(0)
                val to = (from + 400).coerceAtMost(sourceLine.length)
                val prefix = "$number | " + if (from > 0) "…" else ""
                appendLine(prefix + sourceLine.substring(from, to).replace('\t', ' ') + if (to < sourceLine.length) "…" else "")
                if (number == line && column > 0) appendLine(" ".repeat(prefix.length + at - from) + "^")
            }
            if (column <= 0) appendLine("列号：引擎未提供；展示该行开头，不推测具体列。")
            if (line == firstLine && firstColumn > 1) appendLine("内联脚本首行起于 HTML 第 $firstColumn 列；上方列号相对于脚本内容。")
        }.trimEnd()
    }
}

fun describeJavaScriptFailure(label: String, failure: Throwable): String =
    describeJavaScriptFailure(label, failure, emptyMap())

/** JS location/source comes first; the native cause chain remains available below it. */
internal fun describeJavaScriptFailure(
    label: String,
    failure: Throwable,
    sources: Map<String, JavaScriptSource>
): String = buildString {
    appendLine(label)
    var cause: Throwable? = failure
    val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
    while (cause != null && seen.add(cause)) {
        if (cause is RhinoException) {
            appendLine("${cause.javaClass.simpleName}: ${cause.details()}")
            val name = cause.sourceName()
            val line = cause.lineNumber()
            val column = cause.columnNumber()
            appendLine("来源：${name ?: "引擎未提供"}:$line:${if (column > 0) column.toString() else "?"}")
            val source = sources[name]
            if (source != null) appendLine(source.excerpt(line, column))
            else if (cause.lineSource() != null) appendLine(JavaScriptSource(name.orEmpty(), cause.lineSource(), line).excerpt(line, column))
            val executionSource = cause.interpreterSourceExcerpt
            executionSource?.let { excerpt ->
                appendLine("异常创建时的执行函数/脚本（原始头尾片段，不代表错误列）：")
                appendLine(excerpt)
            }
            val originalSource = (cause as? org.mozilla.javascript.JavaScriptException)?.let {
                RhinoException.getErrorSourceExcerpt(it.value)
            }
            if (originalSource != null && originalSource != executionSource) {
                appendLine("原始 Error 来源函数/脚本（在 catch/rethrow 前捕获，不代表错误列）：")
                appendLine(originalSource)
            }
            val frames = try {
                cause.getScriptStack(16, null)
            } catch (stackFailure: RuntimeException) {
                // A broken engine stack must not replace the error being diagnosed.
                appendLine("JavaScript 调用链读取失败：${stackFailure.javaClass.simpleName}: ${stackFailure.message}")
                emptyArray<org.mozilla.javascript.ScriptStackElement>()
            }
            if (frames.isNotEmpty()) {
                appendLine("JavaScript 调用链：")
                frames.forEach { frame ->
                    appendLine("  ${frame.functionName ?: "<script>"} (${frame.fileName}:${frame.lineNumber})")
                }
                val caller = frames.firstOrNull { sources.containsKey(it.fileName) && it.fileName != "native-dom" && it.fileName != name }
                if (caller != null) {
                    appendLine("调用处源码：${caller.fileName}:${caller.lineNumber}")
                    appendLine(sources[caller.fileName]?.excerpt(caller.lineNumber).orEmpty())
                }
            }
        }
        cause = cause.cause
    }
    appendLine("原生异常链：")
    try {
        append(failure.stackTraceToString().take(24_000))
    } catch (stackFailure: RuntimeException) {
        appendLine("原生异常格式化失败：${stackFailure.javaClass.simpleName}: ${stackFailure.message}")
        // Bypass RhinoException.printStackTrace, which also reads interpreter snapshots.
        var original: Throwable? = failure
        val visited = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
        while (original != null && visited.add(original)) {
            appendLine(original.javaClass.name + ": " + original.message)
            original.stackTrace.take(64).forEach { appendLine("  at $it") }
            original = original.cause
        }
    }
}.trimEnd()
