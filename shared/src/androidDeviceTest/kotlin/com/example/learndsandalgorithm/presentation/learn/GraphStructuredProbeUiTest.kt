package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.math.roundToInt

/** Device tests: parity is diagnostic and does not authorize an allocation. */
@OptIn(ExperimentalTestApi::class)
class GraphStructuredProbeUiTest {
    private data class TextSnapshot(
        val text: String, val width: Int, val height: Int, val lines: Int,
        val semanticOverflowWidth: Boolean, val semanticOverflowHeight: Boolean,
        val inspection: GraphTextInspection, val x: Float, val y: Float
    )

    @Test fun bfs160Normal() = verifyParity(false, 160, 1f)
    @Test fun bfs280Normal() = verifyParity(false, 280, 1f)
    @Test fun bfs160LargeFont() = verifyParity(false, 160, 1.5f)
    @Test fun bfs280LargeFont() = verifyParity(false, 280, 1.5f)
    @Test fun dijkstra160Normal() = verifyParity(true, 160, 1f)
    @Test fun dijkstra280Normal() = verifyParity(true, 280, 1f)
    @Test fun dijkstra160LargeFont() = verifyParity(true, 160, 1.5f)
    @Test fun dijkstra280LargeFont() = verifyParity(true, 280, 1.5f)

    private fun verifyParity(isDijkstra: Boolean, width: Int, scale: Float) = runComposeUiTest {
        val bfs = GraphBfsTrace.stepsForBfs()
        val dijkstra = DijkstraTrace.stepsForDijkstra()
        var graph by mutableStateOf(false) // false = BFS, true = Dijkstra
        var step by mutableIntStateOf(0)
        var paneWidth by mutableIntStateOf(280)
        var fontScale by mutableStateOf(1f)
        lateinit var measurer: TextMeasurer
        var actualDensity = 0f
        val measurements = mutableMapOf<String, GraphProbeLiveMeasurement>()
        fun measurementKey(lesson: String, index: Int, pixels: Int, scale: Float) = "$lesson/$index/$pixels/$scale"
        val recordMeasurement: (GraphProbeLiveMeasurement) -> Unit = {
            measurements[measurementKey(it.lesson, it.step, it.widthPx, it.fontScale)] = it
        }

        setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale)) {
                val currentMeasurer = rememberTextMeasurer()
                SideEffect { measurer = currentMeasurer; actualDensity = baseDensity.density }
                val width = paneWidth.dp
                val widthPx = with(LocalDensity.current) { width.roundToPx() }
                // The scroll is test-host-only; it keeps both full intrinsic panels composed.
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Column(Modifier.width(width).testTag("probe")) {
                        if (graph) DijkstraProbePanel(dijkstra, step) else GraphBfsProbePanel(bfs, step)
                    }
                    Column(Modifier.width(width).testTag("live")) {
                        if (graph) DijkstraDetailsAndStepsContent(dijkstra[step], step, dijkstra.size, GraphTransitionFrame(step, 0), 1f)
                        else GraphBfsDetailsAndStepsContent(bfs[step], step, bfs.size, GraphTransitionFrame(step, 0), 1f)
                    }
                    if (graph) DijkstraProbeLiveParityFixture(widthPx, step, recordMeasurement)
                    else BfsProbeLiveParityFixture(widthPx, step, recordMeasurement)
                }
            }
        }

        fun snapshots(tag: String): List<TextSnapshot> {
            val nodes = onAllNodes(hasAnyAncestor(hasTestTag(tag)) and hasText("", substring = true),
                useUnmergedTree = true).fetchSemanticsNodes()
            val panel = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().single()
            val results = mutableListOf<TextSnapshot>()
            runOnIdle {
                val origin = panel.positionInRoot
                nodes.forEach { node ->
                    val layouts = mutableListOf<TextLayoutResult>()
                    val action = node.config[SemanticsActions.GetTextLayoutResult].action
                    assertTrue(action != null && action(layouts), "Missing text layout for $tag")
                    assertTrue(layouts.isNotEmpty(), "Empty text layout for $tag")
                    layouts.forEach { layout ->
                        results += TextSnapshot(layout.layoutInput.text.text, layout.size.width, layout.size.height,
                            layout.lineCount, layout.didOverflowWidth, layout.didOverflowHeight,
                            inspectGraphText(layout, measurer, node, panel),
                            node.positionInRoot.x - origin.x, node.positionInRoot.y - origin.y)
                    }
                }
            }
            return results.sortedWith(compareBy(TextSnapshot::text, TextSnapshot::width, TextSnapshot::height))
        }
        fun geometry(tag: String): List<String> {
            val panel = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().single()
            val nodes = onAllNodes(hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes()
            val result = mutableListOf<String>()
            runOnIdle {
                val origin = panel.positionInRoot
                result += "panel size=${panel.size}"
                nodes.forEach { node ->
                    result += "child size=${node.size} position=${node.positionInRoot - origin} semantics=${node.config}"
                }
            }
            return result
        }

        val failures = mutableListOf<String>()
        val count = if (isDijkstra) dijkstra.size else bfs.size
        for (index in 0 until count) {
                val lesson = if (isDijkstra) "Dijkstra" else "BFS"
                val context = "lesson=$lesson scenario=default step=$index widthDp=$width fontScale=$scale"
                try {
                runOnIdle { graph = isDijkstra; step = index; paneWidth = width; fontScale = scale }
                val probe = snapshots("probe")
                val live = snapshots("live")
                fun expect(condition: Boolean, detail: String) { if (!condition) failures += "$context density=$actualDensity: $detail" }
                val widthPx = (width * actualDensity).roundToInt()
                val root = measurements[measurementKey(lesson, index, widthPx, scale)]
                expect(root != null, "missing root measurement widthPx=$widthPx")
                if (root != null && (root.liveWidth != root.widthPx || root.liveHeight != root.probeHeight))
                    expect(false, "root live=${root.liveWidth}x${root.liveHeight}, probe=${root.widthPx}x${root.probeHeight}; constraints=${root.constraints}; liveChildren=${geometry("live")}; probeChildren=${geometry("probe")}; liveText=$live; probeText=$probe")
                expect(probe.isNotEmpty(), "no probe text nodes")
                expect(live == probe, "child snapshots differ; live=$live; probe=$probe")
                if (width == 280 && scale == 1f) {
                    expect(live.all { it.inspection.completeAndVisible },
                        "incomplete, clipped or inconsistent text ${live.filterNot { it.inspection.completeAndVisible }}")
                }
                val texts = live.map { it.text }
                expect("Steps" in texts && "STEP ${index + 1} / $count" in texts, "missing Steps or counter; actual=$texts")
                if (isDijkstra) {
                    val item = dijkstra[index]
                    expect(item.explanation in texts && item.badgeText in texts, "missing explanation or badge; actual=$texts")
                    expect("CURRENT STEP" in texts &&
                        "Non-negative weights; indexed-heap model: O((V+E) log V)" in texts, "missing current step or complexity; actual=$texts")
                    expect("TENTATIVE DISTANCE & PREDECESSOR TABLE:" in texts && "MIN PRIORITY QUEUE:" in texts, "missing table or queue label; actual=$texts")
                    item.distances.forEach { (vertex, value) ->
                        expect("$vertex: ${value ?: "∞"}" in texts, "missing distance for $vertex; actual=$texts")
                        expect("pred: ${item.predecessors[vertex] ?: "—"}" in texts, "missing predecessor for $vertex; actual=$texts")
                    }
                    item.priorityQueue.forEach { expect("(${it.first}, ${it.second})" in texts, "missing queue item $it; actual=$texts") }
                    if (item.priorityQueue.isEmpty()) expect("Empty" in texts, "missing empty queue; actual=$texts")
                } else {
                    val item = bfs[index]
                    expect(item.explanation in texts && item.badgeText in texts, "missing explanation or badge; actual=$texts")
                    expect("CURRENT BFS STEP" in texts && "Complexity: O(V + E) · O(V) space" in texts, "missing current step or complexity; actual=$texts")
                    expect("QUEUE (FRONT → REAR):" in texts && "VISITED SET / DISCOVERY ORDER" in texts, "missing queue or visited label; actual=$texts")
                    item.queue.forEach { expect(it in texts, "missing queue item $it; actual=$texts") }
                    if (item.queue.isEmpty()) expect("Empty" in texts, "missing empty queue; actual=$texts")
                    expect("Set: ${item.visited.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "Empty"}" in texts, "missing visited set; actual=$texts")
                    expect("Order: ${item.visited.takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: "Empty"}" in texts, "missing discovery order; actual=$texts")
                }
                } catch (error: AssertionError) {
                    failures += "$context density=$actualDensity: inspection assertion failed: ${error.message}"
                }
        }

        // The equal-weight distance cells can be narrower than a glyph. The old
        // height-only fixture can still pass; the actual text layouts must expose it.
        if (isDijkstra && width == 160 && scale == 1f) try {
        runOnIdle { graph = true; step = 0; paneWidth = 60; fontScale = 1.5f }
        val narrowProbe = snapshots("probe")
        val narrowLive = snapshots("live")
        val narrowWidthPx = (60 * actualDensity).roundToInt()
        val narrowRoot = measurements[measurementKey("Dijkstra", 0, narrowWidthPx, 1.5f)]
        if (narrowRoot == null || narrowRoot.liveWidth != narrowRoot.widthPx || narrowRoot.liveHeight != narrowRoot.probeHeight)
            failures += "lesson=Dijkstra scenario=default step=0 widthDp=60 density=$actualDensity fontScale=1.5: root mismatch or missing; actual=$narrowRoot; liveChildren=$narrowLive; probeChildren=$narrowProbe"
        if (narrowLive != narrowProbe) failures += "lesson=Dijkstra scenario=default step=0 widthDp=60 fontScale=1.5: child snapshots differ; live=$narrowLive; probe=$narrowProbe"
        if (narrowLive.none { it.inspection.horizontalOverflow || it.inspection.clippedByPanel })
            failures += "lesson=Dijkstra scenario=default step=0 widthDp=60 fontScale=1.5: expected child overflow; actual=$narrowLive"
        } catch (error: AssertionError) {
            failures += "lesson=Dijkstra scenario=default step=0 widthDp=60 density=$actualDensity fontScale=1.5: inspection assertion failed: ${error.message}"
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n\n"))
    }

    @Test
    fun boundedLivePanelExposesVerticalChildClipping() = runComposeUiTest {
        val steps = DijkstraTrace.stepsForDijkstra()
        setContent {
            Box(Modifier.width(280.dp).height(24.dp).clipToBounds().testTag("bounded")) {
                DijkstraDetailsAndStepsContent(steps.first(), 0, steps.size, GraphTransitionFrame(0, 0), 1f)
            }
        }
        val nodes = onAllNodes(hasAnyAncestor(hasTestTag("bounded")) and hasText("", substring = true),
            useUnmergedTree = true).fetchSemanticsNodes()
        var clipped = false
        runOnIdle {
            nodes.forEach { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                if (layouts.any { it.didOverflowHeight || node.boundsInRoot.height < it.size.height }) clipped = true
            }
        }
        assertTrue(clipped, "A 24 dp clipped panel must not be certified as complete")
    }
}
