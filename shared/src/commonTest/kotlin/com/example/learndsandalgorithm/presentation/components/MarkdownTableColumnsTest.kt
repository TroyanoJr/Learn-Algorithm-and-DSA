package com.example.learndsandalgorithm.presentation.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkdownTableColumnsTest {
    @Test fun compactNumericTableFits() {
        val plan = allocateMarkdownTableColumns(listOf(TableColumnMetric(36f, 36f), TableColumnMetric(44f, 64f), TableColumnMetric(49f, 78f), TableColumnMetric(36f, 48f)), 262f)
        assertFalse(plan.requiresScroll)
        assertEquals(262f, plan.widths.sum(), 0.01f)
        assertTrue(plan.widths[2] > plan.widths[0])
    }
    @Test fun wideTableScrollsWithoutCrushingTokens() {
        val metrics = List(7) { TableColumnMetric(60f, 100f) }
        val plan = allocateMarkdownTableColumns(metrics, 260f)
        assertTrue(plan.requiresScroll)
        assertEquals(List(7) { 100f }, plan.widths)
    }
    @Test fun largerFontCanTriggerSafeFallback() {
        val metrics = listOf(TableColumnMetric(50f, 75f), TableColumnMetric(100f, 200f), TableColumnMetric(90f, 140f))
        assertFalse(allocateMarkdownTableColumns(metrics, 240f).requiresScroll)
        assertTrue(allocateMarkdownTableColumns(metrics, 239f).requiresScroll)
    }
    @Test fun extraSpaceAfterPreferredWidthsIsShared() {
        val plan = allocateMarkdownTableColumns(listOf(TableColumnMetric(40f, 50f), TableColumnMetric(40f, 70f)), 200f)
        assertEquals(listOf(90f, 110f), plan.widths)
    }
    @Test fun emptyMetricsAreSafe() {
        assertEquals(MarkdownTablePlan(emptyList(), false), allocateMarkdownTableColumns(emptyList(), 0f))
    }
    @Test fun bfsAndDequeUseOriginalLayout() {
        assertTrue(usesLegacyMarkdownTableLayout(listOf("Step", "Action", "Queue after action", "Visited")))
        assertTrue(usesLegacyMarkdownTableLayout(listOf("Operation", "Physical slots 0–4", "Logical order (front → rear)", "Front index", "Rear index", "Next rear", "Size")))
    }
    @Test fun otherTablesKeepAdaptiveLayout() {
        assertFalse(usesLegacyMarkdownTableLayout(listOf("Pass", "i before", "total after", "i next")))
        assertFalse(usesLegacyMarkdownTableLayout(listOf("Operation", "Queue (front → rear)", "Front", "Next rear")))
        assertFalse(usesLegacyMarkdownTableLayout(listOf("Step", "Action", "Queue", "Visited")))
    }
}
