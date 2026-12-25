package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.ceil
import kotlin.math.roundToInt

private data class StructuredCandidate(val width: Int, val density: DetailsDensity)
private data class StructuredSlot(val identity: Any, val candidate: StructuredCandidate, val step: Int)
private data class StructuredLiveSlot(val identity: Any, val candidate: StructuredCandidate)
private data class StructuredFallbackSlot(val identity: Any)
private data class StructuredColumnSlot(val identity: Any, val density: DetailsDensity, val step: Int)
private data class StructuredColumnLiveSlot(val identity: Any, val density: DetailsDensity)
private data class StructuredColumnFallbackSlot(val identity: Any)
private data class GraphMinimumRowSlot(val identity: Any, val candidate: StructuredCandidate, val step: Int)
private data class GraphBoundedRowSlot(val identity: Any, val candidate: StructuredCandidate)
private data class GraphMinimumColumnSlot(val identity: Any, val density: DetailsDensity, val step: Int)
private data class GraphBoundedColumnSlot(val identity: Any, val density: DetailsDensity, val height: Int)

internal data class StructuredWidthFrame(
    val header: List<VisualizerEssentialText>, val card: List<VisualizerEssentialText>,
    val extraMinimumPx: Int = 0
)

internal data class GraphTableWidthFrame(
    val title: VisualizerEssentialText, val cells: List<VisualizerEssentialText>, val cellCount: Int
)

/** Minimum equal-cell table widths, including the actual density-specific cell insets. */
@Composable
internal fun rememberGraphTableMinimumWidths(frames: List<GraphTableWidthFrame>): Map<DetailsDensity, Int> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    return remember(frames, measurer, density, direction, resolver) {
        if (frames.isEmpty() || frames.any { it.cellCount <= 0 || it.cells.isEmpty() }) return@remember emptyMap()
        fun minWidth(text: VisualizerEssentialText): Int? {
            val width = measurer.measure(text.text, text.style).multiParagraph.intrinsics.minIntrinsicWidth
            if (!width.isFinite() || width < 0f || width >= Int.MAX_VALUE.toFloat()) return null
            return ceil(width.toDouble()).toInt()
        }
        val measured = frames.map { frame ->
            val title = minWidth(frame.title) ?: return@remember emptyMap()
            val cells = frame.cells.map { minWidth(it) ?: return@remember emptyMap() }
            Triple(title, cells.maxOrNull() ?: return@remember emptyMap(), frame.cellCount)
        }
        DetailsDensity.entries.mapNotNull { mode ->
            val padding = with(density) { 2L * graphTableOuterPadding(mode).roundToPx() +
                2L * graphTableInnerPadding(mode).roundToPx() }
            var maxWidth = 0L
            for ((title, cell, count) in measured) {
                val perCell = cell.toLong() + padding
                if (perCell <= 0L || perCell > Long.MAX_VALUE / count) return@mapNotNull null
                maxWidth = maxOf(maxWidth, title.toLong(), perCell * count)
            }
            maxWidth.takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.let { mode to it.toInt() }
        }.toMap()
    }
}

/** Minimum word-wrapping widths for the actual header and padded StepsCard texts. */
@Composable
internal fun rememberStructuredMinimumWidths(frames: List<StructuredWidthFrame>): Map<DetailsDensity, Int> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    return remember(frames, measurer, density, direction, resolver) {
        if (frames.isEmpty() || frames.any { it.header.isEmpty() || it.card.isEmpty() || it.extraMinimumPx < 0 }) return@remember emptyMap()
        fun minimum(items: List<VisualizerEssentialText>): Int? {
            var result = 0
            for (item in items) {
                val value = measurer.measure(item.text, item.style).multiParagraph.intrinsics.minIntrinsicWidth
                if (!value.isFinite() || value < 0f || value >= Int.MAX_VALUE.toFloat()) return null
                result = maxOf(result, ceil(value.toDouble()).toInt())
            }
            return result
        }
        val header = minimum(frames.flatMap { it.header }) ?: return@remember emptyMap()
        val card = minimum(frames.flatMap { it.card }) ?: return@remember emptyMap()
        if (header <= 0 || card <= 0) return@remember emptyMap()
        DetailsDensity.entries.associateWith { mode ->
            val padding = with(density) { 2 * stepsCardLayoutMetrics(mode).horizontalPadding.roundToPx() }
            maxOf(header, frames.maxOf { it.extraMinimumPx },
                (card.toLong() + padding).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }
    }
}

/** Reuses GraphSceneRenderer's responsive geometry to preserve its established fit. */
@Composable
internal fun rememberGraphCandidateSceneFit(
    scenes: List<VisualizationScene>, clearanceDp: Float
): (Int, Int, VisualizerSceneRequirements, Float) -> Boolean {
    val graph = remember(scenes) {
        if (!graphSequenceHasStableGeometry(scenes)) null else {
            val subScene = scenes.firstOrNull()?.subScenes?.let { subScenes ->
                subScenes.firstOrNull { it.type == StructureType.GRAPH && it.subPaneId == "graph_main_pane" }
                    ?: subScenes.firstOrNull { it.type == StructureType.GRAPH }
            }
            subScene?.let { runCatching { GraphSceneAdapter.adapt(it) }.getOrNull() }
        }
    }
    return remember(graph, clearanceDp) {
        { width: Int, height: Int, reference: VisualizerSceneRequirements, scale: Float ->
            if (graph == null || width <= 0 || height <= 0 || !scale.isFinite() || scale <= 0f) false else {
                val widthDp = width / scale
                val heightDp = height / scale
                val layout = GraphSceneLayout.calculateLayout(graph.vertices, graph.edges, widthDp, heightDp, clearanceDp)
                val contentWidth = maxOf(widthDp, layout.requiredWidth) * scale
                val contentHeight = maxOf(heightDp, layout.requiredHeight) * scale
                if (!contentWidth.isFinite() || !contentHeight.isFinite() || contentWidth <= 0f || contentHeight <= 0f ||
                    contentWidth >= Int.MAX_VALUE.toFloat() || contentHeight >= Int.MAX_VALUE.toFloat()) false
                else minOf(1f, width.toFloat() / contentWidth.roundToInt().coerceAtLeast(1),
                    height.toFloat() / contentHeight.roundToInt().coerceAtLeast(1)) >= reference.automaticFitScale
            }
        }
    }
}

/** Opt-in for stateless, natural-height panels with content-derived width requirements. */
@Composable
internal fun StructuredVisualizerRow(
    modifier: Modifier, visualWeight: Float, gap: Dp,
    details: VisualizerStructuredDetails, visualContent: @Composable () -> Unit,
    detailsScrollable: Boolean = true
) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val textStyle = LocalTextStyle.current
        val resolver = LocalFontFamilyResolver.current
        val widthPx = with(density) { maxWidth.roundToPx() }
        val heightPx = with(density) { maxHeight.roundToPx() }
        val gapPx = with(density) { gap.roundToPx() }
        val owner = remember(details.identity, widthPx, heightPx, density.density, density.fontScale) {
            VisualizerRequirementsOwner(true)
        }
        val cache = remember(owner, details.identity, details.stepCount, details.minimumWidthsPx,
            widthPx, heightPx, density.density, density.fontScale, direction, textStyle, resolver) {
            mutableMapOf<StructuredCandidate, List<Int>>()
        }
        val minimumCache = remember(cache) { mutableMapOf<StructuredCandidate, List<Int>>() }
        val scene = owner.scenes.values.singleOrNull()
        val expected = owner.expectedSceneIdentities.values.singleOrNull()
        val invalid = owner.invalidSceneEnvelopes.isNotEmpty() ||
            visualizerAmbiguousSceneSources(owner.scenes.size, owner.expectedSceneIdentities.size,
                owner.responsiveHeaps.size, owner.viewportMeasurements.size)
        var reference by remember(owner) { mutableStateOf<VisualizerSceneRequirements?>(null) }
        LaunchedEffect(owner, scene) {
            reference = visualizerSceneReference(reference, scene, true)
        }
        val ref = reference
        val stale = invalid || expected == null || expected.sequenceIdentity != details.sceneIdentity || visualizerSceneIdentityIncompatible(expected, ref) ||
            (scene != null && ref != null && scene.sequenceIdentity != ref.sequenceIdentity)

        SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
            val height = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
            val bounded = constraints.hasBoundedWidth && constraints.hasBoundedHeight && gapPx >= 0 && width > gapPx && height > 0
            val available = if (bounded) width - gapPx else 0
            val preferred = if (bounded && available > 1 && visualWeight.isFinite() && visualWeight > 0f)
                (available / (visualWeight + 1f)).roundToInt().coerceIn(1, available - 1) else 0
            var chosen: StructuredCandidate? = null
            var chosenPlaceable: Placeable? = null
            var measuredCandidate: StructuredCandidate? = null
            var measuredHeight: Int? = null
            var limitingStep: Int? = null
            var invalidPanel = false
            if (bounded && available > 1 && preferred > 0 && !stale && ref != null && !ref.hasUserInteracted &&
                details.stepCount > 0 && details.currentStep in 0 until details.stepCount &&
                ref.automaticFitScale.isFinite() && ref.automaticFitScale > 0f) {
                val minimumSceneWidth = ceil(ref.widthPx.toDouble() * ref.automaticFitScale).toLong()
                val minimumSceneHeight = ceil(ref.heightPx.toDouble() * ref.automaticFitScale).toLong()
                val responsive = details.sceneFits != null
                if ((responsive || (minimumSceneWidth > 0L && minimumSceneWidth < available.toLong())) &&
                    (responsive || (minimumSceneHeight > 0L && minimumSceneHeight <= height.toLong()))) {
                    val sceneMinimum = if (responsive) 1 else minimumSceneWidth.toInt()
                    val maximumDetails = available - sceneMinimum
                    for (mode in DetailsDensity.entries) {
                        val minimum = details.minimumWidthsPx[mode] ?: continue
                        if (minimum <= 0 || minimum > maximumDetails) continue
                        val candidates = structuredCandidateWidths(available, sceneMinimum, preferred, minimum)
                        for (candidateWidth in candidates) {
                            val candidateSceneWidth = available - candidateWidth
                            if (details.sceneFits?.invoke(candidateSceneWidth, height, ref, density.density) == false) continue
                            val candidate = StructuredCandidate(candidateWidth, mode)
                            var current: Placeable? = null
                            val cached = cache[candidate]
                            val requirements = if (cached != null) cached else {
                                val heights = ArrayList<Int>(details.stepCount)
                                for (index in 0 until details.stepCount) {
                                    val measurable = subcompose(StructuredSlot(details.identity, candidate, index)) { details.panel(index, mode, true) }.singleOrNull()
                                        ?: break
                                    val child = measurable.measure(Constraints(minWidth = candidateWidth, maxWidth = candidateWidth,
                                        minHeight = 0, maxHeight = Constraints.Infinity))
                                    if (child.width != candidateWidth || child.height <= 0) break
                                    heights.add(child.height)
                                    if (details.reusableTrial && index == details.currentStep) current = child
                                }
                                if (heights.size == details.stepCount) cache[candidate] = heights
                                heights
                            }
                            if (requirements.size != details.stepCount) { invalidPanel = true; continue }
                            val maxHeight = requirements.maxOrNull()
                            if (maxHeight == null) { invalidPanel = true; continue }
                            if (measuredHeight == null || maxHeight < measuredHeight!!) {
                                measuredCandidate = candidate
                                measuredHeight = maxHeight
                                limitingStep = requirements.indexOf(maxHeight)
                            }
                            if (maxHeight > height) continue
                            val live = current ?: subcompose(StructuredLiveSlot(details.identity, candidate)) { details.panel(details.currentStep, mode, false) }
                                .singleOrNull()?.measure(Constraints(minWidth = candidateWidth, maxWidth = candidateWidth,
                                    minHeight = 0, maxHeight = Constraints.Infinity))
                                ?: continue
                            if (live.width != candidateWidth || live.height <= 0 || live.height != requirements[details.currentStep] || live.height > height) {
                                invalidPanel = true
                                continue
                            }
                            chosen = candidate
                            chosenPlaceable = live
                            measuredCandidate = candidate
                            measuredHeight = maxHeight
                            limitingStep = requirements.indexOf(maxHeight)
                            break
                        }
                        if (chosen != null) break
                    }
                    // Only the seven opted-in graph panels can use this second pass.
                    // Measure every state with a full first explanation line and all essential siblings.
                    if (chosen == null && details.graphStepsFallback) {
                        for (mode in DetailsDensity.entries) {
                            val minimum = details.minimumWidthsPx[mode] ?: continue
                            if (minimum <= 0 || minimum > maximumDetails) continue
                            for (candidateWidth in structuredCandidateWidths(available, sceneMinimum, preferred, minimum)) {
                                if (details.sceneFits?.invoke(available - candidateWidth, height, ref, density.density) == false) continue
                                val candidate = StructuredCandidate(candidateWidth, mode)
                                val requirements = minimumCache[candidate] ?: buildList {
                                    for (index in 0 until details.stepCount) {
                                        val child = subcompose(GraphMinimumRowSlot(details.identity, candidate, index)) {
                                            CompositionLocalProvider(LocalGraphR2B5BMinimumProbe provides true) {
                                                details.panel(index, mode, true)
                                            }
                                        }.singleOrNull()?.measure(Constraints(minWidth = candidateWidth, maxWidth = candidateWidth)) ?: break
                                        if (child.width != candidateWidth || child.height <= 0) break
                                        add(child.height)
                                    }
                                }.also { if (it.size == details.stepCount) minimumCache[candidate] = it }
                                val required = requirements.maxOrNull() ?: continue
                                if (requirements.size != details.stepCount || required > height) continue
                                val live = subcompose(GraphBoundedRowSlot(details.identity, candidate)) {
                                    details.panel(details.currentStep, mode, false)
                                }.singleOrNull()?.measure(Constraints(minWidth = candidateWidth, maxWidth = candidateWidth, maxHeight = height)) ?: continue
                                if (live.width != candidateWidth || live.height < requirements[details.currentStep] || live.height > height) continue
                                chosen = candidate
                                chosenPlaceable = live
                                measuredCandidate = candidate
                                measuredHeight = required
                                limitingStep = requirements.indexOf(required)
                                break
                            }
                            if (chosen != null) break
                        }
                    }
                }
            }
            val detailsWidth = chosen?.width ?: preferred
            val sceneWidth = available - detailsWidth
            val reason = when {
                chosen != null -> "valid"
                !bounded || available <= 1 -> "invalid body"
                ref == null -> "missing scene measurement"
                stale -> "stale or incompatible scene"
                details.minimumWidthsPx.isEmpty() -> "missing content width requirements"
                invalidPanel -> "invalid or incompatible panel measurement"
                else -> "no valid candidate"
            }
            details.observe?.invoke(StructuredAllocationObservation(width, height, gapPx, sceneWidth, detailsWidth,
                chosen?.density ?: measuredCandidate?.density, measuredCandidate?.width, measuredHeight, limitingStep, reason,
                sceneHeightPx = height, detailsHeightPx = height))
            val scenePlaceable = subcompose("scene") {
                CompositionLocalProvider(LocalVisualizerSceneRequirements provides owner) {
                    Box(Modifier.fillMaxSize()) { visualContent() }
                }
            }.single().measure(Constraints.fixed(sceneWidth.coerceAtLeast(0), height.coerceAtLeast(0)))
            val detailsPlaceable = chosenPlaceable ?: subcompose(StructuredFallbackSlot(details.identity)) {
                Column(Modifier.fillMaxSize().let { if (detailsScrollable) it.verticalScroll(rememberScrollState()) else it }) {
                    if (details.currentStep in 0 until details.stepCount) details.panel(details.currentStep, details.fallbackDensity, false)
                }
            }.single().measure(Constraints.fixed(detailsWidth.coerceAtLeast(0), height.coerceAtLeast(0)))
            layout(width, height) {
                scenePlaceable.placeRelative(0, 0)
                detailsPlaceable.placeRelative(sceneWidth + gapPx, 0)
            }
        }
    }
}

/** Stacked counterpart: the details width is the actual body width, with no width search. */
@Composable
internal fun StructuredVisualizerColumn(
    modifier: Modifier, visualWeight: Float, gap: Dp,
    details: VisualizerStructuredDetails, visualContent: @Composable () -> Unit,
    detailsScrollable: Boolean = true
) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val textStyle = LocalTextStyle.current
        val resolver = LocalFontFamilyResolver.current
        val widthPx = with(density) { maxWidth.roundToPx() }
        val heightPx = with(density) { maxHeight.roundToPx() }
        val gapPx = with(density) { gap.roundToPx() }
        val owner = remember(details.identity, widthPx, heightPx, density.density, density.fontScale) {
            VisualizerRequirementsOwner(true)
        }
        val cache = remember(owner, details.identity, details.stepCount, details.minimumWidthsPx,
            widthPx, heightPx, density.density, density.fontScale, direction, textStyle, resolver) {
            mutableMapOf<DetailsDensity, List<Int>>()
        }
        val minimumCache = remember(cache) { mutableMapOf<DetailsDensity, List<Int>>() }
        val scene = owner.scenes.values.singleOrNull()
        val expected = owner.expectedSceneIdentities.values.singleOrNull()
        val invalid = owner.invalidSceneEnvelopes.isNotEmpty() ||
            visualizerAmbiguousSceneSources(owner.scenes.size, owner.expectedSceneIdentities.size,
                owner.responsiveHeaps.size, owner.viewportMeasurements.size)
        var reference by remember(owner) { mutableStateOf<VisualizerSceneRequirements?>(null) }
        LaunchedEffect(owner, scene) { reference = visualizerSceneReference(reference, scene, true) }
        val ref = reference
        val stale = invalid || expected == null || expected.sequenceIdentity != details.sceneIdentity || visualizerSceneIdentityIncompatible(expected, ref) ||
            (scene != null && ref != null && scene.sequenceIdentity != ref.sequenceIdentity)

        SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
            val height = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
            val bounded = constraints.hasBoundedWidth && constraints.hasBoundedHeight && gapPx >= 0 && width > 0 &&
                height > gapPx && height - gapPx > 1
            val available = if (bounded) height - gapPx else 0
            val preferred = if (bounded && visualWeight.isFinite() && visualWeight > 0f)
                (available / (visualWeight + 1f)).roundToInt().coerceIn(1, available - 1) else 0
            var chosenMode: DetailsDensity? = null
            var chosenHeight = 0
            var chosenPlaceable: Placeable? = null
            var measuredHeight: Int? = null
            var limitingStep: Int? = null
            var measuredMode: DetailsDensity? = null
            var invalidPanel = false
            if (bounded && preferred > 0 && !stale && ref != null && !ref.hasUserInteracted &&
                details.stepCount > 0 && details.currentStep in 0 until details.stepCount &&
                ref.automaticFitScale.isFinite() && ref.automaticFitScale > 0f) {
                val minimumSceneWidth = ceil(ref.widthPx.toDouble() * ref.automaticFitScale).toLong()
                val minimumSceneHeight = ceil(ref.heightPx.toDouble() * ref.automaticFitScale).toLong()
                val responsive = details.sceneFits != null
                if ((responsive || (minimumSceneWidth > 0L && minimumSceneWidth <= width.toLong())) &&
                    (responsive || (minimumSceneHeight > 0L && minimumSceneHeight < available.toLong()))) {
                    val sceneMinimum = if (responsive) 1 else minimumSceneHeight.toInt()
                    val maximumDetails = available - sceneMinimum
                    for (mode in DetailsDensity.entries) {
                        val minimumWidth = details.minimumWidthsPx[mode] ?: continue
                        if (minimumWidth <= 0 || minimumWidth > width) continue
                        var current: Placeable? = null
                        val cached = cache[mode]
                        val requirements = if (cached != null) cached else {
                            val heights = ArrayList<Int>(details.stepCount)
                            for (index in 0 until details.stepCount) {
                                val measurable = subcompose(StructuredColumnSlot(details.identity, mode, index)) {
                                    details.panel(index, mode, true)
                                }.singleOrNull() ?: break
                                val child = measurable.measure(Constraints(minWidth = width, maxWidth = width,
                                    minHeight = 0, maxHeight = Constraints.Infinity))
                                if (child.width != width || child.height <= 0) break
                                heights.add(child.height)
                                if (details.reusableTrial && index == details.currentStep) current = child
                            }
                            if (heights.size == details.stepCount) cache[mode] = heights
                            heights
                        }
                        if (requirements.size != details.stepCount) { invalidPanel = true; continue }
                        val required = requirements.maxOrNull()
                        if (required == null) { invalidPanel = true; continue }
                        if (measuredHeight == null || required < measuredHeight!!) {
                            measuredHeight = required
                            limitingStep = requirements.indexOf(required)
                            measuredMode = mode
                        }
                        if (required > maximumDetails) continue
                        val live = current ?: subcompose(StructuredColumnLiveSlot(details.identity, mode)) {
                            details.panel(details.currentStep, mode, false)
                        }.singleOrNull()?.measure(Constraints(minWidth = width, maxWidth = width,
                            minHeight = 0, maxHeight = Constraints.Infinity)) ?: continue
                        if (live.width != width || live.height <= 0 || live.height != requirements[details.currentStep]) {
                            invalidPanel = true
                            continue
                        }
                        val candidateHeights = listOf(maxOf(required, preferred).coerceAtMost(maximumDetails),
                            required.coerceAtLeast(1), maximumDetails).distinct()
                        for (detailsHeight in candidateHeights) {
                            val sceneHeight = available - detailsHeight
                            if (detailsHeight <= 0 || sceneHeight <= 0 ||
                                details.sceneFits?.invoke(width, sceneHeight, ref, density.density) == false) continue
                            chosenMode = mode
                            chosenHeight = detailsHeight
                            chosenPlaceable = live
                            measuredHeight = required
                            limitingStep = requirements.indexOf(required)
                            measuredMode = mode
                            break
                        }
                        if (chosenMode != null) break
                    }
                    if (chosenMode == null && details.graphStepsFallback) {
                        for (mode in DetailsDensity.entries) {
                            val minimumWidth = details.minimumWidthsPx[mode] ?: continue
                            if (minimumWidth <= 0 || minimumWidth > width) continue
                            val requirements = minimumCache[mode] ?: buildList {
                                for (index in 0 until details.stepCount) {
                                    val child = subcompose(GraphMinimumColumnSlot(details.identity, mode, index)) {
                                        CompositionLocalProvider(LocalGraphR2B5BMinimumProbe provides true) {
                                            details.panel(index, mode, true)
                                        }
                                    }.singleOrNull()?.measure(Constraints(minWidth = width, maxWidth = width)) ?: break
                                    if (child.width != width || child.height <= 0) break
                                    add(child.height)
                                }
                            }.also { if (it.size == details.stepCount) minimumCache[mode] = it }
                            val required = requirements.maxOrNull() ?: continue
                            if (requirements.size != details.stepCount || required > maximumDetails) continue
                            val candidateHeights = listOf(maxOf(required, preferred).coerceAtMost(maximumDetails), required, maximumDetails).distinct()
                            for (detailsHeight in candidateHeights) {
                                val sceneHeight = available - detailsHeight
                                if (detailsHeight <= 0 || sceneHeight <= 0 ||
                                    details.sceneFits?.invoke(width, sceneHeight, ref, density.density) == false) continue
                                val live = subcompose(GraphBoundedColumnSlot(details.identity, mode, detailsHeight)) {
                                    details.panel(details.currentStep, mode, false)
                                }.singleOrNull()?.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = detailsHeight)) ?: continue
                                if (live.width != width || live.height < requirements[details.currentStep] || live.height > detailsHeight) continue
                                chosenMode = mode
                                chosenHeight = detailsHeight
                                chosenPlaceable = live
                                measuredHeight = required
                                limitingStep = requirements.indexOf(required)
                                measuredMode = mode
                                break
                            }
                            if (chosenMode != null) break
                        }
                    }
                }
            }
            val detailsHeight = if (chosenMode != null) chosenHeight else preferred
            val sceneHeight = available - detailsHeight
            val reason = when {
                chosenMode != null -> "valid"
                !bounded -> "invalid body"
                ref == null -> "missing scene measurement"
                stale -> "stale or incompatible scene"
                details.minimumWidthsPx.isEmpty() -> "missing content width requirements"
                invalidPanel -> "invalid or incompatible panel measurement"
                else -> "no valid candidate"
            }
            details.observe?.invoke(StructuredAllocationObservation(width, height, gapPx, width, width,
                chosenMode ?: measuredMode, width.takeIf { measuredHeight != null }, measuredHeight, limitingStep, reason,
                sceneHeightPx = sceneHeight, detailsHeightPx = detailsHeight))
            val scenePlaceable = subcompose("column-scene") {
                CompositionLocalProvider(LocalVisualizerSceneRequirements provides owner) {
                    Box(Modifier.fillMaxSize()) { visualContent() }
                }
            }.single().measure(Constraints.fixed(width.coerceAtLeast(0), sceneHeight.coerceAtLeast(0)))
            val detailsPlaceable = chosenPlaceable ?: subcompose(StructuredColumnFallbackSlot(details.identity)) {
                Column(Modifier.fillMaxSize().let { if (detailsScrollable) it.verticalScroll(rememberScrollState()) else it }) {
                    if (details.currentStep in 0 until details.stepCount) details.panel(details.currentStep, details.fallbackDensity, false)
                }
            }.single().measure(Constraints.fixed(width.coerceAtLeast(0), detailsHeight.coerceAtLeast(0)))
            layout(width, height) {
                scenePlaceable.placeRelative(0, 0)
                detailsPlaceable.placeRelative(0, sceneHeight + gapPx)
            }
        }
    }
}
