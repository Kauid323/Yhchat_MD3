package com.yhchat.canary.ui.components

import com.google.re2j.Pattern

internal fun mtsxNumber(options: String, integer: String = "", floating: String = ""): String {
    val flags = options.split('|').toSet()
    require(flags.all { it in listOf("2", "8", "10", "16", "F", "E", "P", "_", "'") }) { "不支持的数字格式 $options" }
    val separators = listOf("_", "'").filter { it in flags }.joinToString("")
    fun digits(range: String) = if (separators.isEmpty()) "[$range]+" else "[$range](?:[$separators]*[$range])*"
    fun suffix(value: String): String {
        if (value.isEmpty()) return ""
        require(value.length <= 256 && value.split('|').all { it.isNotEmpty() }) { "无效数字后缀" }
        return value.split('|').sortedByDescending { it.length }.joinToString("|", "(?:", ")?") { Pattern.quote(it) }
    }
    val d = digits("0-9")
    val h = digits("0-9a-f")
    val i = suffix(integer)
    val f = suffix(floating)
    val variants = buildList {
        if ("P" in flags) add("0x(?:$h(?:\\.(?:$h)?)?|\\.$h)p[+-]?$d$f")
        if ("16" in flags) add("0x$h$i")
        if ("8" in flags) add("0o${digits("0-7")}$i")
        if ("2" in flags) add("0b${digits("01")}$i")
        if ("E" in flags) add("(?:$d(?:\\.(?:$d)?)?|\\.$d)e[+-]?$d$f")
        if ("F" in flags) add("(?:$d\\.$d|\\.$d)$f")
        if ("10" in flags) add(d + suffix(listOf(integer, floating).filter { it.isNotEmpty() }.joinToString("|")))
    }
    require(variants.isNotEmpty()) { "缺少数字类型" }
    return variants.joinToString("|", "(?i)\\b(?:", ")\\b")
}

internal fun mtsxBuiltin(name: String, compile: (String) -> Pattern): MtsxRule {
    fun number(options: String, ints: String = "", floats: String = "") =
        MtsxRule.Match(compile(mtsxNumber(options, ints, floats)), mapOf(0 to "number"))
    when (name) {
        "NORMAL_NUMBER" -> return number("10|F")
        "PROGRAM_NUMBER" -> return number("2|8|10|16|F|E|P|_")
        "PROGRAM_NUMBER2" -> return number("8|10|16|F|E|P|_")
        "JAVA_NUMBER" -> return number("2|10|16|F|E|P|_", "l", "f|d")
        "C_NUMBER" -> return number("2|10|16|F|E|P|'", "l|u|lu|ul|ll|ull|llu", "f|l")
    }
    val kind = name.removePrefix("JAVA_").removePrefix("C_")
    val escape = when {
        name.startsWith("JAVA_") -> """\\(?:[btnfr"'\\]|[0-7]{1,3}|u[0-9a-fA-F]{4})"""
        name.startsWith("C_") -> """\\(?:[abtnfrv?"'\\]|[0-7]{1,3}|x[0-9a-fA-F]+|u[0-9a-fA-F]{4})"""
        else -> """\\."""
    }
    val escaped = MtsxRule.Match(compile(escape), mapOf(0 to "strEscape"))
    val escapes = if (kind == name) listOf(escaped) else listOf(escaped,
        MtsxRule.Match(compile("""\\."""), mapOf(0 to "error")))
    if (kind == "ESCAPED_CHAR") return MtsxRule.Group("select", null, escapes)
    fun quoted(quote: String) = MtsxRule.Block(
        MtsxRule.Match(compile(quote)), MtsxRule.Match(compile("(?m)$quote|$")),
        "string", null, false, false, 0, escapes
    )
    return when (kind) {
        "SINGLE_QUOTED_STRING" -> quoted("'")
        "DOUBLE_QUOTED_STRING" -> quoted("\"")
        "QUOTED_STRING", "BUILT_IN_STRING" -> MtsxRule.Group("select", null, listOf(quoted("'"), quoted("\"")))
        else -> throw IllegalArgumentException("不支持的内置匹配器 #$name#")
    }
}
