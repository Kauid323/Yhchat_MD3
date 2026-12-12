package com.yhchat.canary.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/** App-owned integrations used by MarkdownContent, including nested Markdown blocks. */
interface MarkdownHost {
    @Composable
    fun HtmlContent(
        html: String,
        modifier: Modifier,
        color: Color,
        style: TextStyle,
        onImageClick: (String) -> Unit,
        onUriClick: (String) -> Unit,
        useAdvancedRenderer: Boolean
    )

    @Composable
    fun ImagePreview(imageUrl: String, onDismiss: () -> Unit)

    fun openLink(context: Context, url: String)
}

/** Provide once around MarkdownContent; recursive blocks inherit the same integrations. */
val LocalMarkdownHost = staticCompositionLocalOf<MarkdownHost> {
    error("MarkdownHost must be provided before rendering MarkdownContent")
}
