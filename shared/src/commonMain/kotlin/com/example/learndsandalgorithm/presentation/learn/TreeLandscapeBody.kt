package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

/** Geometry is in pixels and is independent of the allocated canvas size. */
internal data class TreeNaturalEnvelope(
    val canvasWidth: Float, val canvasHeight: Float,
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val frames: List<TreeNaturalEnvelope> = emptyList()
)

internal data class TreeLandscapeObservation(
    val scenario: Any, val bodyWidth: Int, val bodyHeight: Int,
    val selectorWidth: Int, val selectorHeight: Int, val sceneWidth: Int, val sceneHeight: Int,
    val detailsWidth: Int, val detailsHeight: Int, val widestDetailsWidth: Int,
    val requiredAtWidestWidth: Long?, val heightDeficitAtWidestWidth: Long?,
    val widestLimitingSteps: Int?, val widestLimitingOperation: Int?, val widestLimitingSecondary: Int?,
    val searchedMinimumDetailsWidth: Int?, val bestSceneScale: Float?,
    val envelope: TreeNaturalEnvelope?, val sceneScale: Float?,
    val requiredDetailsHeight: Long?, val limitingSteps: Int?, val limitingOperation: Int?,
    val limitingSecondary: Int?, val fitted: Boolean, val reason: String
)

internal val LocalTreeLandscapeObserver = staticCompositionLocalOf<((TreeLandscapeObservation) -> Unit)?> { null }

internal data class TreePortraitObservation(
    val scenario: Any, val bodyWidth: Int, val bodyHeight: Int, val sceneHeight: Int,
    val detailsHeight: Int, val requiredDetailsHeight: Long?, val sceneScale: Float?,
    val envelope: TreeNaturalEnvelope?, val limitingSteps: Int?, val limitingOperation: Int?,
    val limitingSecondary: Int?, val fitted: Boolean, val reason: String
)

internal val LocalTreePortraitObserver = staticCompositionLocalOf<((TreePortraitObservation) -> Unit)?> { null }

private data class TreeFrameGeometry(
    val subScene: StructureSubScene,
    val bounds: Map<String, Rect2D>,
    val canvasWidth: Float,
    val canvasHeight: Float,
    val offsetX: Float,
    val general: Boolean
)

/** Includes node strokes, value and badge glyph boxes, and both endpoints of adjacent moves. */
internal fun treeNaturalEnvelope(
    scenes: List<VisualizationScene>, density: Float,
    textSize: (String, Boolean) -> Pair<Int, Int>
): TreeNaturalEnvelope? {
    if (scenes.isEmpty() || !density.isFinite() || density <= 0f) return null
    val frames = scenes.map { scene ->
        if (isFundamentalsGeneralTreeScene(scene)) {
            val sub = scene.subScenes.firstOrNull { it.subPaneId == "tree_fundamentals_tree" } ?: return null
            val layout = GeneralTreeSceneLayout.calculateLayout(sub)
            TreeFrameGeometry(sub, layout.nodeBounds, (layout.requiredWidth + 64f) * density,
                (layout.requiredHeight + 32f) * density, 32f, true)
        } else {
            val sub = scene.subScenes.firstOrNull { it.subPaneId == "tree_traversal_tree" || it.type == StructureType.TREE } ?: return null
            val reference = if (sub.referenceConnections.isNotEmpty()) sub.copy(connections = sub.referenceConnections) else sub
            val layout = TreeSceneLayout.calculateLayout(extractTraversalNodes(reference), 0f, 0f)
            TreeFrameGeometry(sub, layout.nodeBounds, layout.requiredWidth * density, layout.requiredHeight * density, 0f, false)
        }
    }
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    fun include(entity: VisualEntity, rect: Rect2D, offset: Float) {
        val centerX = (rect.center.x + offset) * density
        val centerY = rect.center.y * density
        val radius = rect.width * density / 2f
        val safety = 2f * density // includes the widest 3dp branch cap and node stroke
        val value = textSize(entity.dataValue, false)
        left = minOf(left, centerX - maxOf(radius + safety, value.first / 2f))
        right = maxOf(right, centerX + maxOf(radius + safety, value.first / 2f))
        top = minOf(top, centerY - maxOf(radius + safety, value.second / 2f))
        bottom = maxOf(bottom, centerY + maxOf(radius + safety, value.second / 2f))
        entity.badgeLabel?.let { label ->
            val badge = textSize(label, true)
            left = minOf(left, centerX - badge.first / 2f)
            right = maxOf(right, centerX + badge.first / 2f)
            top = minOf(top, centerY - radius - 3f * density - badge.second)
        }
    }
    val frameEnvelopes = mutableListOf<TreeNaturalEnvelope>()
    frames.forEachIndexed { index, frame ->
        left = Float.POSITIVE_INFINITY; top = Float.POSITIVE_INFINITY
        right = Float.NEGATIVE_INFINITY; bottom = Float.NEGATIVE_INFINITY
        val entities = frame.subScene.entities.filter { frame.general || it.presenceState == EntityPresenceState.PRESENT }
        entities.forEach { entity ->
            val rect = frame.bounds[entity.slotKey] ?: return null
            include(entity, rect, frame.offsetX)
        }
        if (left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite())
            frameEnvelopes.add(TreeNaturalEnvelope(frame.canvasWidth, frame.canvasHeight, left, top, right, bottom))
        if (!frame.general) listOfNotNull(frames.getOrNull(index - 1), frames.getOrNull(index + 1)).forEach { neighbor ->
            left = Float.POSITIVE_INFINITY; top = Float.POSITIVE_INFINITY
            right = Float.NEGATIVE_INFINITY; bottom = Float.NEGATIVE_INFINITY
            entities.forEach { entity ->
                include(entity, frame.bounds[entity.slotKey] ?: return null, frame.offsetX)
            // The renderer interpolates between adjacent endpoints in either direction.
                val old = neighbor.subScene.entities.firstOrNull { it.visualKey == entity.visualKey && it.presenceState == EntityPresenceState.PRESENT }
                val oldBounds = old?.let { neighbor.bounds[it.slotKey] }
                if (oldBounds != null) include(entity, oldBounds, neighbor.offsetX)
            }
            neighbor.subScene.entities.filter { it.presenceState == EntityPresenceState.PRESENT }.forEach { entity ->
                include(entity, neighbor.bounds[entity.slotKey] ?: return null, neighbor.offsetX)
            }
            if (left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite())
                frameEnvelopes.add(TreeNaturalEnvelope(maxOf(frame.canvasWidth, neighbor.canvasWidth),
                    maxOf(frame.canvasHeight, neighbor.canvasHeight), left, top, right, bottom))
        }
    }
    if (frameEnvelopes.isEmpty()) return null
    return TreeNaturalEnvelope(frames.maxOf { it.canvasWidth }, frames.maxOf { it.canvasHeight },
        frameEnvelopes.minOf { it.left }, frameEnvelopes.minOf { it.top },
        frameEnvelopes.maxOf { it.right }, frameEnvelopes.maxOf { it.bottom }, frameEnvelopes)
}

/** Predict the existing viewport's AUTO_FIT, rejecting glyphs outside its actual canvas. */
internal fun treeSceneScale(envelope: TreeNaturalEnvelope, width: Int, height: Int): Float? {
    if (envelope.frames.isNotEmpty()) {
        return envelope.frames.map { treeSceneScale(it, width, height) ?: return null }.minOrNull()
    }
    if (width <= 0 || height <= 0 || envelope.canvasWidth <= 0f || envelope.canvasHeight <= 0f ||
        envelope.left < 0f || envelope.top < 0f) return null
    val canvasWidth = maxOf(width.toFloat(), ceil(envelope.canvasWidth.toDouble()).toFloat())
    val canvasHeight = maxOf(height.toFloat(), ceil(envelope.canvasHeight.toDouble()).toFloat())
    if (envelope.right > canvasWidth || envelope.bottom > canvasHeight) return null
    return minOf(1f, width / canvasWidth, height / canvasHeight)
}

/** Preserve space for both panes and the already measured selector in the fallback. */
internal fun treeFallbackDetailsWidth(available: Int, preferred: Int, selectorWidth: Int): Int? {
    val minimumScene = selectorWidth.coerceAtLeast(1)
    val maximumDetails = available - minimumScene
    if (available <= 0 || maximumDetails < 1) return null
    return preferred.coerceIn(1, maximumDetails)
}

internal fun treeChooseCompleteDetails(minimum: Int, preferred: Int, bestScale: Float?, preferredScale: Float?): Int? {
    if (minimum <= 0 || bestScale == null || !bestScale.isFinite() || bestScale <= 0f) return null
    return if (preferred >= minimum && preferredScale != null && preferredScale.isFinite() && preferredScale >= bestScale) preferred else minimum
}

private data class TreeAllocationInputs(
    val sceneEnvelope: TreeNaturalEnvelope?, val padding: Int, val extra: Int,
    val detailsAt: (Int) -> R2TreeEnvelope?
)

@Composable
private fun rememberTreeAllocationInputs(sequence: List<R2EssentialStep>, scenes: List<VisualizationScene>): TreeAllocationInputs {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val base = LocalTextStyle.current
    val measurer = rememberTextMeasurer()
    val compact = r2TreeUseCompactDetails(density.fontScale)
    val texts = remember(sequence, base, compact) {
        sequence.mapIndexed { i, step ->
            if (compact) r1DataStructureLines(base, i, sequence.size, step, true)
            else r2TreeTextForStep(base, i, sequence.size, step)
        }
    }
    val sceneEnvelope = remember(scenes, density, direction, resolver, measurer) {
        treeNaturalEnvelope(scenes, density.density) { text, badge ->
            val result = measurer.measure(text, TextStyle(fontSize = if (badge) 9.sp else 12.sp, fontWeight = FontWeight.Bold))
            result.size.width to result.size.height
        }
    }
    val cache = remember(texts, density, direction, resolver, measurer) { mutableMapOf<Int, R2TreeEnvelope?>() }
    val padding = if (compact) 0 else with(density) { 2 * 4.dp.roundToPx() }
    val extra = if (compact) 0 else with(density) { r2TreeExtraSpacingPx(4.dp.roundToPx(), sequence.any { it.details.isNotEmpty() }) }
    val naturalGapPx = if (compact) with(density) { 2.dp.roundToPx() } else null
    fun detailsAt(width: Int): R2TreeEnvelope? = cache.getOrPut(width) {
        measureR2TreeEnvelope(texts, width - padding, naturalGapPx) { text, style, textWidth ->
            measurer.visualizerTextHeight(text, style, textWidth)
        }
    }
    return TreeAllocationInputs(sceneEnvelope, padding, extra, ::detailsAt)
}

/** Tree opt-in only; the selector is measured once and remains in the left pane. */
@Composable
internal fun TreeLandscapeBody(
    modifier: Modifier, selectorGap: Dp, visualWeight: Float, scenario: Any,
    sequence: List<R2EssentialStep>, scenes: List<VisualizationScene>, hasSelector: Boolean,
    selector: @Composable () -> Unit, scene: @Composable () -> Unit, details: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val observer = LocalTreeLandscapeObserver.current
    val inputs = rememberTreeAllocationInputs(sequence, scenes)
    val sceneEnvelope = inputs.sceneEnvelope
    val padding = inputs.padding
    val extra = inputs.extra
    val detailsAt = inputs.detailsAt
    val rowGap = with(density) { (if (density.fontScale > 1f) 4.dp else 12.dp).roundToPx() }
    val selectorSpacing = with(density) { if (hasSelector) selectorGap.roundToPx() else 0 }
    Layout(modifier = modifier.testTag("tree-landscape-body"), content = {
        Box(Modifier.testTag("tree-scene-selector")) { if (hasSelector) selector() }
        Box(Modifier.fillMaxSize().testTag("tree-scene-pane")) { scene() }
        Box(Modifier.fillMaxSize().testTag("tree-details-pane")) { details() }
    }) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val available = (width - rowGap).coerceAtLeast(0)
        val selectorPlaceable = children[0].measure(Constraints(maxWidth = available, maxHeight = Constraints.Infinity))
        val sceneHeight = (height - selectorPlaceable.height - selectorSpacing).coerceAtLeast(0)
        val preferredDetails = if (visualWeight.isFinite() && visualWeight > 0f)
            (available / (visualWeight + 1f)).toInt().coerceIn(0, available) else available / 2
        val minimumScene = selectorPlaceable.width.coerceAtLeast(1)
        val maxDetails = (available - minimumScene).coerceAtLeast(0)
        fun fitsText(detailsWidth: Int): Boolean = detailsAt(detailsWidth)?.contentHeight?.let { it + padding + extra <= height } == true
        fun sceneScale(detailsWidth: Int): Float? = sceneEnvelope?.let { treeSceneScale(it, available - detailsWidth, sceneHeight) }
        var chosen: Int? = null
        var searchedMinimum: Int? = null
        var bestScale: Float? = null
        if (height > 0 && maxDetails > 0 && sceneEnvelope != null && fitsText(maxDetails)) {
            var low = 1
            var high = maxDetails
            while (low < high) {
                val middle = low + (high - low) / 2
                if (fitsText(middle)) high = middle else low = middle + 1
            }
            val minimumDetails = low
            searchedMinimum = minimumDetails
            val candidateScale = sceneScale(minimumDetails)
            bestScale = candidateScale
            if (candidateScale != null && candidateScale > 0f) {
                val preferred = preferredDetails.coerceIn(minimumDetails, maxDetails)
                val preferredScale = sceneScale(preferred)
                chosen = treeChooseCompleteDetails(minimumDetails,
                    if (preferred == preferredDetails && fitsText(preferred)) preferred else minimumDetails,
                    candidateScale, preferredScale)
            }
        }
        // Keep the selector in the scene pane even when scene readability is not yet
        // established. Only use the full-width fallback when two panes cannot coexist.
        val fallbackWidth = treeFallbackDetailsWidth(available, preferredDetails, selectorPlaceable.width)
        val fallbackAboveBoth = chosen == null && hasSelector && fallbackWidth == null
        val detailsWidth = (chosen ?: fallbackWidth ?: preferredDetails).coerceIn(0, available)
        val sceneWidth = available - detailsWidth
        val detailsHeight = if (fallbackAboveBoth) sceneHeight else height
        val measured = detailsAt(detailsWidth)
        val widest = if (maxDetails > 0) detailsAt(maxDetails) else null
        val widestRequired = widest?.contentHeight?.plus(padding + extra)
        val scale = sceneScale(detailsWidth)
        val reason = when {
            chosen != null -> "text and scene geometry fit; readability pending owner review"
            sceneEnvelope == null -> "missing scene geometry"
            sceneHeight <= 0 -> "selector leaves no scene height"
            maxDetails <= 0 -> "selector leaves no details width"
            !fitsText(maxDetails) -> "text does not fit at searched maximum width"
            bestScale == null -> "scene glyph bounds outside canvas or invalid geometry at searched width"
            else -> "no candidate at conservative scene scale"
        }
        observer?.invoke(TreeLandscapeObservation(scenario, width, height, selectorPlaceable.width, selectorPlaceable.height,
            sceneWidth, sceneHeight, detailsWidth, detailsHeight, maxDetails, widestRequired,
            widestRequired?.let { (it - height).coerceAtLeast(0L) }, widest?.limitingSteps, widest?.limitingOperation,
            widest?.limitingSecondary, searchedMinimum, bestScale, sceneEnvelope, scale, measured?.contentHeight?.plus(padding + extra),
            measured?.limitingSteps, measured?.limitingOperation, measured?.limitingSecondary, chosen != null, reason))
        val scenePlaceable = children[1].measure(Constraints.fixed(sceneWidth, sceneHeight))
        val detailsPlaceable = children[2].measure(Constraints.fixed(detailsWidth, detailsHeight))
        layout(width, height) {
            selectorPlaceable.placeRelative(0, 0)
            scenePlaceable.placeRelative(0, selectorPlaceable.height + selectorSpacing)
            detailsPlaceable.placeRelative(sceneWidth + rowGap, if (fallbackAboveBoth) selectorPlaceable.height + selectorSpacing else 0)
        }
    }
}

/** Portrait keeps its established stacking, but budgets the same complete scenario envelope. */
@Composable
internal fun TreePortraitBody(
    modifier: Modifier, scenario: Any, sequence: List<R2EssentialStep>, scenes: List<VisualizationScene>,
    scene: @Composable () -> Unit, details: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val observer = LocalTreePortraitObserver.current
    val inputs = rememberTreeAllocationInputs(sequence, scenes)
    val gap = with(density) { 8.dp.roundToPx() }
    Layout(modifier = modifier.testTag("tree-portrait-body"), content = {
        Box(Modifier.fillMaxSize().testTag("tree-scene-pane")) { scene() }
        Box(Modifier.fillMaxSize().testTag("tree-details-pane")) { details() }
    }) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val available = (height - gap).coerceAtLeast(0)
        val preferred = (available / 2.4f).toInt().coerceIn(0, available)
        val measured = inputs.detailsAt(width)
        val required = measured?.contentHeight?.plus(inputs.padding + inputs.extra)
        fun scale(detailsHeight: Int): Float? = inputs.sceneEnvelope?.let { treeSceneScale(it, width, available - detailsHeight) }
        val minimum = required?.takeIf { it in 1L..available.toLong() }?.toInt()
        val bestScale = minimum?.let(::scale)
        val chosen = if (minimum != null && bestScale != null && bestScale > 0f) {
            val preferredCandidate = maxOf(preferred, minimum)
            treeChooseCompleteDetails(minimum, preferredCandidate, bestScale, scale(preferredCandidate))
        } else null
        val detailsHeight = chosen ?: preferred
        val sceneHeight = available - detailsHeight
        val actualScale = scale(detailsHeight)
        val reason = when {
            chosen != null -> "text and scene geometry fit; readability pending owner review"
            measured == null -> "invalid or overflowing text measurement"
            inputs.sceneEnvelope == null -> "missing scene geometry"
            minimum == null -> "details height exceeds available body"
            bestScale == null -> "scene glyph bounds outside canvas or invalid geometry"
            else -> "no candidate at conservative scene scale"
        }
        observer?.invoke(TreePortraitObservation(scenario, width, height, sceneHeight, detailsHeight, required, actualScale,
            inputs.sceneEnvelope, measured?.limitingSteps, measured?.limitingOperation, measured?.limitingSecondary,
            chosen != null, reason))
        val scenePlaceable = children[0].measure(Constraints.fixed(width, sceneHeight))
        val detailsPlaceable = children[1].measure(Constraints.fixed(width, detailsHeight))
        layout(width, height) {
            scenePlaceable.placeRelative(0, 0)
            detailsPlaceable.placeRelative(0, sceneHeight + gap)
        }
    }
}
