package com.yhchat.canary.ui.components

import android.content.Context
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.yhchat.canary.ui.webview.WebViewActivity
import com.yhchat.canary.utils.UnifiedLinkHandler
import java.util.regex.Pattern

@Composable
fun LinkText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    linkColor: Color = MaterialTheme.colorScheme.primary
) {
    val context = LocalContext.current
    val annotatedString = remember(text, linkColor, context) {
        buildAnnotatedString {
            val matcher = LinkDetector.urlPattern.matcher(text)
            var lastEnd = 0
            while (matcher.find()) {
                append(text, lastEnd, matcher.start())
                appendMessageLink(context, matcher.group(), linkColor, FontWeight.Medium)
                lastEnd = matcher.end()
            }
            append(text, lastEnd, text.length)
        }
    }
    BasicText(text = annotatedString, modifier = modifier, style = style)
}

// 只有链接文字响应点击，正文的手势交给外层消息气泡。
internal fun AnnotatedString.Builder.appendMessageLink(
    context: Context,
    url: String,
    color: Color,
    fontWeight: FontWeight? = null
) {
    val link = LinkAnnotation.Clickable(
        tag = url,
        styles = TextLinkStyles(
            style = SpanStyle(color = color, textDecoration = TextDecoration.Underline, fontWeight = fontWeight)
        ),
        linkInteractionListener = {
            if (UnifiedLinkHandler.isHandleableLink(url)) {
                UnifiedLinkHandler.handleLink(context, url)
            } else {
                WebViewActivity.start(context, url)
            }
        }
    )
    withLink(link) { append(url) }
}

object LinkDetector {
    internal val urlPattern = Pattern.compile(
        "(https?://[^\\s\\u4e00-\\u9fff]+|yunhu://[^\\s\\u4e00-\\u9fff]*)",
        Pattern.CASE_INSENSITIVE
    )

    fun containsLink(text: String): Boolean {
        return urlPattern.matcher(text).find()
    }

    fun extractLinks(text: String): List<String> {
        val links = mutableListOf<String>()
        val matcher = urlPattern.matcher(text)
        while (matcher.find()) {
            links.add(matcher.group())
        }
        return links
    }
}
