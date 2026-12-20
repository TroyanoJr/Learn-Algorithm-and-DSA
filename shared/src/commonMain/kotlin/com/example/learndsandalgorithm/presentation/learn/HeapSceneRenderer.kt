package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity

private val CanvasBranchDefaultColor = Color(0xFF38BDF8)
private val CanvasBranchHighlightColor = Color(0xFFFA6E13)

/**
 * Single Canvas-based graphical renderer for [VisualizationScene] produced by [HeapSceneBuilder].
 * Draws all tree nodes, boundary connection lines, values, labels, array cells, and indices
 * inside one unified Canvas and coordinate space.
 */
@Composable
internal fun HeapSceneRenderer(
    scene: VisualizationScene,
    sequenceCounts: Pair<Int, Int> = heapSequenceCounts(listOf(scene)),
    sequence: List<VisualizationScene> = listOf(scene),
    motionSteps: Set<Int> = emptySet(),
    recordedBuildSwaps: Map<Int, List<Pair<Int, Int>>> = emptyMap(),
    transitionEpoch: Int = 0,
    modifier: Modifier = Modifier,
    viewportState: VisualizerCanvasState = rememberVisualizerCanvasState()
) {
    val textMeasurer = rememberTextMeasurer()
    val requirementsOwner = LocalVisualizerSceneRequirements.current
    val reportId = remember { Any() }
    val density = LocalDensity.current.density
    val measurement = requirementsOwner?.viewportMeasurements?.values?.singleOrNull()
        ?.takeIf { it.sequenceIdentity == sequence }
    val viewportSize = measurement?.viewport ?: androidx.compose.ui.unit.IntSize.Zero
    val contentSize = measurement?.content ?: androidx.compose.ui.unit.IntSize.Zero
    val candidateFit = heapCandidateFit(sequenceCounts, viewportSize.width, viewportSize.height, density)
    val actualFit = if (viewportSize.width > 0 && viewportSize.height > 0 && contentSize.width > 0 && contentSize.height > 0)
        minOf(1f, viewportSize.width.toFloat() / contentSize.width, viewportSize.height.toFloat() / contentSize.height) else null
    DisposableEffect(requirementsOwner, reportId) {
        onDispose { requirementsOwner?.responsiveHeaps?.remove(reportId) }
    }
    SideEffect {
        if (requirementsOwner != null) {
            if (measurement != null && !measurement.hasUserInteracted && candidateFit != null && actualFit != null &&
                heapCandidateContentSize(sequenceCounts, viewportSize.width, viewportSize.height, density) == contentSize &&
                candidateFit == actualFit) {
                requirementsOwner.responsiveHeaps[reportId] = ResponsiveHeapRequirements(sequenceCounts, actualFit, sequence)
            } else requirementsOwner.responsiveHeaps.remove(reportId)
        }
    }
    val lastIndex = remember(sequence, transitionEpoch) { intArrayOf(scene.stepIndex) }
    val fromIndex = remember(sequence, transitionEpoch, scene.stepIndex) {
        val old = lastIndex[0]
        lastIndex[0] = scene.stepIndex
        old.takeIf { heapAdjacentMotionStep(it, scene.stepIndex, motionSteps) }
    }
    val previousScene = fromIndex?.let { sequence.getOrNull(it) }
    val buildSwaps = fromIndex?.let { recordedBuildSwaps[maxOf(it, scene.stepIndex)] }.orEmpty()
    val reverseBuild = fromIndex != null && fromIndex > scene.stepIndex
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val progress = remember(sequence, transitionEpoch, scene.stepIndex) { Animatable(if (previousScene == null) 1f else 0f) }
    LaunchedEffect(progress, speed) {
        if (previousScene != null) progress.animateTo(1f, tween(durationMillis = playbackDelay(280L, speed).toInt(), easing = LinearEasing))
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value

        val treeSubScene = scene.subScenes.firstOrNull { it.subPaneId == "heap_tree" }
        val arraySubScene = scene.subScenes.firstOrNull { it.subPaneId == "heap_array" }
        val oldTree = previousScene?.subScenes?.firstOrNull { it.subPaneId == "heap_tree" }
        val oldArray = previousScene?.subScenes?.firstOrNull { it.subPaneId == "heap_array" }

        val treeElementCount = sequenceCounts.first
        val arrayElementCount = sequenceCounts.second

        val layout = HeapSceneLayout.calculateLayout(
            treeElementCount = treeElementCount,
            arrayElementCount = arrayElementCount,
            availableWidthDp = widthDp,
            availableHeightDp = heightDp
        )

        val canvasWidthDp = maxOf(widthDp, layout.requiredSceneWidth)
        val canvasHeightDp = maxOf(heightDp, layout.requiredSceneHeight)

        VisualizerCanvasViewport(
            modifier = modifier.fillMaxSize(),
            mode = VisualizerCanvasMode.HYBRID,
            state = viewportState,
            sequenceIdentity = sequence
        ) {
            Canvas(
                modifier = Modifier.size(canvasWidthDp.dp, canvasHeightDp.dp)
            ) {
                // ==========================================
                // 1. DRAW TREE CONNECTIONS (Boundary-to-Boundary)
                // ==========================================
                treeSubScene?.connections?.forEach { conn ->
                    val line = layout.treeConnectionLines[conn.connectionKey]
                    if (line != null) {
                        val startPx = Offset(line.start.x.dp.toPx(), line.start.y.dp.toPx())
                        val endPx = Offset(line.end.x.dp.toPx(), line.end.y.dp.toPx())
                        val isHigh = conn.visualState == ConnectionVisualState.HIGHLIGHTED
                        val strokeW = if (isHigh) 3.dp.toPx() else 1.5.dp.toPx()
                        val color = if (isHigh) CanvasBranchHighlightColor else CanvasBranchDefaultColor.copy(alpha = 0.6f)

                        drawLine(
                            color = color,
                            start = startPx,
                            end = endPx,
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round
                        )
                    }
                }

                // ==========================================
                // 2. DRAW TREE NODES & COLLISION-FREE BADGES
                // ==========================================
                heapBuildTransitionEntities(oldTree?.entities.orEmpty(), treeSubScene?.entities.orEmpty(), layout.treeNodeBounds, progress.value, buildSwaps, reverseBuild).forEach { item ->
                    val entity = item.entity
                    val rect = item.bounds
                    val alpha = item.alpha
                    if (alpha > 0f) {
                        val centerPx = Offset(rect.center.x.dp.toPx(), rect.center.y.dp.toPx())
                        val radiusPx = (rect.width.dp.toPx()) / 2f

                        val isHigh = entity.visualState == EntityVisualState.ACTIVE || entity.visualState == EntityVisualState.TARGET
                        val isVis = entity.visualState == EntityVisualState.VISITED
                        val isViol = entity.visualState == EntityVisualState.VIOLATION

                        val bgColor = when {
                            isViol -> Color(0xFF381212)
                            isHigh -> Color(0xFF2A1C12)
                            isVis -> Color(0xFF123820)
                            else -> Color(0xFF13233A)
                        }

                        val borderColor = when {
                            isViol -> TreeRedAccent
                            isHigh -> TreeOrangeAccent
                            isVis -> TreeGreenAccent
                            else -> TreeCardBorderColor
                        }

                        // Background fill
                        drawCircle(color = bgColor.copy(alpha = bgColor.alpha * alpha), center = centerPx, radius = radiusPx)

                        // Border stroke
                        drawCircle(
                            color = borderColor.copy(alpha = borderColor.alpha * alpha),
                            center = centerPx,
                            radius = radiusPx,
                            style = Stroke(width = 1.5.dp.toPx())
                        )

                        // Node Value Text (Centered inside circle)
                        val textLayout = textMeasurer.measure(
                            text = entity.dataValue,
                            style = TextStyle(
                                color = (if (isViol) TreeRedAccent else if (isHigh) TreeOrangeAccent else TreeTextPrimary).copy(alpha = alpha),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        drawText(
                            textLayoutResult = textLayout,
                            topLeft = Offset(
                                x = centerPx.x - textLayout.size.width / 2f,
                                y = centerPx.y - textLayout.size.height / 2f
                            )
                        )

                        // Badge Label (Collision-Free Outer Placement)
                        if (entity.badgeLabel != null) {
                            val badgeLayout = textMeasurer.measure(
                                text = entity.badgeLabel,
                                style = TextStyle(
                                    color = (if (isViol) TreeRedAccent else if (isHigh) TreeOrangeAccent else TreeBlueAccent).copy(alpha = alpha),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )

                            // Extract slot index from slotKey ("tree_slot:i")
                            val slotIdx = entity.slotKey.substringAfter("tree_slot:").toIntOrNull() ?: 0

                            // Placement Strategy:
                            // Slot 0 (Root): Above root node (no parent branch exists above root).
                            // Left Child (odd slot): Left side of node (incoming parent branch arrives from top-right).
                            // Right Child (even slot): Right side of node (incoming parent branch arrives from top-left).
                            val badgeTopLeft = when {
                                slotIdx == 0 -> Offset(
                                    x = centerPx.x - badgeLayout.size.width / 2f,
                                    y = centerPx.y - radiusPx - badgeLayout.size.height - 4.dp.toPx()
                                )
                                slotIdx % 2 != 0 -> Offset(
                                    x = centerPx.x - radiusPx - badgeLayout.size.width - 3.dp.toPx(),
                                    y = centerPx.y - badgeLayout.size.height / 2f
                                )
                                else -> Offset(
                                    x = centerPx.x + radiusPx + 3.dp.toPx(),
                                    y = centerPx.y - badgeLayout.size.height / 2f
                                )
                            }

                            drawText(
                                textLayoutResult = badgeLayout,
                                topLeft = badgeTopLeft
                            )
                        }
                    }
                }

                // ==========================================
                // 3. DRAW ARRAY CELLS & INDEX LABELS
                // ==========================================
                // Array cells and index labels are structural slots; only their values move.
                val currentArray = arraySubScene?.entities.orEmpty()
                val occupiedSlots = currentArray.map { it.slotKey }.toSet()
                val removedSlots = oldArray?.entities.orEmpty().filter { it.slotKey !in occupiedSlots }
                (currentArray + removedSlots).forEach { entity ->
                    val rect = layout.arrayCellBounds[entity.slotKey] ?: return@forEach
                    val alpha = if (entity.slotKey in occupiedSlots) 1f else 1f - progress.value
                    val high = entity.visualState == EntityVisualState.ACTIVE || entity.visualState == EntityVisualState.TARGET
                    val visited = entity.visualState == EntityVisualState.VISITED
                    val violation = entity.visualState == EntityVisualState.VIOLATION
                    val fill = when { violation -> Color(0xFF381212); high -> Color(0xFF2A1C12); visited -> Color(0xFF123820); else -> Color(0xFF13233A) }
                    val border = when { violation -> TreeRedAccent; high -> TreeOrangeAccent; visited -> TreeGreenAccent; else -> TreeCardBorderColor }
                    val topLeft = Offset(rect.left.dp.toPx(), rect.top.dp.toPx())
                    val size = Size(rect.width.dp.toPx(), rect.height.dp.toPx())
                    val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    drawRoundRect(fill.copy(alpha = fill.alpha * alpha), topLeft, size, radius)
                    drawRoundRect(border.copy(alpha = border.alpha * alpha), topLeft, size, radius, style = Stroke(width = 1.dp.toPx()))
                }
                heapBuildTransitionEntities(oldArray?.entities.orEmpty(), currentArray, layout.arrayCellBounds,
                    progress.value, buildSwaps, reverseBuild, arcDistance = 8f).forEach { item ->
                    if (item.alpha > 0f) {
                        val entity = item.entity
                        val high = entity.visualState == EntityVisualState.ACTIVE || entity.visualState == EntityVisualState.TARGET
                        val violation = entity.visualState == EntityVisualState.VIOLATION
                        val color = (if (violation) TreeRedAccent else if (high) TreeOrangeAccent else TreeTextPrimary).copy(alpha = item.alpha)
                        val text = textMeasurer.measure(entity.dataValue, TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                        drawText(text, topLeft = Offset(
                            item.bounds.left.dp.toPx() + (item.bounds.width.dp.toPx() - text.size.width) / 2f,
                            item.bounds.top.dp.toPx() + (item.bounds.height.dp.toPx() - text.size.height) / 2f))
                    }
                }
                // Indices describe fixed structural slots, not moving identities.
                arraySubScene?.entities?.forEach { entity ->
                    val slot = entity.slotKey.substringAfterLast(':').toIntOrNull() ?: return@forEach
                    val cell = layout.arrayCellBounds[entity.slotKey] ?: return@forEach
                    val label = layout.arrayIndexLabelBounds[entity.slotKey] ?: return@forEach
                    val isHigh = entity.visualState == EntityVisualState.ACTIVE || entity.visualState == EntityVisualState.TARGET
                    val measured = textMeasurer.measure("[$slot]", TextStyle(
                        color = if (isHigh) TreeOrangeAccent else TreeTextPrimary,
                        fontSize = 10.sp, fontWeight = FontWeight.Bold))
                    drawText(measured, topLeft = Offset(
                        cell.left.dp.toPx() + (cell.width.dp.toPx() - measured.size.width) / 2f,
                        label.top.dp.toPx()))
                }
            }
        }
    }
}
