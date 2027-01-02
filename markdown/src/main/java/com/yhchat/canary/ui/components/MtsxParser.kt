package com.yhchat.canary.ui.components

import androidx.compose.ui.graphics.Color
import com.google.re2j.Matcher
import com.google.re2j.Pattern

/** A small reader for MT's ordered, comma-optional language, not JSON or executable script. */
internal class MtsxParser(source: String) {
    val names = mutableListOf<String>()
    val styles = mtsxBuiltInStyles.toMutableMap()
    val definitions = mutableMapOf<String, List<MtsxRule>>()
    val rules = mutableListOf<MtsxRule>()
    val lines = mutableListOf<Pair<Pattern, String>>()
    private val snippets = mutableMapOf<String, String>()
    private val references = mutableSetOf<String>()
    private val usedStyles = mutableSetOf<String>()
    private var ignoreCase = false
    private var size = 0
    private var ruleCount = 0
    private var depth = 0
    private var pos = 0
    private val text = source.also { require(it.length <= 262144) { "MTSX 文件过大" } }.removePrefix("\uFEFF")

    init {
        try {
            val seen = mutableSetOf<String>()
            fields { key ->
                require(key in listOf("comment", "lineBackground", "defines", "styles", "colors") || seen.add(key)) { "重复属性 $key" }
                when (key) {
                    "name" -> array { names.add(string().trim()) }
                    "ignoreCase" -> {
                        require(size == 0) { "ignoreCase 必须位于匹配器之前" }
                        ignoreCase = bool()
                    }
                    "hide" -> bool()
                    "styles", "colors" -> array { styleDefinition() }
                    "defines" -> array { define() }
                    "contains" -> array { rules.add(rule()) }
                    "comment" -> comment()
                    "lineBackground" -> lineBackground()
                    "bracketPairs" -> array { val pair = string(); require(pair.length == 2 && pair[0] != pair[1]) }
                    "codeFormatter", "codeShrinker" -> hashName()
                    else -> fail("不支持的属性 $key")
                }
            }
            require(peek() == null) { "文件末尾有多余内容" }
            require(names.isNotEmpty() && names.all { it.isNotBlank() && it.length <= 128 }) { "缺少有效 name" }
            require(names.drop(1).all { it.startsWith('.') && it.length > 1 }) { "后缀名应以 . 开头" }
            require(rules.isNotEmpty()) { "缺少可用的高亮规则" }
            for (style in usedStyles) require(style in styles) { "未知风格 $style" }
            for (ref in references) require(ref in definitions) { "未定义的匹配器 $ref" }
            validateDependencies()
        } catch (e: StackOverflowError) {
            fail("表达式嵌套过深")
        } catch (e: RuntimeException) {
            val line = text.take(pos).count { it == '\n' } + 1
            throw IllegalArgumentException("MTSX 第 $line 行：${e.message?.take(180) ?: "无效语法"}", e)
        }
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)

    private fun peek(): Char? {
        while (pos < text.length) {
            when {
                text[pos].isWhitespace() || text[pos] == ',' -> pos++
                text.startsWith("//", pos) -> pos = text.indexOf('\n', pos).takeIf { it >= 0 } ?: text.length
                text.startsWith("/*", pos) -> {
                    val end = text.indexOf("*/", pos + 2)
                    if (end < 0) fail("未闭合注释")
                    pos = end + 2
                }
                else -> return text[pos]
            }
        }
        return null
    }

    private fun take(c: Char): Boolean {
        if (peek() != c) return false
        pos++
        return true
    }

    private fun expect(c: Char) { if (!take(c)) fail("应为 $c") }

    private fun word(): String {
        peek()
        val start = pos
        while (pos < text.length && (text[pos].isLetterOrDigit() || text[pos] == '_')) pos++
        if (pos == start) fail("应为标识符，预处理指令暂不支持")
        return text.substring(start, pos)
    }

    private fun hashName(): String {
        expect('#')
        return word().also { expect('#') }
    }

    private fun bool(): Boolean = word().toBooleanStrictOrNull() ?: fail("应为 true 或 false")
    private fun index(): Int = word().toIntOrNull() ?: fail("应为非负整数")

    private fun string(delimiter: Char = '"'): String {
        expect(delimiter)
        val result = StringBuilder()
        while (pos < text.length) {
            val c = text[pos++]
            if (c == delimiter) return result.toString()
            if (c == '\n' || c == '\r') fail("字符串或正则未闭合")
            if (c != '\\') result.append(c) else {
                val next = text.getOrNull(pos++) ?: fail("转义不完整")
                if (delimiter == '/') {
                    if (next != '/') result.append('\\')
                    result.append(next)
                } else result.append(when (next) {
                    '\\', '"', '\'', '/' -> next
                    't' -> '\t'
                    'r' -> '\r'
                    'n' -> '\n'
                    'b' -> '\b'
                    'f' -> '\u000c'
                    'u' -> text.substring(pos, pos + 4).toInt(16).toChar().also { pos += 4 }
                    else -> fail("无效转义 \\$next")
                })
            }
        }
        fail("字符串或正则未闭合")
    }

    private inline fun array(item: () -> Unit) {
        expect('[')
        while (!take(']')) item()
    }

    private inline fun fields(field: (String) -> Unit) {
        expect('{')
        while (!take('}')) {
            val key = word()
            expect(':')
            field(key)
        }
    }

    private fun styleName(): String = string().also {
        usedStyles.add(it.removePrefix("!!"))
    }

    private fun color(): MtsxStyle {
        expect('#')
        val fg = word().let { if (it == "NULL") Color.Unspecified else mtsxHex(it) }
        // Only adjacent colors form a foreground/background pair. A separator starts the night palette.
        return when (text.getOrNull(pos)) {
            '#' -> { pos++; MtsxStyle(fg, mtsxHex(word())) }
            '$' -> { pos++; MtsxStyle(fg, line = mtsxHex(word().also { require(it.length == 3 || it.length == 6) })) }
            else -> MtsxStyle(fg)
        }
    }

    private fun styleDefinition() {
        val name = string()
        require(name.isNotBlank())
        val palette = when {
            take('>') -> styles[string()] ?: fail("继承的风格不存在")
            peek() == '@' -> MtsxPalette(MtsxStyle(), MtsxStyle())
            else -> MtsxPalette(color(), color())
        }
        styles[name] = if (!take('@')) palette else {
            val flags = word()
            require(flags == "_" || flags.all { it in "BIUS" }) { "无效文字标记 @$flags" }
            palette.flags(flags)
        }
    }

    private fun expression(): String = buildString {
        do {
            when (peek()) {
                '"' -> append(string())
                '/' -> append(string('/'))
                else -> {
                    val function = word()
                    expect('(')
                    when (function) {
                        "include" -> append(snippets[string()] ?: fail("正则片段必须先定义"))
                        "keywordsToRegex" -> {
                            val words = mutableSetOf<String>()
                            while (peek() == '"') words += string().split(Regex("\\s+")).filter { it.isNotEmpty() }
                            require(words.isNotEmpty()) { "空关键字列表" }
                            append(words.sortedByDescending { it.length }.joinToString("|", "(?:\\b(?:", ")\\b)") { Pattern.quote(it) })
                        }
                        else -> fail("不支持的正则函数 $function")
                    }
                    expect(')')
                }
            }
            require(length <= 8192) { "展开后的正则过长" }
        } while (take('+'))
    }

    private fun compile(regex: String): Pattern {
        require(regex.length <= 8192 && regex.count { it == '(' } <= 512) { "正则过长或分组过多" }
        // Bound counted repetition before RE2 expands it into instructions.
        val repeats = Regex("\\{(\\d+)(?:,(\\d*))?\\}").findAll(regex).map {
            maxOf(it.groupValues[1].toInt(), it.groupValues[2].toIntOrNull() ?: 0)
        }
        var expansion = 1L
        for (repeat in repeats) {
            expansion *= maxOf(repeat, 1)
            require(expansion <= 4096 && expansion * regex.length <= 262144) { "正则重复次数过多" }
        }
        val pattern = Pattern.compile(regex, if (ignoreCase) Pattern.CASE_INSENSITIVE else 0)
        size += pattern.programSize()
        require(pattern.groupCount() <= 64 && pattern.programSize() <= 8192 && size <= 65536) { "高亮规则过于复杂" }
        return pattern
    }

    private fun define() {
        val name = string()
        require(name.isNotBlank() && name !in definitions && name !in snippets) { "重复或空定义 $name" }
        expect(':')
        when (peek()) {
            '{' -> definitions[name] = listOf(rule())
            '[' -> definitions[name] = buildList { array { add(rule()) }; require(isNotEmpty()) }
            else -> {
                val snippet = expression()
                size += snippet.length
                require(size <= 65536) { "正则片段过多" }
                snippets[name] = snippet
            }
        }
    }

    private fun validateDependencies() {
        val visited = mutableSetOf<String>()
        val visiting = mutableSetOf<String>()
        fun visit(rule: MtsxRule, level: Int) {
            require(level < 48) { "引用嵌套过深" }
            when (rule) {
                is MtsxRule.Ref -> if (rule.name !in visited) {
                    require(visiting.add(rule.name)) { "循环依赖 ${rule.name}" }
                    definitions.getValue(rule.name).forEach { visit(it, level + 1) }
                    visiting.remove(rule.name)
                    visited.add(rule.name)
                }
                is MtsxRule.Block -> visit(rule.start, level + 1)
                is MtsxRule.Group -> rule.rules.forEach { visit(it, level + 1) }
                is MtsxRule.Match -> Unit
            }
        }
        definitions.keys.forEach { visit(MtsxRule.Ref(it), 0) }
    }

    private fun comment() {
        var start = ""
        var end: String? = null
        var add = true
        fields {
            when (it) {
                "startsWith" -> start = string()
                "endsWith" -> end = string()
                "insertSpace" -> bool()
                "addToContains" -> add = bool()
                else -> fail("未知注释属性 $it")
            }
        }
        require(start.isNotEmpty() && end != "") { "注释符不能为空" }
        if (add) rules.add(MtsxRule.Match(compile(Pattern.quote(start) +
            (end?.let { "(?s:.*?)(?:${Pattern.quote(it)}|\\z)" } ?: "[^\\r\\n]*")), mapOf(0 to "comment")))
    }

    private fun lineBackground() {
        var pattern: Pattern? = null
        var style: String? = null
        fields {
            when (it) {
                "match" -> pattern = compile(expression())
                "style", "color" -> style = styleName().removePrefix("!!")
                else -> fail("未知行背景属性 $it")
            }
        }
        lines.add(requireNotNull(pattern) to requireNotNull(style))
    }

    private fun rule(): MtsxRule {
        require(++depth <= 32 && ++ruleCount <= 1024) { "匹配器数量或嵌套超限" }
        expect('{')
        val type = word()
        expect(':')
        val result = when (type) {
            "include" -> MtsxRule.Ref(string().also { references.add(it) })
            "builtin" -> mtsxBuiltin(hashName(), ::compile)
            "match" -> capture()
            "start" -> block()
            "number", "group" -> simple(type)
            else -> fail("不支持的匹配器 $type")
        }
        expect('}')
        depth--
        return result
    }

    private fun capture(): MtsxRule.Match {
        val regex = compile(expression())
        val colors = sortedMapOf<Int, String>()
        val dynamic = mutableMapOf<Int, MtsxColor>()
        val children = sortedMapOf<Int, MutableList<MtsxRule>>()
        while (peek() != '}') {
            val key = word()
            expect(':')
            if (key == "recordAllGroups") {
                require(!bool()) { "暂不支持 recordAllGroups: true" }
                continue
            }
            val group = key.toIntOrNull() ?: fail("不支持的 match 属性 $key")
            require(group in 0..regex.groupCount()) { "捕获组 $group 不存在" }
            if (peek() == '{') children.getOrPut(group) { mutableListOf() }.add(rule())
            else {
                val name = string()
                require(colors.put(group, name) == null) { "重复捕获组风格 $group" }
                if (name.startsWith("parseColor(")) {
                    val color = MtsxColor(name, regex.groupCount())
                    color.base?.let { usedStyles.add(it.removePrefix("!!")) }
                    dynamic[group] = color
                } else usedStyles.add(name.removePrefix("!!"))
            }
        }
        return MtsxRule.Match(regex, colors, children, dynamic)
    }

    private fun simple(type: String): MtsxRule {
        val number = type == "number"
        val value = if (number) string() else word()
        var style: String? = null
        var ints = ""
        var floats = ""
        val children = mutableListOf<MtsxRule>()
        while (peek() != '}') {
            val key = word()
            expect(':')
            when {
                key == "style" || key == "color" -> style = styleName()
                number && key == "iSuffixes" -> ints = string()
                number && key == "fSuffixes" -> floats = string()
                !number && key == "contains" -> array { children.add(rule()) }
                else -> fail("不支持的 $type 属性 $key")
            }
        }
        if (number) return MtsxRule.Match(compile(mtsxNumber(value, ints, floats)), mapOf(0 to (style ?: "number")))
        require(value in listOf("link", "linkAll", "select") && children.isNotEmpty()) { "无效的 group" }
        return MtsxRule.Group(value, style, children)
    }

    private fun block(): MtsxRule.Block {
        val start = rule()
        var end: MtsxRule? = null
        var style: String? = null
        var body: String? = null
        var missing: String? = null
        var required = false
        var first: Boolean? = null
        var priority: Int? = null
        var syntax: ((Matcher?) -> String?)? = null
        val children = mutableListOf<MtsxRule>()
        val failures = mutableSetOf<MtsxRule>()
        val seen = mutableSetOf<String>()
        while (peek() != '}') {
            val key = word()
            expect(':')
            require(seen.add(key)) { "重复属性 $key" }
            when (key) {
                "end" -> end = rule()
                "style", "color" -> style = styleName()
                "childrenStyle" -> body = styleName()
                "missingStyle" -> missing = styleName()
                "childrenSyntax" -> syntax = childSyntax(start)
                "mustMatchEnd" -> required = bool()
                "matchEndFirst" -> first = bool()
                "endPriority" -> { require(priority == null); priority = index() }
                "contains" -> array {
                    if (take('<')) {
                        require(word() == "EndMatcher" && priority == null) { "无效或重复的 EndMatcher" }
                        expect('>')
                        priority = children.size
                    } else {
                        val child = rule()
                        children.add(child)
                        if (take('=')) {
                            expect('>')
                            require(word().equals("FAIL", true))
                            failures.add(child)
                        }
                    }
                }
                else -> fail("不支持的 start-end 属性 $key")
            }
        }
        require(syntax == null || "contains" !in seen) { "childrenSyntax 与 contains 互斥" }
        require(syntax != null || missing == null) { "missingStyle 需要 childrenSyntax" }
        require(first != true || failures.isEmpty()) { "matchEndFirst 暂不支持 FAIL" }
        return MtsxRule.Block(start, end ?: fail("缺少 end"), style, body, required,
            first ?: (syntax != null), priority ?: 0, children, failures, syntax, missing)
    }

    private fun childSyntax(start: MtsxRule): (Matcher?) -> String? {
        if (peek() == '"') {
            val fixed = string().also { require(it.isNotBlank()) }
            return { fixed }
        }
        require(start is MtsxRule.Match) { "动态子语法需要 match 起点" }
        expect('{')
        require(word() == "capture")
        expect(':')
        val group = index()
        require(group in 0..start.pattern.groupCount()) { "子语法捕获组不存在" }
        var fold = ignoreCase
        val map = mutableMapOf<String, String>()
        var default: String? = null
        while (!take('}')) {
            if (peek() == '"') {
                val key = string()
                expect('='); expect('>')
                require(map.put(if (fold) key.lowercase() else key, string().also { require(it.isNotBlank()) }) == null)
            } else when (val key = word()) {
                "ignoreCase" -> { require(map.isEmpty() && default == null); expect(':'); fold = bool() }
                "default" -> { require(default == null); expect('='); expect('>'); default = string().also { require(it.isNotBlank()) } }
                else -> fail("不支持的子语法映射属性 $key")
            }
        }
        require(map.isNotEmpty() || default != null)
        return { match -> match?.group(group)?.let { map[if (fold) it.lowercase() else it] } ?: default }
    }
}
