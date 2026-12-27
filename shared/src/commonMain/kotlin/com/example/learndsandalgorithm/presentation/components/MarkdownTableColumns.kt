package com.example.learndsandalgorithm.presentation.components

internal data class TableColumnMetric(val minimum: Float, val preferred: Float)
internal data class MarkdownTablePlan(val widths: List<Float>, val requiresScroll: Boolean)

/** Allocate spare width toward longer cells; never compress below measured token widths. */
internal fun allocateMarkdownTableColumns(metrics: List<TableColumnMetric>, available: Float): MarkdownTablePlan {
    if (metrics.isEmpty()) return MarkdownTablePlan(emptyList(), false)
    val minimum = metrics.map { it.minimum }
    val minimumTotal = minimum.sum()
    if (minimumTotal > available) {
        // Wide tables keep reasonable reading widths instead of wrapping every word.
        return MarkdownTablePlan(metrics.map { maxOf(it.minimum, it.preferred.coerceAtMost(140f)) }, true)
    }
    val extra = (available - minimumTotal).coerceAtLeast(0f)
    val demand = metrics.map { (it.preferred - it.minimum).coerceAtLeast(0f) }
    val demandTotal = demand.sum()
    val towardDemand = minOf(extra, demandTotal)
    val leftover = (extra - towardDemand) / metrics.size
    return MarkdownTablePlan(minimum.mapIndexed { i, width ->
        width + (if (demandTotal > 0f) towardDemand * demand[i] / demandTotal else 0f) + leftover
    }, false)
}

/** Preserve the owner-accepted layout for these two exact educational trace tables. */
internal fun usesLegacyMarkdownTableLayout(headers: List<String>): Boolean =
    headers == listOf("Step", "Action", "Queue after action", "Visited") ||
        headers == listOf("Operation", "Physical slots 0–4", "Logical order (front → rear)", "Front index", "Rear index", "Next rear", "Size")
