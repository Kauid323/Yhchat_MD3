package com.yhchat.canary.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.elements.LocalTableRowIndex
import org.intellij.markdown.IElementType
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

/** Keep the library's annotator, images and links; only attach a layout target while searching. */
@Composable
internal fun MarkdownSearchComponent(
    model: MarkdownComponentModel,
    delegate: MarkdownComponent,
    style: TextStyle,
    isHeading: Boolean = false,
    childType: IElementType? = null
) {
    if (LocalRenderedTextSearch.current == null) {
        delegate(model)
    } else {
        MarkdownSearchLeaf(
            model.content, childType?.let { model.node.findChildOfType(it) } ?: model.node,
            style, isHeading = isHeading
        )
    }
}

@Composable
private fun MarkdownSearchLeaf(
    source: String,
    node: ASTNode,
    style: TextStyle,
    modifier: Modifier = Modifier,
    isHeading: Boolean = false
) {
    val binding = rememberRenderedTextSearchBinding()
    val settings = annotatorSettings()
    val text = buildAnnotatedString {
        pushStyle(style.toSpanStyle())
        buildMarkdownAnnotatedString(content = source, node = node, annotatorSettings = settings)
        pop()
    }
    val highlighted = highlightRenderedText(
        text, LocalRenderedTextSearch.current?.query.orEmpty(),
        androidx.compose.material3.MaterialTheme.colorScheme.tertiaryContainer
    )
    com.mikepenz.markdown.compose.elements.MarkdownText(
        content = highlighted,
        node = node,
        sourceContent = source,
        style = style,
        modifier = modifier.then(if (isHeading) Modifier.semantics { heading() } else Modifier).then(binding.modifier),
        extendedSpans = com.mikepenz.markdown.compose.LocalMarkdownExtendedSpans.current.extendedSpans?.invoke(),
        onTextLayout = { result, _ -> binding.onTextLayout(result) }
    )
}

/** Match the existing untruncated table rows, including cell semantics and horizontal scrolling. */
@Composable
internal fun MarkdownSearchTableRow(
    content: String,
    row: ASTNode,
    tableWidth: Dp,
    style: TextStyle,
    isHeader: Boolean
) {
    val padding = LocalMarkdownDimens.current.tableCellPadding
    val rowIndex = if (isHeader) 0 else LocalTableRowIndex.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.widthIn(tableWidth).then(if (isHeader) Modifier.height(IntrinsicSize.Max) else Modifier)
    ) {
        row.children.filter { it.type == GFMTokenTypes.CELL }.forEachIndexed { column, cell ->
            Column(Modifier.padding(padding).weight(1f).semantics {
                if (isHeader) heading()
                collectionItemInfo = CollectionItemInfo(rowIndex, 1, column, 1)
            }) {
                MarkdownSearchLeaf(content, cell, if (isHeader) style.copy(fontWeight = FontWeight.Bold) else style)
            }
        }
    }
}
