package com.example.learndsandalgorithm.presentation.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarkdownExplicitTraceTest {
    @Test
    fun linkedListStateRetainsEveryNodeAndExplanation() {
        val step = parseTraceStepItem("**Bypass target** — State: `head → [12] → [19] → null`; Set `prev.next = target.next`.")
        assertEquals(TraceStepData("Bypass target", "head → [12] → [19] → null", "Set `prev.next = target.next`."), step)
    }

    @Test
    fun completeQueueAndOutputAreBothRetained() {
        val step = parseTraceStepItem("**Remove B** — State: `Queue: [C, D]; output: [A, B]`; Enqueue C then D.")
        assertEquals(TraceStepData("Remove B", "Queue: [C, D]; output: [A, B]", "Enqueue C then D."), step)
    }

    @Test
    fun mixedListIsNotRegroupedAsPartialTrace() {
        val markdown = """
            - General note about these examples.
            - **Initial** — State: `[2]`; A starting value.
            - **Append** — State: `[2, 1]`; Append 1.
        """.trimIndent()
        val blocks = parseMarkdownBlocks(markdown)
        assertEquals(3, blocks.size)
        assertTrue(blocks.all { it is MarkdownBlock.UnorderedListItem })
    }

    @Test
    fun anatomyAndMalformedExplicitStatesStayAsOrdinaryBullets() {
        assertNull(parseTraceStepItem("**First Node (`[12 | next]`)**: Holds 12."))
        assertNull(parseTraceStepItem("**Initial** — State: `[1]`"))
        val markdown = """
            - **First Node (`[12 | next]`)**: Holds 12.
            - **Last Node (`[19 | null]`)**: Holds 19.
        """.trimIndent()
        val blocks = parseMarkdownBlocks(markdown)
        assertEquals(2, blocks.size)
        assertTrue(blocks.all { it is MarkdownBlock.UnorderedListItem })
    }

    @Test
    fun explicitSequenceKeepsStepOrder() {
        val markdown = """
            - **Initial** — State: `[9, 4, 3, 1, 0, 7]`; Before the swap.
            - **Sift down index 1** — State: `[9, 0, 3, 1, 4, 7]`; Swap 4 and 0.
            - **Sift down index 0** — State: `[0, 9, 3, 1, 4, 7]`; Swap 9 and 0.
            - **Continue** — State: `[0, 1, 3, 9, 4, 7]`; Swap 9 and 1.
        """.trimIndent()
        val sequence = parseMarkdownBlocks(markdown).single() as MarkdownBlock.TraceSequenceBlock
        assertEquals(listOf("[9, 4, 3, 1, 0, 7]", "[9, 0, 3, 1, 4, 7]", "[0, 9, 3, 1, 4, 7]", "[0, 1, 3, 9, 4, 7]"), sequence.steps.map { it.stateSnapshot })
    }
}
