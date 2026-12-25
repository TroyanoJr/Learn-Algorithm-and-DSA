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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TreeCanvasBranchDefaultColor = Color(0xFF38BDF8)
private val TreeCanvasBranchHighlightColor = Color(0xFFFA6E13)

/**
 * Reusable Compose Multiplatform Canvas renderer for binary tree [VisualizationScene].
 * Draws parent-child connection lines, node circles, values, and visual states inside a single Canvas
 * using the approved [TreeSceneLayout] geometry engine.
 */
@Composable
internal fun TreeSceneRenderer(
    scene: VisualizationScene,
    sequence: List<VisualizationScene> = listOf(scene),
    transitionEpoch: Int = 0,
    teachingMotion: R2B4TreeMotion? = null,
    modifier: Modifier = Modifier,
    viewportState: VisualizerCanvasState = rememberVisualizerCanvasState()
) {
    if (isFundamentalsGeneralTreeScene(scene)) {
        GeneralTreeSceneRenderer(scene, modifier, viewportState)
        return
    }
    val textMeasurer = rememberTextMeasurer()
    val lastIndex = remember(sequence, transitionEpoch) { intArrayOf(scene.stepIndex) }
    val fromIndex = remember(sequence, transitionEpoch, scene.stepIndex) {
        val old = lastIndex[0]
        lastIndex[0] = scene.stepIndex
        old.takeIf { kotlin.math.abs(scene.stepIndex - it) == 1 }
    }
    val previousScene = fromIndex?.let { sequence.getOrNull(it) }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val progress = remember(sequence, transitionEpoch, scene.stepIndex) { Animatable(if (previousScene == null) 1f else 0f) }
    LaunchedEffect(progress, speed) {
        if (previousScene != null) progress.animateTo(1f, tween(durationMillis = playbackDelay(if (teachingMotion != null) 580L else 280L, speed).toInt(), easing = LinearEasing))
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value

        val treeSubScene = scene.subScenes.firstOrNull { it.subPaneId == "tree_traversal_tree" || it.type == StructureType.TREE }
        val layoutNodesSubScene = if (treeSubScene != null) {
            if (treeSubScene.referenceConnections.isNotEmpty()) {
                treeSubScene.copy(connections = treeSubScene.referenceConnections)
            } else {
                treeSubScene
            }
        } else null
        val nodes = if (layoutNodesSubScene != null) extractTraversalNodes(layoutNodesSubScene) else emptyList()

        val layout = TreeSceneLayout.calculateLayout(
            nodes = nodes,
            availableWidthDp = widthDp,
            availableHeightDp = heightDp
        )

        val oldSubScene = previousScene?.subScenes?.firstOrNull { it.subPaneId == "tree_traversal_tree" || it.type == StructureType.TREE }
        val oldLayoutSubScene = oldSubScene?.let { if (it.referenceConnections.isNotEmpty()) it.copy(connections = it.referenceConnections) else it }
        val oldLayout = if (oldLayoutSubScene != null) TreeSceneLayout.calculateLayout(
            nodes = extractTraversalNodes(oldLayoutSubScene), availableWidthDp = widthDp, availableHeightDp = heightDp
        ) else layout

        val teaching = remember(oldSubScene, treeSubScene, fromIndex, teachingMotion) {
            if (fromIndex == scene.stepIndex - 1) b4TreeTeaching(oldSubScene, treeSubScene, teachingMotion) else null
        }
        val teachingPoints = teaching?.slots.orEmpty().mapNotNull { layout.nodeBounds[it]?.center }
        // A successor's value travels independently of the two persistent node identities.
        val copyRoute = if (teaching?.copySource != null && teaching.copyTarget != null) {
            val source = layout.nodeBounds[teaching.copySource.slotKey]?.center
            val target = layout.nodeBounds[teaching.copyTarget.slotKey]?.center
            if (source != null && target != null) remember(layout, source, target) {
                b4SafeRoute(source, target, Rect2D(0f, 0f, layout.requiredWidth, layout.requiredHeight),
                    layout.nodeBounds.filterKeys { it != teaching.copySource.slotKey && it != teaching.copyTarget.slotKey }.values.toList(), 11f)
            } else emptyList()
        } else emptyList()
        val canvasWidthDp = maxOf(widthDp, layout.requiredWidth, oldLayout.requiredWidth)
        val canvasHeightDp = maxOf(heightDp, layout.requiredHeight, oldLayout.requiredHeight)

        VisualizerCanvasViewport(
            modifier = modifier.fillMaxSize(),
            mode = VisualizerCanvasMode.HYBRID,
            state = viewportState
        ) {
            Canvas(
                modifier = Modifier.size(canvasWidthDp.dp, canvasHeightDp.dp)
            ) {
                val t = progress.value
                val teachingActive = teaching != null && t < 1f && (teaching.copySource == null || copyRoute.isNotEmpty())
                // Until arrival keep the previous visited/value snapshot, with only the cursor moving.
                val displayed = if (teachingActive) oldSubScene else treeSubScene
                val frame = if (teachingActive) treeTransitionFrame(null, displayed, layout.nodeBounds, layout.nodeBounds, 1f)
                    else treeTransitionFrame(oldSubScene, treeSubScene, oldLayout.nodeBounds, layout.nodeBounds, t)
                frame.branches.forEach { branch ->
                    if (branch.alpha > 0f) {
                        val line = TreeSceneLayout.calculateBoundaryConnectionLine(branch.from, branch.to)
                        val isHigh = branch.connection.visualState == ConnectionVisualState.HIGHLIGHTED
                        val color = if (isHigh) TreeCanvasBranchHighlightColor else TreeCanvasBranchDefaultColor.copy(alpha = 0.6f)
                        drawLine(color = color.copy(alpha = color.alpha * branch.alpha),
                            start = Offset(line.start.x.dp.toPx(), line.start.y.dp.toPx()),
                            end = Offset(line.end.x.dp.toPx(), line.end.y.dp.toPx()),
                            strokeWidth = (if (isHigh) 3.dp else 1.5.dp).toPx(), cap = StrokeCap.Round)
                    }
                }

                if (teachingActive && teaching?.copySource == null) {
                    teachingPoints.zipWithNext().forEach { (a,b) ->
                        drawLine(TreeOrangeAccent.copy(alpha = .8f), Offset(a.x.dp.toPx(),a.y.dp.toPx()),
                            Offset(b.x.dp.toPx(),b.y.dp.toPx()), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                // ==========================================
                // B, C, D. DRAW NODE BACKGROUNDS, VALUES, & STATES
                // ==========================================
                frame.nodes.forEach { node ->
                    val entity = node.entity
                    val rect = node.bounds
                    val alpha = node.alpha
                    if (alpha > 0f) {
                        val centerPx = Offset(rect.center.x.dp.toPx(), rect.center.y.dp.toPx())
                        val radiusPx = (rect.width.dp.toPx()) / 2f

                        val isActive = entity.visualState == EntityVisualState.ACTIVE
                        val isVisited = entity.visualState == EntityVisualState.VISITED
                        val isViolation = entity.visualState == EntityVisualState.VIOLATION
                        val isTarget = entity.visualState == EntityVisualState.TARGET

                        val bgColor = when {
                            isViolation -> Color(0xFF381212)
                            isActive || isTarget -> Color(0xFF2A1C12)
                            isVisited -> Color(0xFF123820)
                            else -> Color(0xFF13233A)
                        }

                        val borderColor = when {
                            isViolation -> TreeRedAccent
                            isActive || isTarget -> TreeOrangeAccent
                            isVisited -> TreeGreenAccent
                            else -> TreeCardBorderColor
                        }

                        // Node Background Circle
                        drawCircle(color = bgColor.copy(alpha = bgColor.alpha * alpha), center = centerPx, radius = radiusPx)

                        // Node Border Stroke
                        drawCircle(
                            color = borderColor.copy(alpha = borderColor.alpha * alpha),
                            center = centerPx,
                            radius = radiusPx,
                            style = Stroke(width = 1.5.dp.toPx())
                        )

                        // Node Value Text
                        val textLayout = textMeasurer.measure(
                            text = entity.dataValue,
                            style = TextStyle(
                                color = (if (isViolation) TreeRedAccent else if (isActive || isTarget) TreeOrangeAccent else TreeTextPrimary).copy(alpha = alpha),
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

                        // Badge Label (if present)
                        if (entity.badgeLabel != null) {
                            val badgeLayout = textMeasurer.measure(
                                text = entity.badgeLabel,
                                style = TextStyle(
                                    color = (if (isViolation) TreeRedAccent else if (isActive || isTarget) TreeOrangeAccent else TreeBlueAccent).copy(alpha = alpha),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            drawText(
                                textLayoutResult = badgeLayout,
                                topLeft = Offset(
                                    x = centerPx.x - badgeLayout.size.width / 2f,
                                    y = centerPx.y - radiusPx - badgeLayout.size.height - 3.dp.toPx()
                                )
                            )
                        }
                    }
                }
                if (teachingActive) {
                    val isCopy = teaching?.copySource != null
                    val point = b4PointAlong(if (isCopy) copyRoute else teachingPoints, t)
                    if (point != null) {
                        val center = Offset(point.x.dp.toPx(), point.y.dp.toPx())
                        if (isCopy && t > .01f) {
                            val token = textMeasurer.measure(teaching!!.copySource!!.dataValue, TextStyle(color = TreeGreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                            drawCircle(Color(0xFF123820), 10.dp.toPx(), center)
                            drawCircle(TreeGreenAccent, 10.dp.toPx(), center, style = Stroke(1.dp.toPx()))
                            drawText(token, topLeft = Offset(center.x-token.size.width/2f,center.y-token.size.height/2f))
                        } else if (!isCopy) {
                            drawCircle(TreeOrangeAccent, 6.dp.toPx(), center, style = Stroke(2.dp.toPx()))
                        }
                    }
                }
            }
        }
    }
}

internal fun extractTraversalNodes(subScene: StructureSubScene): List<TraversalNode> {
    val nodeMap = mutableMapOf<String, TraversalNode>()

    subScene.entities.forEach { entity ->
        val id = entity.elementId.removePrefix("node:")
        val value = entity.dataValue.toIntOrNull() ?: 0
        nodeMap[id] = TraversalNode(id = id, value = value)
    }

    subScene.connections.forEach { conn ->
        val parentId = conn.fromVisualKey.substringAfter("node:")
        val childId = conn.toVisualKey.substringAfter("node:")
        val parentNode = nodeMap[parentId]
        if (parentNode != null) {
            if (conn.label == "L") {
                nodeMap[parentId] = parentNode.copy(leftId = childId)
            } else if (conn.label == "R") {
                nodeMap[parentId] = parentNode.copy(rightId = childId)
            } else {
                if (parentNode.leftId == null) {
                    nodeMap[parentId] = parentNode.copy(leftId = childId)
                } else if (parentNode.rightId == null) {
                    nodeMap[parentId] = parentNode.copy(rightId = childId)
                }
            }
        }
    }

    return nodeMap.values.toList()
}
