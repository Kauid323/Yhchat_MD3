package com.yhchat.canary.ui.components

import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownDocumentTest {
    @Test fun softLineBreaksStayVisibleWithoutBreakingMarkdownBlocks() {
        assertEquals("**粗体**  \n普通正文", normalizeMarkdownSoftLineBreaks("**粗体**\n普通正文"))
        assertEquals("- 第一项\n- 第二项", normalizeMarkdownSoftLineBreaks("- 第一项\n- 第二项"))
        assertEquals("标题\n---", normalizeMarkdownSoftLineBreaks("标题\n---"))
        assertEquals("|列一|列二|\n|---|---|", normalizeMarkdownSoftLineBreaks("|列一|列二|\n|---|---|"))
        assertEquals("```text\n原样\n保留\n```", normalizeMarkdownSoftLineBreaks("```text\n原样\n保留\n```"))
        assertEquals("第一行  \n第二行", normalizeMarkdownSoftLineBreaks("第一行  \n第二行"))
    }

    private fun nodes(source: String): List<ASTNode> {
        val root = MarkdownParser(GFMFlavourDescriptor(), cancellationToken = CancellationToken.NonCancellable)
            .buildMarkdownTreeFromString(source as CharSequence)
        val nodes = mutableListOf<ASTNode>()
        fun visit(node: ASTNode) {
            nodes.add(node)
            node.children.forEach(::visit)
        }
        visit(root)
        return nodes
    }

    @Test fun namedAndInlineNotesAreNumberedByFirstUseAndShareAnchors() {
        val input = "正文[^乙][^甲]，再见[^乙]。^[行内说明]\n\n[^甲]: 甲\n[^乙]：乙\n    第二行"
        val result = normalizeMarkdownFootnotes(input)
        assertTrue(result.startsWith("正文[1](footnote://n1_"))
        assertTrue(result.contains("[2](footnote://n2_"))
        assertTrue(!result.contains("###### 脚注"))
        assertTrue(markdownFootnotePopup(result.substringAfter("(footnote://").substringBefore(")").let { "footnote://$it" })?.second?.contains("乙") == true)
        assertEquals(listOf("1", "2", "1", "3"), nodes(result).mapNotNull { markdownFootnoteNumber(result, it) })
    }

    @Test fun codeEscapesAndOrdinaryLinksAreNotFootnotes() {
        val body = "`[^n]` \\[^n] [1](https://example.org) [^unknown]\n\n```md\n[^n]: 示例\n```"
        val result = normalizeMarkdownFootnotes("$body\n\n正文[^n]\n\n[^n]: 说明")
        assertTrue(result.startsWith(body.substringBefore("\n\n正文")))
        assertEquals(listOf("1"), nodes(result).mapNotNull { markdownFootnoteNumber(result, it) })
        assertTrue(!result.contains("###### 脚注"))
    }

    @Test fun standaloneDefinitionIsNotAppendedToTheArticle() {
        assertTrue(normalizeMarkdownFootnotes("正文\n\n[^1]: 单独显示").trim() == "正文")
    }

    @Test fun tableImagesStayInTheirCellsWhileOutsideImagesAreExtracted() {
        val source = "| ![头图](a.png) | 说明 |\n| --- | --- |\n" +
            "| [![图](b.png)](https://example.org) | 图片旁的文字 |\n\n![外部](outside.png)"
        val table = normalizeLoosePipeTables(source)
        val images = markdownEmbeds(table).filterIsInstance<MarkdownEmbed.Image>()
        assertEquals(listOf("outside.png"), images.map { it.url })
        val cells = nodes(table).filter { it.type == GFMTokenTypes.CELL && hasRichTableCell(it) }
        assertEquals(2, cells.size)
        val linked = cells.last().let { table.substring(it.startOffset, it.endOffset).trim() }
        val embedded = markdownEmbeds(linked).single() as MarkdownEmbed.Image
        assertEquals("b.png", embedded.url)
        assertEquals("https://example.org", embedded.link)
    }

    @Test fun htmlImagesAndEscapedPipesDoNotBreakTables() {
        val source = "图 | 内容\n--- | ---\n<img src='a.png'> | ![a\\|b](a.png)"
        val table = normalizeLoosePipeTables(source)
        assertEquals("|图|内容|\n|---|---|\n|<img src='a.png'>|![a\\|b](a.png)|", table)
        assertTrue(embeddedHtmlRanges(table).isEmpty())
    }

    @Test fun inlineMathElsewhereCannotSplitRowsFromTheirHeader() {
        val table = "|图片|说明|\n|---|---|\n|![a](a.png)|内容|"
        val document = "上文 \$x\$\n\n$table\n\n下文"
        assertEquals(listOf("上文 \$x\$", table, "下文"), splitLinkHeavyMarkdownBlocks(document))
    }

    @Test(timeout = 3000) fun pipeLikeHeaderAlwaysAdvancesAndSetextStaysAHeading() {
        val input = "--- | ---\n--- | ---\na | b"
        assertEquals("|---|---|\n|---|---|\n|a|b|", normalizeLoosePipeTables(input))
        val headings = "## h2\n\n标题 | 副标题\n---"
        assertEquals(headings, normalizeLoosePipeTables(headings))
        assertEquals(2, markdownHeadingIndex(headings).size)
    }
}
