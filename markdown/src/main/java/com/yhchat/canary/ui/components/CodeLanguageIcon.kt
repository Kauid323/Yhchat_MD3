package com.yhchat.canary.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest

// Only request known icon IDs; never send the original fence, filename or code.
private val languageIcons = buildMap<String, String> {
    fun icon(name: String, aliases: String = "") {
        put(name, name)
        if (aliases.isNotEmpty()) aliases.split(' ').forEach { put(it, name) }
    }
    icon("kotlin", "kt kts")
    icon("java")
    icon("js", "javascript mjs cjs")
    icon("node", "nodejs")
    icon("typescript", "ts mts cts")
    icon("python", "py python3 py3")
    icon("c", "h")
    icon("cpp", "c++ cxx hpp cc")
    icon("csharp", "cs c#")
    icon("objectivec", "objc objective-c")
    icon("go", "golang")
    icon("rust", "rs")
    icon("swift")
    icon("dart")
    icon("lua")
    icon("ruby", "rb")
    icon("php")
    icon("perl", "pl")
    icon("html", "html5 htm")
    icon("css", "css3")
    icon("sass")
    icon("scss")
    icon("vue", "vuejs")
    icon("reactjs", "jsx react")
    icon("reactts", "tsx")
    icon("json", "json5 jsonc")
    icon("xml", "xhtml")
    icon("svg")
    icon("yaml", "yml")
    icon("toml")
    icon("config", "ini conf")
    icon("markdown", "md mdx")
    icon("r")
    icon("scala")
    icon("gradle")
    icon("groovy")
    icon("docker", "dockerfile")
    icon("diff", "patch")
    icon("tex", "latex")
    icon("sql", "sqlite mysql postgres postgresql pgsql")
    icon("shell", "sh bash zsh fish console")
    icon("powershell", "ps1")
    icon("bat", "cmd")
}

@Composable
internal fun CodeLanguageIcon(language: String?) {
    val icon = languageIcons[language.orEmpty().trim().lowercase()]
    val size = Modifier.size(18.dp)
    val fallback: @Composable () -> Unit = {
        Icon(Icons.Default.Code, null, size, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (icon == null) {
        fallback()
        return
    }
    val context = LocalContext.current
    val request = remember(context, icon) {
        ImageRequest.Builder(context)
            .data("https://api.iconify.design/vscode-icons/file-type-$icon.svg")
            .decoderFactory(SvgDecoder.Factory())
            .build()
    }
    SubcomposeAsyncImage(
        model = request,
        contentDescription = null,
        modifier = size,
        loading = { fallback() },
        error = { fallback() }
    )
}
