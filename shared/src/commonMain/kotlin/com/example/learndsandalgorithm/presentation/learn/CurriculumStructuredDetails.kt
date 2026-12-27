package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp

/** Only the four R4-B5 scenes opt in. No change to existing visualizers or allocator. */
internal data class CurriculumDetailFrame(
    val operation: String,
    val explanation: String,
    val values: List<String> = emptyList()
)

@Composable
internal fun curriculumStructuredDetails(
    frames: List<CurriculumDetailFrame>, index: Int, identity: Any,
    tree: Boolean = false
): VisualizerStructuredDetails {
    val base = LocalTextStyle.current
    val scale = LocalDensity.current.fontScale
    val enlarged = scale > 1f
    val treeSteps = remember(frames) { frames.map { frame ->
        R2EssentialStep(frame.explanation, frame.operation,
            frame.values.map { R2SecondaryDetail(it, VisualizerBlueAccent) })
    } }
    val widthFrames = remember(frames, base, tree, scale) { frames.mapIndexed { i, frame ->
        if (tree) {
            val lines = r1DataStructureLines(base, i, frames.size, treeSteps[i], false)
            StructuredWidthFrame(lines.drop(2), lines.take(2))
        } else {
            StructuredWidthFrame(
                listOf(VisualizerEssentialText("CURRENT OPERATION", base.merge(TextStyle(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(frame.operation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)))) +
                    frame.values.map { VisualizerEssentialText(it, base.merge(TextStyle(fontSize = 11.sp, lineHeight = 14.sp))) },
                listOf(VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, lineHeight = if (enlarged) 14.sp else base.lineHeight, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("STEP ${i + 1} / ${frames.size}", base.merge(TextStyle(fontSize = 11.sp, lineHeight = if (enlarged) 14.sp else base.lineHeight, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(frame.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp))))
            )
        }
    } }
    val widths = rememberStructuredMinimumWidths(widthFrames)
    // Distinct composable callback per scenario: retained measurement slots must not
    // invoke a lambda updated with a shorter generation's frames.
    return key(identity) { VisualizerStructuredDetails(frames to identity, frames.size, index, widths,
        reusableTrial = false, fallbackDensity = DetailsDensity.VERY_COMPACT,
        sceneIdentity = identity, graphStepsFallback = false) { requested, mode, trial ->
        val i = requested.coerceIn(frames.indices)
        val frame = frames[i]
        // Never expose trial measurement slots to the UI test hierarchy.
        val live = if (trial) Modifier else Modifier.testTag("curriculum-details")
        if (tree) {
            // Same typography and order as the accepted R1/R2 BST details.
            // Font scale and pane density must not shrink essential text.
            val lines = r1DataStructureLines(base, i, frames.size, treeSteps[i], false)
            Surface(color = Color(0xFF161622), shape = RoundedCornerShape(12.dp), modifier = live.fillMaxWidth()) {
                Column(Modifier.padding(if (enlarged) 3.dp else 4.dp), verticalArrangement = Arrangement.spacedBy(if (enlarged) 1.dp else 2.dp)) {
                    lines.forEach { line -> Text(line.text, style = line.style) }
                }
            }
        } else {
            Column(live.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (enlarged) 1.dp else if (mode == DetailsDensity.NORMAL) 4.dp else 2.dp)) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (enlarged) 0.dp else 1.dp)) {
                    Text("CURRENT OPERATION", color = Color(0xFF9CA3AF), fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
                    Text(frame.operation, color = if (i == frames.lastIndex) VisualizerGreenAccent else VisualizerBlueAccent,
                        fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
                    frame.values.forEach { Text(it, color = VisualizerTextPrimary, fontSize = 11.sp, lineHeight = 14.sp) }
                }
                // The current explanation is essential, not a scrollable history.
                if (enlarged) {
                    // StepsCard's title and counter inherit lineHeight. The app theme's
                    // 24sp line box is much taller than its 12sp/11sp labels. Scope the
                    // override to this card; preserve the font sizes and 18sp body line.
                    CompositionLocalProvider(LocalTextStyle provides base.copy(lineHeight = 14.sp)) {
                        StepsCard("Steps", frame.explanation, i, frames.size, i == frames.lastIndex,
                            cardDensity = DetailsDensity.VERY_COMPACT)
                    }
                } else {
                    StepsCard("Steps", frame.explanation, i, frames.size, i == frames.lastIndex, cardDensity = mode)
                }
            }
        }
    } }
}

/**
 * R4-B5 only: use the established tree-style selector-over-scene arrangement at
 * enlarged text sizes. In the landscape dialog this recovers the selector's
 * height for the essential details, and the optional portrait body also opts
 * into VisualizerModal's existing compact large-text chrome.
 * At normal text size both callbacks are null: the accepted allocator and
 * card layout remain exactly on their previous paths.
 */
@Composable
internal fun curriculumLargeTextLandscapeBody(details: VisualizerStructuredDetails):
    (@Composable (Modifier, Dp, Float, @Composable () -> Unit, @Composable () -> Unit, @Composable () -> Unit) -> Unit)? {
    if (LocalDensity.current.fontScale <= 1f) return null
    return { modifier, selectorGap, visualWeight, selector, scene, _ ->
        CurriculumEnlargedDetailsBody(modifier, details, scene, selector, selectorGap, visualWeight)
    }
}

@Composable
internal fun curriculumLargeTextPortraitBody(details: VisualizerStructuredDetails):
    (@Composable (Modifier, @Composable () -> Unit, @Composable () -> Unit) -> Unit)? {
    if (LocalDensity.current.fontScale <= 1f) return null
    return { modifier, scene, _ ->
        CurriculumEnlargedDetailsBody(modifier, details, scene, null, 0.dp, 1.4f)
    }
}

private data class CurriculumDetailProbe(val identity: Any, val width: Int, val step: Int)
private data class CurriculumDetailLive(val identity: Any)

/**
 * Measure the actual unbounded-height detail panel for every step before
 * reserving its size. Cache the whole-scenario envelope, not the current step,
 * so advancing, reversing or zooming does not cause the pane split to jump.
 * No font-size override, scrolling of essential text, or shared allocator edit.
 */
@Composable
private fun CurriculumEnlargedDetailsBody(
    modifier: Modifier,
    details: VisualizerStructuredDetails,
    scene: @Composable () -> Unit,
    selector: (@Composable () -> Unit)?,
    selectorGap: Dp,
    visualWeight: Float
) {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val fontResolver = LocalFontFamilyResolver.current
    val textStyle = LocalTextStyle.current
    val heights = remember(details.identity, details.stepCount, density.density,
        density.fontScale, direction, fontResolver, textStyle) { mutableMapOf<Int, Int>() }
    val landscape = selector != null
    val gap = with(density) { (if (landscape) 4.dp else 8.dp).roundToPx() }
    val selectorSpacing = with(density) { selectorGap.roundToPx() }

    SubcomposeLayout(modifier) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        // The modal supplies bounded dimensions. Avoid invalid constraints even
        // during an extremely small/transient window configuration.
        if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight || width <= 1 || height <= 1) {
            layout(constraints.minWidth, constraints.minHeight) {}
        } else {
            fun requiredHeight(paneWidth: Int): Int = heights.getOrPut(paneWidth) {
                var maximum = 0
                for (i in 0 until details.stepCount) {
                    val child = subcompose(CurriculumDetailProbe(details.identity, paneWidth, i)) {
                        details.panel(i, DetailsDensity.VERY_COMPACT, true)
                    }.single().measure(Constraints(minWidth = paneWidth, maxWidth = paneWidth))
                    maximum = maxOf(maximum, child.height)
                }
                maximum
            }
            // Measure the live panel separately, not a trial composition.
            fun livePanel(w: Int, h: Int) = subcompose(CurriculumDetailLive(details.identity)) {
                Box(Modifier.fillMaxSize()) {
                    details.panel(details.currentStep, DetailsDensity.VERY_COMPACT, false)
                }
            }.single().measure(Constraints.fixed(w, h))

            if (landscape) {
                val rowGap = gap.coerceAtMost(width - 2)
                val available = width - rowGap
                val preferred = (available / (visualWeight + 1f)).roundToInt().coerceIn(1, available - 1)
                // Prefer the existing split. Only widen the details as needed,
                // up to 70% of the body, leaving a nonzero, zoomable scene.
                val maximum = maxOf(preferred, (available * 0.70f).roundToInt())
                    .coerceIn(1, available - 1)
                val candidates = (0..5).map { preferred + (maximum - preferred) * it / 5 }.distinct()
                val detailsWidth = candidates.firstOrNull { requiredHeight(it) <= height } ?: maximum
                val sceneWidth = available - detailsWidth
                val selectorPlaceable = subcompose("curriculum-selector") {
                    Box { selector?.invoke() }
                }.single().measure(Constraints(maxWidth = sceneWidth, maxHeight = height))
                val sceneTop = (selectorPlaceable.height + if (selectorPlaceable.height > 0) selectorSpacing else 0)
                    .coerceAtMost(height)
                val scenePlaceable = subcompose("curriculum-scene-slot") {
                    Box(Modifier.fillMaxSize()) { scene() }
                }.single().measure(Constraints.fixed(sceneWidth, height - sceneTop))
                val panel = livePanel(detailsWidth, height)
                // A no-fit case remains detectable by the strict geometry tests;
                // do not claim a fit by hiding or scaling down essential text.
                layout(width, height) {
                    selectorPlaceable.placeRelative(0, 0)
                    scenePlaceable.placeRelative(0, sceneTop)
                    panel.placeRelative(sceneWidth + rowGap, 0)
                }
            } else {
                val columnGap = gap.coerceAtMost(height - 2)
                val available = height - columnGap
                val maximum = (available * 0.70f).roundToInt().coerceIn(1, available - 1)
                val panelHeight = requiredHeight(width).coerceIn(1, maximum)
                val sceneHeight = available - panelHeight
                val scenePlaceable = subcompose("curriculum-scene-slot") {
                    Box(Modifier.fillMaxSize()) { scene() }
                }.single().measure(Constraints.fixed(width, sceneHeight))
                val panel = livePanel(width, panelHeight)
                layout(width, height) {
                    scenePlaceable.placeRelative(0, 0)
                    panel.placeRelative(0, sceneHeight + columnGap)
                }
            }
        }
    }
}
