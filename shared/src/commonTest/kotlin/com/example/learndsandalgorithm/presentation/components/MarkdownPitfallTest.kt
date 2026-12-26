package com.example.learndsandalgorithm.presentation.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkdownPitfallTest {
    @Test
    fun approvedHeadingIsMarkedWithoutChangingText() {
        val heading = "Key Trade-offs & Common Pitfalls"
        val blocks = parseMarkdownBlocks("## $heading\n\n1. **Unordered Keys**: Details.")
        assertEquals(MarkdownBlock.Heading(2, heading), blocks[0])
        assertTrue(blocks[0].hasPitfallMarker())
        assertFalse(blocks[1].hasPitfallMarker())
    }

    @Test
    fun approvedParagraphIsMarkedWithoutChangingText() {
        val warning = "**Critical Pitfall:** If you update `prevNode.next = newNode` first without saving the old successor, you lose the link from `prevNode` to the rest of the list. Those nodes may become unreachable unless another reference to them was retained."
        val blocks = parseMarkdownBlocks("1. **Step 1:** Set the successor.\n2. **Step 2:** Link the node.\n\n$warning")
        assertEquals(MarkdownBlock.Paragraph(warning), blocks.last())
        assertEquals(listOf(false, false, true), blocks.map { it.hasPitfallMarker() })
    }

    @Test
    fun explicitLabelsAreCaseInsensitiveAndAnchored() {
        assertTrue(MarkdownBlock.Heading(3, "common pitfalls").hasPitfallMarker())
        assertTrue(MarkdownBlock.Heading(2, "Critical Pitfall").hasPitfallMarker())
        assertTrue(MarkdownBlock.Paragraph("critical pitfall: Save the successor.").hasPitfallMarker())
        assertFalse(MarkdownBlock.Heading(2, "Discussion of Common Pitfalls").hasPitfallMarker())
        assertFalse(MarkdownBlock.Paragraph("See **Critical Pitfall:** above.").hasPitfallMarker())
        assertFalse(MarkdownBlock.Paragraph("**Critical Pitfall Prevention:** Details.").hasPitfallMarker())
    }

    @Test
    fun ordinaryBlocksAndFencedCodeAreNotMarked() {
        val markdown = """
            ## Key Applications of Hash Tables
            A paragraph about common pitfalls.
            - **Critical Pitfall:** list example
            1. **Critical Pitfall:** numbered example
            ```python
            # Common Pitfalls
            print("Critical Pitfall:")
            ```
        """.trimIndent()
        val blocks = parseMarkdownBlocks(markdown)
        assertEquals(5, blocks.size)
        assertTrue(blocks.last() is MarkdownBlock.CodeBlock)
        assertTrue(blocks.none { it.hasPitfallMarker() })
    }
}
