@file:JvmName("AppMarkdownText")

package com.yhchat.canary.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.yhchat.canary.ui.components.htmltext.HtmlTextMessage
import com.yhchat.canary.utils.UnifiedLinkHandler

/** App adapter for the independent Markdown renderer. */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    backgroundColor: Color = Color.Transparent,
    onImageClick: ((String) -> Unit)? = null,
    imageReferer: String? = "https://myapp.jwznb.com",
    enableHtmlRendering: Boolean = true,
    highlightKeyword: String = "",
    enableTextSelection: Boolean = true,
    persistRenderState: Boolean = true,
    enableMdx: Boolean = true,
    enableVuePress: Boolean = true,
    enableEmojiShortcodes: Boolean = true,
    linkColor: Color = MaterialTheme.colorScheme.primary
) {
    CompositionLocalProvider(LocalMarkdownHost provides AppMarkdownHost, LocalMarkdownLinkColor provides linkColor) {
        MarkdownContent(
            markdown = markdown,
            modifier = modifier,
            textColor = textColor,
            backgroundColor = backgroundColor,
            onImageClick = onImageClick,
            imageReferer = imageReferer,
            enableHtmlRendering = enableHtmlRendering,
            highlightKeyword = highlightKeyword,
            enableTextSelection = enableTextSelection,
            persistRenderState = persistRenderState,
            enableMdx = enableMdx,
            enableVuePress = enableVuePress,
            enableEmojiShortcodes = enableEmojiShortcodes
        )
    }
}

private object AppMarkdownHost : MarkdownHost {
    @Composable
    override fun HtmlContent(
        html: String,
        modifier: Modifier,
        color: Color,
        style: TextStyle,
        onImageClick: (String) -> Unit,
        onUriClick: (String) -> Unit,
        useAdvancedRenderer: Boolean
    ) {
        HtmlTextMessage(
            html = html,
            modifier = modifier,
            color = color,
            style = style,
            onImageClick = onImageClick,
            onUriClick = onUriClick,
            useAdvancedRenderer = useAdvancedRenderer
        )
    }

    @Composable
    override fun ImagePreview(imageUrl: String, onDismiss: () -> Unit) {
        ImageViewer(imageUrl = imageUrl, onDismiss = onDismiss)
    }

    override fun openLink(context: Context, url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme.isNullOrEmpty()) {
            Toast.makeText(context, "当前内容没有站点地址，无法打开相对页面：$url", Toast.LENGTH_SHORT).show()
            return
        }
        if (uri.scheme.equals("yunhu", ignoreCase = true) && uri.host.equals("ad", ignoreCase = true)) {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return
        }

        if (UnifiedLinkHandler.isHandleableLink(url)) {
            UnifiedLinkHandler.handleLink(context, url)
            return
        }

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
