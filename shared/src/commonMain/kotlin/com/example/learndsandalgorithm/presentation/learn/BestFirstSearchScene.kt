package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class BestFirstPrunePresentation(val id: String, val bound: Int, val threshold: Int)
internal enum class BestFirstQueueState { INITIAL_EMPTY, POPULATED, EMPTIED_BY_PRUNING, FINISHED_EMPTY }
internal data class BestFirstSearchSceneFrame(val step: BestFirstSearchStep, val queueNodes: List<PqNode>, val orderedQueueIds: List<String>, val queueCapacity: Int, val extracted: PqNode?, val showActualCost: Boolean, val incumbent: PqNode?, val pruned: List<BestFirstPrunePresentation>, val queueState: BestFirstQueueState, val isTerminal: Boolean)
internal object BestFirstSearchSceneBuilder {
    fun build(steps: List<BestFirstSearchStep>): List<BestFirstSearchSceneFrame> {
        var incumbent: PqNode? = null
        val queueCapacity = steps.maxOfOrNull { it.priorityQueue.size } ?: 0
        return steps.map { step ->
            if (step.action == BestFirstAction.FOUND_FEASIBLE) incumbent = step.extractedNode
            val queueState = when {
                step.action == BestFirstAction.INIT -> BestFirstQueueState.INITIAL_EMPTY
                step.action == BestFirstAction.PRUNE_REMAINING_PQ -> BestFirstQueueState.EMPTIED_BY_PRUNING
                step.isTerminal -> BestFirstQueueState.FINISHED_EMPTY
                else -> BestFirstQueueState.POPULATED
            }
            BestFirstSearchSceneFrame(step, step.priorityQueue, step.priorityQueue.map(PqNode::id), queueCapacity, step.extractedNode, step.action == BestFirstAction.FOUND_FEASIBLE, incumbent, step.prunedNodes.map { BestFirstPrunePresentation(it.id, it.bound, requireNotNull(step.incumbentCost)) }, queueState, step.isTerminal)
        }
    }
}
internal data class BestFirstSearchSceneLayout(val width: Float, val height: Float = 208f, val queue: List<Rect2D>, val extracted: Rect2D, val pruned: Rect2D)
internal object BestFirstSearchSceneLayoutCalculator {
    // Two text lines per pruned node, in separate columns below the proof heading.
    fun prunedNodeSlots(region: Rect2D, count: Int): List<Rect2D> {
        require(count >= 0)
        if (count == 0) return emptyList()
        val gap = 3f
        val width = (region.width - 10f - gap * (count - 1)) / count
        require(width > 0f)
        return List(count) { index ->
            Rect2D(region.left + 5f + index * (width + gap), region.top + 18f, width, region.height - 20f)
        }
    }

    fun calculate(queueCount: Int = 4): BestFirstSearchSceneLayout {
        val count = queueCount.coerceAtLeast(1)
        val cardWidth = 84f; val gap = 8f
        // Header, subtitle, incumbent, and pruning card need this minimum even when the queue is empty.
        val width = maxOf(422f, 36f + count * cardWidth + (count - 1) * gap)
        val queue = List(queueCount) { Rect2D(18f + it * (cardWidth + gap), 68f, cardWidth, 46f) }
        return BestFirstSearchSceneLayout(width, queue = queue, extracted = Rect2D(18f, 142f, 184f, 45f), pruned = Rect2D(218f, 142f, width - 236f, 45f))
    }
}
@Composable internal fun BestFirstSearchSceneRenderer(frame: BestFirstSearchSceneFrame, steps: List<BestFirstSearchStep>, scenes: List<BestFirstSearchSceneFrame>, stepIndex: Int, resetGeneration: Int, modifier: Modifier = Modifier) {
    val layout = remember(frame.queueCapacity) { BestFirstSearchSceneLayoutCalculator.calculate(frame.queueCapacity) }; val measure = rememberTextMeasurer(cacheSize = 128)
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val motion = rememberBacktrackingMotion(stepIndex, speed, resetGeneration) { lo, hi ->
        bbQueueExtraction(steps[lo], steps[hi])
    }
    VisualizerCanvasViewport(modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, rememberVisualizerCanvasState(key = "best-first-search")) {
        Canvas(Modifier.size(layout.width.dp, layout.height.dp)) {
            val edge = backtrackingMotionEdge(stepIndex, motion.value, scenes.size)
                ?.takeIf { bbQueueExtraction(steps[it.lower], steps[it.upper]) }
            val progress = edge?.progress ?: 1f
            val frame = edge?.let { scenes[if (progress <= 0f) it.lower else it.upper] } ?: frame
            val extracting = edge != null && progress > 0f && progress < 1f
            fun label(v: String, r: Rect2D, c: Color = Color.White, size: Int = 9) { val m = measure.measure(v, TextStyle(fontSize = size.sp, fontWeight = FontWeight.Bold), constraints = Constraints(maxWidth = (r.width - 10f).dp.roundToPx().coerceAtLeast(1))); drawText(textLayoutResult = m, topLeft = Offset((r.left + 5).dp.toPx(), (r.top + 7).dp.toPx()), color = c) }
            fun card(r: Rect2D, c: Color) { drawRoundRect(Color(0xFF13131C), Offset(r.left.dp.toPx(),r.top.dp.toPx()), Size(r.width.dp.toPx(),r.height.dp.toPx()), CornerRadius(7.dp.toPx())); drawRoundRect(c, Offset(r.left.dp.toPx(),r.top.dp.toPx()),Size(r.width.dp.toPx(),r.height.dp.toPx()),CornerRadius(7.dp.toPx()),style=Stroke(1.dp.toPx())) }
            label("PQ · MIN-BOUND FIRST", Rect2D(18f, 16f, 198f, 20f), Color(0xFF38BDF8), 10); label("Logical order — not a heap-array diagram", Rect2D(18f, 38f, 380f, 16f), Color(0xFF9CA3AF), 8)
            val incumbentLabel = frame.incumbent?.let { "INCUMBENT ${it.id}" } ?: "INCUMBENT ∞"
            val incumbentDetail = frame.incumbent?.let { "cost ${it.cost}" + if (frame.isTerminal) " · OPTIMAL" else "" } ?: "no feasible solution"
            label(incumbentLabel, Rect2D(226f, 9f, layout.width - 244f, 16f), Color(0xFF10B981), 9)
            label(incumbentDetail, Rect2D(226f, 23f, layout.width - 244f, 16f), Color(0xFF10B981), 8)
            fun queueCard(node: PqNode, index: Int, r: Rect2D) {
                val color = if (index == 0) Color(0xFFFA6E13) else Color(0xFF526071)
                card(r, color)
                val labelRect = r.copy(width = layout.queue.first().width)
                label(if (index == 0) "TOP (MIN)" else "priority ${index + 1}", labelRect, if (index == 0) color else Color(0xFF9CA3AF), 7)
                label("${node.id} · LB ${node.bound}", labelRect.copy(top = r.top + 17), Color.White, 9)
            }
            if (extracting && edge != null) {
                val before = scenes[edge.lower]
                val after = scenes[edge.upper]
                val shift = bbQueueShift(progress)
                after.queueNodes.forEachIndexed { index, node ->
                    val r = bbQueueMixRect(layout.queue[index + 1], layout.queue[index], shift)
                    queueCard(node, if (shift >= 1f) index else index + 1, r)
                }
                val first = before.queueNodes.first()
                val origin = layout.queue.first()
                // First drop into the dedicated extraction region, then widen and compact queue.
                val r = bbExtractedRect(origin, layout.extracted, progress)
                if (shift < .8f) queueCard(first, 0, r) else {
                    card(r, Color(0xFFFA6E13))
                    val labelRect = r.copy(width = 160f)
                    label("EXTRACTED ${first.id}", labelRect)
                    label("lower bound ${first.bound}", labelRect.copy(top = r.top + 18f), Color.White, 8)
                }
            } else {
                frame.queueNodes.forEachIndexed { index, node -> queueCard(node, index, layout.queue[index]) }
                if (frame.orderedQueueIds.isEmpty()) label(when (frame.queueState) { BestFirstQueueState.INITIAL_EMPTY -> "QUEUE EMPTY · waiting for candidates"; BestFirstQueueState.EMPTIED_BY_PRUNING -> "QUEUE CLEARED · ${frame.pruned.size} nodes safely pruned"; BestFirstQueueState.FINISHED_EMPTY -> "QUEUE EMPTY · search complete"; else -> "QUEUE EMPTY" }, Rect2D(18f, 82f, layout.width - 36f, 22f), Color(0xFF9CA3AF), 9)
                frame.extracted?.let { n -> card(layout.extracted, if (frame.showActualCost) Color(0xFF10B981) else Color(0xFFFA6E13)); label("EXTRACTED ${n.id}", layout.extracted); label("lower bound ${n.bound}" + if (frame.showActualCost) " · cost ${n.cost}" else "", layout.extracted.copy(top = 160f), Color.White, 8) }
            }
            if (frame.pruned.isNotEmpty()) {
                card(layout.pruned, Color(0xFFEF4444))
                val proof = "PRUNED · min ${frame.pruned.minOf { it.bound }} ≥ ${frame.pruned.first().threshold} · ${frame.pruned.size} nodes"
                label(proof, layout.pruned.copy(top = layout.pruned.top - 3f), Color(0xFFEF4444), 8)
                val slots = BestFirstSearchSceneLayoutCalculator.prunedNodeSlots(layout.pruned, frame.pruned.size)
                frame.pruned.forEachIndexed { index, node ->
                    val slot = slots[index]
                    // Labels have separate baselines; a long joined string cannot wrap onto the proof.
                    label(node.id, slot.copy(top = slot.top - 6f), Color.White, 8)
                    label("LB ${node.bound}", slot.copy(top = slot.top + 5f), Color(0xFF9CA3AF), 8)
                }
            }
        }
    }
}
