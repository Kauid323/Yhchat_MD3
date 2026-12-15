package com.yhchat.canary.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** App-owned integrations used by MarkdownContent, including nested Markdown blocks. */
interface MarkdownHost {
    @Composable
    fun ImagePreview(imageUrl: String, onDismiss: () -> Unit)

    fun openLink(context: Context, url: String)
}

/** Provide once around MarkdownContent; recursive blocks inherit the same integrations. */
val LocalMarkdownHost = staticCompositionLocalOf<MarkdownHost> {
    error("MarkdownHost must be provided before rendering MarkdownContent")
}
