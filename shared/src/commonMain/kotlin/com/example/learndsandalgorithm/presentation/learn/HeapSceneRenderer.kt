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
    sortMotion: Boolean = false,
    extractionMotion: Boolean = false,
    savedMinimum: Int? = null,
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
    val extractionChange = extractionMotion && previousScene != null &&
        previousScene.subScenes.firstOrNull { it.subPaneId == "heap_tree" }?.entities?.size != scene.subScenes.firstOrNull { it.subPaneId == "heap_tree" }?.entities?.size
    LaunchedEffect(progress, speed) {
        if (previousScene != null) {
            val duration = if (sortMotion || extractionChange) {
                (playbackDelay(820L, speed) * (1f - progress.value)).toInt().coerceAtLeast(1)
            } else playbackDelay(280L, speed).toInt()
            progress.animateTo(1f, tween(durationMillis = duration, easing = LinearEasing))
        }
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

        // The extra motion is strictly opt-in for the two approved heap lessons.
        val canonicalOldTree = if (reverseBuild) treeSubScene else oldTree
        val canonicalNewTree = if (reverseBuild) oldTree else treeSubScene
        val canonicalOldArray = if (reverseBuild) arraySubScene else oldArray
        val canonicalNewArray = if (reverseBuild) oldArray else arraySubScene
        val tokenHalf = if (!sortMotion && !extractionMotion) 11f else with(LocalDensity.current) {
            // Measure the full value token, including 150% font scale; use the same extent for its route.
            (sequence.flatMap { it.subScenes }.flatMap { it.entities }.distinctBy { it.dataValue }
                .maxOfOrNull { entity -> textMeasurer.measure(entity.dataValue, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold)).size.let { maxOf(it.width,it.height).toDp().value/2f + 2f } } ?: 10f).coerceAtLeast(11f)
        }
        val planned = (sortMotion || extractionChange) && previousScene != null
        val treePlan = remember(planned, extractionChange, canonicalOldTree, canonicalNewTree, layout, tokenHalf) {
            if (!planned) null else if (extractionChange) b4ExtractionTreePlan(canonicalOldTree?.entities.orEmpty(), canonicalNewTree?.entities.orEmpty(), layout, tokenHalf)
            else b4SwapPlan(canonicalOldTree?.entities.orEmpty(), canonicalNewTree?.entities.orEmpty(), layout.treeNodeBounds, b4HeapTreeDomain(layout), tokenHalf)
        }
        val arrayPlan = remember(planned, canonicalOldArray, canonicalNewArray, layout, tokenHalf) {
            if (!planned) null else b4SwapPlan(canonicalOldArray?.entities.orEmpty(), canonicalNewArray?.entities.orEmpty(), layout.arrayCellBounds, b4HeapArrayDomain(layout), tokenHalf)
        }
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
                val t = progress.value
                val f = if (reverseBuild) 1f-t else t
                val moving = planned && t < 1f && treePlan != null && (arrayPlan != null || canonicalNewArray?.entities.isNullOrEmpty())
                // At a skipped/reset/unsupported geometry use the exact destination, not an unsafe crossing.
                val visibleTree = if (moving) canonicalOldTree else treeSubScene
                val visibleArray = if (moving) canonicalOldArray else arraySubScene
                val normalProgress = if (planned) 1f else t
                val normalOldTree = if (planned) null else oldTree
                val normalOldArray = if (planned) null else oldArray
                // ==========================================
                // 1. DRAW TREE CONNECTIONS (Boundary-to-Boundary)
                // ==========================================
                visibleTree?.connections?.forEach { conn ->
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
                val treeFrame = if (moving) visibleTree?.entities.orEmpty().filter { it.elementId !in treePlan!!.movingIds }
                    .mapNotNull { e -> layout.treeNodeBounds[e.slotKey]?.let { HeapTransitionEntity(e,it,1f) } }
                    else heapBuildTransitionEntities(normalOldTree?.entities.orEmpty(), treeSubScene?.entities.orEmpty(), layout.treeNodeBounds, normalProgress, buildSwaps, reverseBuild)
                treeFrame.forEach { item ->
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
                val currentArray = visibleArray?.entities.orEmpty()
                val occupiedSlots = currentArray.map { it.slotKey }.toSet()
                val removedSlots = normalOldArray?.entities.orEmpty().filter { it.slotKey !in occupiedSlots }
                (currentArray + removedSlots).forEach { entity ->
                    val rect = layout.arrayCellBounds[entity.slotKey] ?: return@forEach
                    val alpha = if (entity.slotKey in occupiedSlots) 1f else 1f - normalProgress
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
                val arrayFrame = if (moving) currentArray.filter { it.elementId !in arrayPlan?.movingIds.orEmpty() &&
                    (arrayPlan != null || canonicalNewArray?.entities?.any { n -> n.elementId == it.elementId } == true) }
                    .mapNotNull { e -> layout.arrayCellBounds[e.slotKey]?.let { HeapTransitionEntity(e,it,1f) } }
                    else heapBuildTransitionEntities(normalOldArray?.entities.orEmpty(), currentArray, layout.arrayCellBounds,
                        normalProgress, buildSwaps, reverseBuild, arcDistance = 8f)
                arrayFrame.forEach { item ->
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
                visibleArray?.entities?.forEach { entity ->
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
                fun drawValueToken(token: B4ValueToken, color: Color) {
                    if (token.alpha <= 0f) return
                    val c = Offset(token.center.x.dp.toPx(),token.center.y.dp.toPx())
                    val r = tokenHalf.dp.toPx()
                    val label = textMeasurer.measure(token.entity.dataValue, TextStyle(color = color.copy(alpha=token.alpha), fontSize=11.sp,fontWeight=FontWeight.Bold))
                    drawCircle(Color(0xFF13131C).copy(alpha=token.alpha),r,c)
                    drawCircle(color.copy(alpha=token.alpha),r,c,style=Stroke(1.dp.toPx()))
                    drawText(label,topLeft=Offset(c.x-label.size.width/2f,c.y-label.size.height/2f))
                }
                if (moving) {
                    treePlan!!.tokens(f).forEach { token -> drawValueToken(token, if (extractionChange && token.entity.elementId == treePlan.first.elementId) TreeGreenAccent else TreeOrangeAccent) }
                    arrayPlan?.tokens(f)?.forEach { drawValueToken(it,TreeOrangeAccent) }
                }
                // Saved minimum is a result, not a second live heap node.
                if (extractionMotion) {
                    val center = b4SavedMinCenter(layout,treeElementCount)
                    val saved = if (moving && extractionChange) treePlan!!.first.dataValue else savedMinimum?.toString()
                    val showLabel = saved != null && center != null && (!moving || f >= .5f)
                    if (showLabel && center != null && saved != null) {
                        if (!moving) drawValueToken(B4ValueToken(VisualEntity("saved:min","saved:min",saved,"saved:min"),center),TreeGreenAccent)
                        val label = textMeasurer.measure("Saved min",TextStyle(color=TreeGreenAccent,fontSize=9.sp,fontWeight=FontWeight.Bold))
                        val x = (center.x.dp.toPx()-label.size.width/2f).coerceIn(1f,(size.width-label.size.width-1f).coerceAtLeast(1f))
                        drawText(label,topLeft=Offset(x,(center.y+tokenHalf+3f).dp.toPx()))
                    }
                }
                if (sortMotion) {
                    val count = visibleTree?.entities?.size ?: 0
                    val total = currentArray.size
                    if (count in 1 until total) {
                        val last = layout.arrayCellBounds["array_slot:${count-1}"]
                        val next = layout.arrayCellBounds["array_slot:$count"]
                        if (last != null && next != null) {
                            val x = ((last.right+next.left)/2f).dp.toPx()
                            drawLine(TreeGreenAccent,Offset(x,last.top.dp.toPx()),Offset(x,last.bottom.dp.toPx()),strokeWidth=1.5.dp.toPx())
                        }
                    }
                    if (!moving) {
                        val label = textMeasurer.measure("Active heap: $count  ·  Sorted: ${total-count}",TextStyle(color=TreeGreenAccent,fontSize=10.sp,fontWeight=FontWeight.Bold))
                        val y = (layout.arrayRegionBounds.top-4f).dp.toPx()-label.size.height
                        drawText(label,topLeft=Offset((size.width-label.size.width)/2f,y.coerceAtLeast(0f)))
                    }
                }
            }
        }
    }
}
