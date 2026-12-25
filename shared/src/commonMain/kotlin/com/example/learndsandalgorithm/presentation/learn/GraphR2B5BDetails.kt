package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

internal val LocalGraphR2B5BMinimumProbe = staticCompositionLocalOf { false }

private const val GraphStepsSlot = "r2b5b-steps-slot"

/** Natural height for probes, bounded Steps only for the live panel. */

@Composable
internal fun GraphR2B5BDetailsColumn(gap: Dp, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth().testTag("r2b5b-details")) { children, constraints ->
        val width = constraints.maxWidth
        val gapPx = gap.roundToPx()
        val gaps = gapPx * (children.size - 1).coerceAtLeast(0)
        val natural = Constraints(maxWidth = width)
        val stepsIndex = children.indexOfFirst { it.layoutId == GraphStepsSlot }
        require(stepsIndex >= 0 && children.count { it.layoutId == GraphStepsSlot } == 1)
        val measured = arrayOfNulls<androidx.compose.ui.layout.Placeable>(children.size)
        var essentialHeight = 0
        children.forEachIndexed { index, child ->
            if (index != stepsIndex) {
                val placeable = child.measure(natural)
                measured[index] = placeable
                essentialHeight += placeable.height
            }
        }
        val stepsHeight = if (constraints.hasBoundedHeight)
            graphR2B5BStepsBudget(constraints.maxHeight, essentialHeight, gaps) else Constraints.Infinity
        measured[stepsIndex] = children[stepsIndex].measure(Constraints(maxWidth = width, maxHeight = stepsHeight))
        val fullHeight = essentialHeight + measured[stepsIndex]!!.height + gaps
        val actualWidth = if (constraints.hasBoundedWidth) width else measured.maxOfOrNull { it!!.width } ?: 0
        layout(constraints.constrainWidth(actualWidth), constraints.constrainHeight(fullHeight)) {
            var y = 0
            measured.forEach { child ->
                child!!.placeRelative(0, y)
                y += child.height + gapPx
            }
        }
    }
}

internal fun graphR2B5BStepsDensity(density: DetailsDensity): DetailsDensity = when (density) {
    DetailsDensity.NORMAL -> DetailsDensity.COMPACT
    DetailsDensity.COMPACT, DetailsDensity.VERY_COMPACT -> DetailsDensity.VERY_COMPACT
}

@Composable
internal fun GraphR2B5BStepsCard(label: String, explanation: String, stepIndex: Int, totalSteps: Int,
    isCompleted: Boolean, compact: Boolean = true, cardDensity: DetailsDensity = DetailsDensity.COMPACT) {
    StepsCard(label, explanation, stepIndex, totalSteps, isCompleted, compact = compact,
        modifier = Modifier.layoutId(GraphStepsSlot).testTag("r2b5b-steps-card"), cardDensity = graphR2B5BStepsDensity(cardDensity),
        scrollExplanation = true)
}

/** Conservative content-derived minimum widths for the original rows, cards and equal columns. */
internal class GraphR2B5BWidths(private val minimumText: (String, Int, Boolean, Boolean) -> Int,
    private val dpToPx: (Float) -> Int) {
    fun text(value: String, size: Int, bold: Boolean = true): Int = minimumText(value, size, bold, false)
    fun naturalText(value: String, size: Int): Int = minimumText(value, size, true, true)
    fun inset(width: Int, padding: Float): Int = width + 2 * dpToPx(padding)
    fun row(vararg widths: Int, gap: Float = 0f): Int = widths.sum() + (widths.size - 1).coerceAtLeast(0) * dpToPx(gap)
    fun equal(vararg widths: Int, gap: Float = 0f): Int = (widths.maxOrNull() ?: 0) * widths.size + (widths.size - 1).coerceAtLeast(0) * dpToPx(gap)
    fun queue(title: String, items: List<String>): Int = inset(maxOf(text(title, 11),
        if (items.isEmpty()) text("Empty", 11, false) else items.maxOf { inset(text(it, 11), 5f) }), 3f)
}

@Composable
internal fun <T> graphR2B5BStructuredDetails(steps: List<T>, index: Int, sceneIdentity: Any,
    badge: (T) -> String, explanation: (T) -> String, badgeSize: Int,
    sceneFits: ((Int, Int, VisualizerSceneRequirements, Float) -> Boolean)? = null,
    extraWidth: GraphR2B5BWidths.(T) -> Int,
    panel: @Composable (Int, Boolean) -> Unit): VisualizerStructuredDetails {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()
    val frames = remember(steps, base, density, measurer, direction, resolver, badgeSize) {
        fun style(size: Int, bold: Boolean = true) = base.merge(TextStyle(fontSize = size.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
        val widths = GraphR2B5BWidths({ value, size, bold, natural ->
            val layout = measurer.measure(value, style(size, bold), softWrap = !natural)
            val measured = if (natural) layout.size.width.toFloat() else layout.multiParagraph.intrinsics.minIntrinsicWidth
            ceil(measured.toDouble()).toInt().coerceIn(1, 100000)
        }, { value -> with(density) { value.dp.roundToPx() } })
        steps.mapIndexed { i, step -> StructuredWidthFrame(
            listOf(VisualizerEssentialText(badge(step), style(badgeSize))),
            listOf(VisualizerEssentialText("Steps", style(12)),
                VisualizerEssentialText("STEP ${i + 1} / ${steps.size}", style(11)),
                VisualizerEssentialText(explanation(step), base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))),
            extraMinimumPx = widths.extraWidth(step))
        }
    }
    val minima = rememberStructuredMinimumWidths(frames)
    val minimumWidths = minima[DetailsDensity.VERY_COMPACT]?.let { mapOf(DetailsDensity.COMPACT to it) } ?: emptyMap()
    return VisualizerStructuredDetails(steps to sceneIdentity, steps.size, index, minimumWidths,
        reusableTrial = false, sceneFits = sceneFits, fallbackDensity = DetailsDensity.COMPACT,
        sceneIdentity = sceneIdentity, graphStepsFallback = true) { i, _, trial -> panel(i, trial) }
}
