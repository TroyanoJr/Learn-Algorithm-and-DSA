package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val avlScenarios = listOf("LL" to listOf(30, 20, 10), "RR" to listOf(10, 20, 30),
    "LR" to listOf(30, 10, 20), "RL" to listOf(10, 30, 20))
internal data class AvlPosition(val node: AvlLessonNode, val x: Dp, val y: Dp, val parent: Int?)
internal data class AvlSceneGeometry(val width: Float, val height: Float, val rootX: Float, val rootY: Float,
    val spread: Float, val rowGap: Float, val nodeWidth: Float, val nodeHeight: Float)
internal fun avlSceneGeometry(nodeWidth: Float, nodeHeight: Float): AvlSceneGeometry {
    require(nodeWidth.isFinite() && nodeHeight.isFinite() && nodeWidth > 0f && nodeHeight > 0f)
    val spread = maxOf(72f, nodeWidth / 2f + 12f)
    val rowGap = maxOf(75f, nodeHeight + 12f)
    val width = maxOf(300f, 3f * spread + nodeWidth + 20f, 3f * nodeWidth + 44f)
    val rootY = maxOf(35f, nodeHeight / 2f + 10f)
    val height = maxOf(260f, rootY + 2f * rowGap + nodeHeight / 2f + 10f)
    return AvlSceneGeometry(width, height, width / 2f, rootY, spread, rowGap, nodeWidth, nodeHeight)
}
private val defaultAvlGeometry = avlSceneGeometry(50f, 40f)
internal fun avlPositions(root: AvlLessonNode, geometry: AvlSceneGeometry = defaultAvlGeometry): List<AvlPosition> {
    val result = mutableListOf<AvlPosition>()
    fun visit(node: AvlLessonNode?, x: Float, y: Float, spread: Float, parent: Int?) {
        if (node == null) return
        result += AvlPosition(node, x.dp, y.dp, parent)
        visit(node.left, x - spread, y + geometry.rowGap, spread / 2f, node.key)
        visit(node.right, x + spread, y + geometry.rowGap, spread / 2f, node.key)
    }
    visit(root, geometry.rootX, geometry.rootY, geometry.spread, null)
    return result
}
internal fun avlInterpolatedPositions(from: AvlLessonNode, target: AvlLessonNode, progress: Float,
    geometry: AvlSceneGeometry = defaultAvlGeometry): Map<Int, Pair<Dp, Dp>> {
    val start = avlPositions(from, geometry).associateBy { it.node.key }
    val end = avlPositions(target, geometry).associateBy { it.node.key }
    val p = progress.coerceIn(0f, 1f)
    val sameNodes = start.keys == end.keys
    val ordered = end.keys.sorted()
    return end.mapValues { (id, destination) ->
        val source = start[id] ?: destination
        if (!sameNodes || ordered.size != 3) {
            (source.x.value + (destination.x.value - source.x.value) * p).dp to
                (source.y.value + (destination.y.value - source.y.value) * p).dp
        } else {
            val lane = geometry.rootX + (ordered.indexOf(id) - 1) * (geometry.nodeWidth + 12f)
            val x = when {
                p < 1f / 3f -> source.x.value + (lane - source.x.value) * (3f * p)
                p < 2f / 3f -> lane
                else -> lane + (destination.x.value - lane) * (3f * p - 2f)
            }
            val vertical = ((p - 1f / 3f) * 3f).coerceIn(0f, 1f)
            x.dp to (source.y.value + (destination.y.value - source.y.value) * vertical).dp
        }
    }
}
internal data class AvlVisualEdge(val parent: Int, val child: Int, val opacity: Float)
internal fun avlMotionLanes(keys: List<Int>, geometry: AvlSceneGeometry): Map<Int, Float> {
    val ordered = keys.distinct().sorted()
    return ordered.mapIndexed { index, key -> key to (geometry.rootX +
        (index - (ordered.size - 1) / 2f) * (geometry.nodeWidth + 12f)) }.toMap()
}
internal fun avlMotionCircleBounds(x: Float, y: Float, nodeHeight: Float, diameter: Float): Rect2D {
    val cy = y + (nodeHeight - diameter) / 2f
    return Rect2D(x - diameter / 2f, cy - diameter / 2f, diameter, diameter)
}
private data class AvlAnimatedNode(val x: Animatable<Float, AnimationVector1D>, val y: Animatable<Float, AnimationVector1D>,
    val alpha: Animatable<Float, AnimationVector1D>)
internal fun avlTransitionEdges(from: AvlLessonNode, target: AvlLessonNode, progress: Float): List<AvlVisualEdge> {
    fun edges(root: AvlLessonNode): Set<Pair<Int, Int>> = avlPositions(root).mapNotNull { item ->
        item.parent?.let { it to item.node.key }
    }.toSet()
    val before = edges(from)
    val after = edges(target)
    val p = ((progress.coerceIn(0f, 1f) - 1f / 3f) * 3f).coerceIn(0f, 1f)
    return (before + after).sortedWith(compareBy({ it.first }, { it.second })).mapNotNull { edge ->
        val opacity = when {
            edge in before && edge in after -> 1f
            edge in before -> 1f - p
            else -> p
        }
        if (opacity <= 0f) null else AvlVisualEdge(edge.first, edge.second, opacity)
    }
}

@Composable
internal fun AvlRotationVisualizationCard(title: String) {
    var scenarioIndex by rememberSaveable { mutableStateOf(0) }
    val (name, keys) = avlScenarios[scenarioIndex]
    val frames = remember(keys) { AvlTeachingTrace.scenario(keys) }
    val playback = rememberVisualizerPlaybackState(frames.size, key = scenarioIndex)
    val viewport = rememberVisualizerCanvasState(key = scenarioIndex)
    var resetGeneration by remember(scenarioIndex) { mutableIntStateOf(0) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var expanded by rememberSaveable { mutableStateOf(autoExpand) }
    if (!autoExpand) ArrayWindowButton("Open AVL rotations") { expanded = true }
    if (!expanded) return
    val index = playback.safeStepIndex
    val base = androidx.compose.material3.LocalTextStyle.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val measured = remember(frames, base, density, measurer) {
        val nodes = frames.flatMap { avlPositions(it.root) }.map { it.node }
        val keyStyle = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
        val badgeStyle = base.merge(TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))
        val keyWidth = nodes.maxOf { measurer.measure(it.key.toString(), keyStyle).size.width }
        val keyHeight = nodes.maxOf { measurer.measure(it.key.toString(), keyStyle).size.height }
        val badgeWidth = nodes.maxOf { measurer.measure("h${it.height} · BF=${it.balance}", badgeStyle).size.width }
        val badgeHeight = nodes.maxOf { measurer.measure("h${it.height} · BF=${it.balance}", badgeStyle).size.height }
        val diameter = maxOf(42f, with(density) { keyWidth.toDp().value } + 16f, with(density) { keyHeight.toDp().value } + 16f)
        val width = maxOf(diameter, with(density) { badgeWidth.toDp().value })
        val height = diameter + 2f + with(density) { badgeHeight.toDp().value }
        avlSceneGeometry(width, height) to diameter
    }
    val geometry = measured.first
    val diameter = measured.second
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val current = avlPositions(frames[index].root, geometry).associateBy { it.node.key }
    val allKeys = remember(frames) { frames.flatMap { avlPositions(it.root) }.map { it.node.key }.distinct().sorted() }
    val allEdges = remember(frames) { frames.flatMap { avlTransitionEdges(it.root, it.root, 1f) }
        .map { it.parent to it.child }.distinct() }
    val targetEdges = avlTransitionEdges(frames[index].root, frames[index].root, 1f).map { it.parent to it.child }.toSet()
    val animated = remember(scenarioIndex, geometry) {
        val root = current.getValue(frames[index].root.key)
        allKeys.associateWith { key ->
            val position = current[key] ?: root
            AvlAnimatedNode(Animatable(position.x.value), Animatable(position.y.value), Animatable(if (key in current) 1f else 0f))
        }
    }
    val edgeAlpha = remember(scenarioIndex, geometry) { allEdges.associateWith { Animatable(if (it in targetEdges) 1f else 0f) } }
    var previousTarget by remember(scenarioIndex, geometry) { mutableIntStateOf(index) }
    var labelIndex by remember(scenarioIndex, geometry) { mutableIntStateOf(index) }
    var seenReset by remember(scenarioIndex, geometry) { mutableIntStateOf(resetGeneration) }
    var motionActive by remember(scenarioIndex, geometry) { mutableStateOf(false) }
    var automaticMotion by remember(scenarioIndex, geometry) { mutableStateOf(false) }
    // A phase belongs to a target, not to an effect invocation. Pause and speed
    // changes cancel the tween but keep both the displayed positions and phase.
    var motionPhase by remember(scenarioIndex, geometry) { mutableIntStateOf(3) }
    LaunchedEffect(scenarioIndex, geometry, index, resetGeneration, speed, playback.isPlaying) {
        if (seenReset != resetGeneration) {
            seenReset = resetGeneration; previousTarget = index; labelIndex = index; motionActive = false; motionPhase = 3
            animated.forEach { (key, node) ->
                val destination = current[key] ?: current.getValue(frames[index].root.key)
                node.x.snapTo(destination.x.value); node.y.snapTo(destination.y.value); node.alpha.snapTo(if (key in current) 1f else 0f)
            }
            edgeAlpha.forEach { (edge, alpha) -> alpha.snapTo(if (edge in targetEdges) 1f else 0f) }
        } else {
            val changed = previousTarget != index
            if (changed) {
                val wasRotating = motionActive && motionPhase < 3
                if (!motionActive) labelIndex = previousTarget
                // Insertion/removal keeps existing nodes in place whenever their
                // geometry has not changed. Only actual rotations need lanes.
                motionPhase = if (wasRotating || avlIsRotationTransition(frames, previousTarget, index)) 0 else 3
                previousTarget = index; automaticMotion = playback.isPlaying; motionActive = true
            }
            if (motionActive && (playback.isPlaying || !automaticMotion || playback.isCompleted)) {
                val lanes = avlMotionLanes(allKeys, geometry)
                val duration = (playbackDelay(600L, speed) / 3).toInt().coerceAtLeast(1)
                if (motionPhase == 0) {
                    coroutineScope { animated.forEach { (key, node) ->
                        launch { node.x.animateTo(lanes.getValue(key), tween(duration)) }
                        if (key !in current) launch { node.alpha.animateTo(0f, tween(duration)) }
                    } }
                    motionPhase = 1
                }
                if (motionPhase == 1) {
                    coroutineScope {
                        animated.forEach { (key, node) -> current[key]?.let { destination ->
                            launch { node.y.animateTo(destination.y.value, tween(duration)) }
                            launch { node.alpha.animateTo(1f, tween(duration)) }
                        } }
                        edgeAlpha.forEach { (edge, alpha) -> launch { alpha.animateTo(if (edge in targetEdges) 1f else 0f, tween(duration)) } }
                    }
                    labelIndex = index
                    motionPhase = 2
                }
                if (motionPhase == 2) {
                    coroutineScope { animated.forEach { (key, node) -> current[key]?.let { destination ->
                        launch { node.x.animateTo(destination.x.value, tween(duration)) }
                    } } }
                } else if (motionPhase == 3) {
                    val insertDuration = playbackDelay(420L, speed).toInt().coerceAtLeast(1)
                    // A wholly invisible node can be placed at its true insertion
                    // position before fading in; already visible nodes never snap.
                    animated.forEach { (key, node) -> current[key]?.let { destination ->
                        if (node.alpha.value == 0f) {
                            node.x.snapTo(destination.x.value); node.y.snapTo(destination.y.value)
                        }
                    } }
                    labelIndex = index
                    coroutineScope {
                        animated.forEach { (key, node) ->
                            val destination = current[key]
                            if (destination != null) {
                                launch { node.x.animateTo(destination.x.value, tween(insertDuration)) }
                                launch { node.y.animateTo(destination.y.value, tween(insertDuration)) }
                            }
                            launch { node.alpha.animateTo(if (destination != null) 1f else 0f, tween(insertDuration)) }
                        }
                        edgeAlpha.forEach { (edge, alpha) -> launch { alpha.animateTo(if (edge in targetEdges) 1f else 0f, tween(insertDuration)) } }
                    }
                }
                motionActive = false
                motionPhase = 3
            }
        }
    }
    val detailFrames = remember(frames) { frames.map { frame ->
        CurriculumDetailFrame(
            frame.operation,
            if (frame.operation.startsWith("Rotate")) "Rebalance the subtree; preserve BST order."
            else "Insert in BST order and inspect balance.",
            listOf("Root: ${frame.root.key} · Height: ${frame.root.height}", "BF = left height − right height")
        )
    } }
    val details = curriculumStructuredDetails(detailFrames, index, scenarioIndex, tree = true)
    VisualizerModal(title = title, statusText = "$name ROTATION · INSERT ${keys.joinToString()}",
        isCompleted = playback.isCompleted, stepIndex = index, stepCount = frames.size, isPlaying = playback.isPlaying,
        layoutMode = VisualizerLayoutMode.FULL_WIDTH, structuredDetails = details, allocationScenarioKey = scenarioIndex,
        detailsScrollable = false, compactGraphChrome = true, fullWidthVisualWeight = 1.2f,
        landscapeBody = curriculumLargeTextLandscapeBody(details),
        portraitBody = curriculumLargeTextPortraitBody(details),
        onReset = { resetGeneration++; playback.reset(); viewport.reset() }, onPrevious = { playback.previous() }, onNext = { playback.next() },
        onTogglePlayback = { playback.togglePlayback() }, onClose = { resetGeneration++; playback.reset(); viewport.reset(); expanded = false },
        topContent = { LinkedListScenarioSelector(avlScenarios.mapIndexed { i, item -> i.toString() to "${item.first}: ${item.second.joinToString()}" }, scenarioIndex.toString()) { playback.reset(); scenarioIndex = it.toInt() } },
        visualContent = {
            VisualizerCanvasViewport(Modifier.fillMaxSize().testTag("curriculum-scene"), state = viewport, sequenceIdentity = scenarioIndex) {
                AvlTreeScene(frames, index, labelIndex, animated, edgeAlpha, geometry, diameter)
            }
        },
        detailsContent = { StepsCard("AVL $name", frames[index].operation, index, frames.size, playback.isCompleted,
            footer = "Height ${frames[index].root.height} · balance = left height − right height") }
    )
}

@Composable
private fun AvlTreeScene(frames: List<AvlTeachingFrame>, index: Int, labelIndex: Int, animated: Map<Int, AvlAnimatedNode>,
    edgeAlpha: Map<Pair<Int, Int>, Animatable<Float, AnimationVector1D>>, geometry: AvlSceneGeometry, diameter: Float) {
    val nodes = remember(frames, index, labelIndex) {
        frames.flatMap { avlPositions(it.root) }.associate { it.node.key to it.node } +
            avlPositions(frames[index].root).associate { it.node.key to it.node } +
            avlPositions(frames[labelIndex].root).associate { it.node.key to it.node }
    }
    val nodeSizes = remember { mutableStateMapOf<Int, IntSize>() }
    val density = LocalDensity.current
    Box(Modifier.size(geometry.width.dp, geometry.height.dp).testTag("curriculum-avl-tree")) {
        Canvas(Modifier.fillMaxSize()) {
            fun circle(key: Int): Rect2D {
                val node = animated.getValue(key)
                val height = nodeSizes[key]?.height?.let { with(density) { it.toDp().value } } ?: geometry.nodeHeight
                return avlMotionCircleBounds(node.x.value, node.y.value, height, diameter)
            }
            edgeAlpha.forEach { (edge, progress) ->
                val opacity = minOf(progress.value, animated.getValue(edge.first).alpha.value, animated.getValue(edge.second).alpha.value)
                if (opacity > 0f) {
                    val line = TreeSceneLayout.calculateBoundaryConnectionLine(circle(edge.first), circle(edge.second))
                    drawLine(TreeBlueAccent.copy(alpha = 0.6f * opacity), Offset(line.start.x.dp.toPx(), line.start.y.dp.toPx()),
                        Offset(line.end.x.dp.toPx(), line.end.y.dp.toPx()), 1.5.dp.toPx(), cap = StrokeCap.Round)
                }
            }
        }
        animated.forEach { (key, motion) ->
            val node = nodes.getValue(key)
            val measured = nodeSizes[key] ?: IntSize.Zero
            val halfWidth = with(density) { measured.width.toDp() / 2 }
            val halfHeight = with(density) { measured.height.toDp() / 2 }
            Box(Modifier.offset(motion.x.value.dp - halfWidth, motion.y.value.dp - halfHeight)
                .graphicsLayer { alpha = motion.alpha.value.coerceIn(0f, 1f) }
                .testTag("curriculum-avl-node-$key").onSizeChanged { nodeSizes[key] = it }) {
                TreeNodeCircle(value = node.key.toString(), isViolation = kotlin.math.abs(node.balance) > 1,
                    badgeLabel = "h${node.height} · BF=${node.balance}", nodeSize = diameter.dp)
            }
        }
    }
}
