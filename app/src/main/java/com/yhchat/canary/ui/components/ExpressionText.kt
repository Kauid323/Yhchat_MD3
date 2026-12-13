package com.yhchat.canary.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import java.util.regex.Pattern

private val expressionOrLinkPattern = Pattern.compile(
    "\\[\\..*?\\]|${LinkDetector.urlPattern.pattern()}",
    Pattern.CASE_INSENSITIVE
)

@Composable
fun ExpressionText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    linkColor: Color = MaterialTheme.colorScheme.primary
) {
    val context = LocalContext.current
    val inlineContent = remember(text, context) { mutableMapOf<String, InlineTextContent>() }

    val assetFileNameMap = remember(context) {
        runCatching {
            val list = context.assets.list("fengtwemoji")?.toList().orEmpty()
            list.associateBy { normalizeExpressionAssetFileName(it) }
        }.getOrDefault(emptyMap())
    }
    
    val annotatedString = remember(text, linkColor, context) {
        buildAnnotatedString {
            var lastIndex = 0
            val matcher = expressionOrLinkPattern.matcher(text)
            
            while (matcher.find()) {
                val start = matcher.start()
                val end = matcher.end()
                
                if (start > lastIndex) {
                    append(text.substring(lastIndex, start))
                }
                
                val match = matcher.group()
                if (match.startsWith("[.") && match.endsWith("]")) {
                    // Expression: [.Name]
                    val name = match.substring(2, match.length - 1)
                    val id = "expression_$start"
                    
                    appendInlineContent(id, match)
                    inlineContent[id] = InlineTextContent(
                        Placeholder(
                            width = 24.sp,
                            height = 24.sp,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                        )
                    ) {
                        val desiredFileName = "$match.svg"
                        val mapped = assetFileNameMap[normalizeExpressionAssetFileName(desiredFileName)] ?: desiredFileName
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data("file:///android_asset/fengtwemoji/${android.net.Uri.encode(mapped)}")
                                .decoderFactory(SvgDecoder.Factory())
                                .crossfade(true)
                                .build(),
                            contentDescription = name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                        )
                    }
                } else {
                    appendMessageLink(context, match, linkColor)
                }
                
                lastIndex = end
            }
            
            if (lastIndex < text.length) {
                append(text.substring(lastIndex))
            }
        }
    }

    BasicText(
        text = annotatedString,
        modifier = modifier,
        style = style,
        inlineContent = inlineContent
    )
}

private fun normalizeExpressionAssetFileName(fileName: String): String {
    return fileName
        .replace(Regex("[\\u200B-\\u200D\\uFEFF\\uFE0E\\uFE0F]"), "")
        .trim()
}
