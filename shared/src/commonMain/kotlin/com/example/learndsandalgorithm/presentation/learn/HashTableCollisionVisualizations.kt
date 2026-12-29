package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.foundation.layout.width
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.learndsandalgorithm.core.platform.LandscapeOrientationEffect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)
internal val collisionScenarioOptions = listOf(
    CollisionStrategy.SEPARATE_CHAINING to "Separate Chaining",
    CollisionStrategy.LINEAR_PROBING to "Open Addressing (Linear Probing)"
)

@Composable
internal fun HashTableCollisionVisualizationCard(
    title: String = "Collisions and Collision Resolution",
    useSceneArchitecture: Boolean = true
) {
    var selectedStrategy by rememberSaveable { mutableStateOf(CollisionStrategy.SEPARATE_CHAINING) }
    val steps = remember(selectedStrategy) { HashTableCollisionTrace.stepsForStrategy(selectedStrategy) }
    val scenes = remember(steps) { HashTableSceneBuilder.buildCollisionScenes(steps) }
    val sequenceEntities = remember(scenes) { scenes.flatMap { it.subScenes }.flatMap { it.entities } }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0,
        key = selectedStrategy
    )
    val viewportState = rememberVisualizerCanvasState(key = selectedStrategy)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]
    val currentScene = scenes.getOrNull(stepIndex)

    if (!autoExpand) {
        ArrayWindowButton(text = "Open collision visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val isTableFull = step.event == CollisionTraceEvent.COMPLETE && step.badgeText == "TABLE FULL"

        val statusText = when {
            isTableFull -> "TABLE FULL"
            step.event == CollisionTraceEvent.START -> "READY · ${if (selectedStrategy == CollisionStrategy.SEPARATE_CHAINING) "CHAINING" else "PROBING"}"
            step.event == CollisionTraceEvent.SELECT_KEY -> "KEY: ${step.activeKey}"
            step.event == CollisionTraceEvent.COMPUTE_HASH -> "HASH INDEX = ${step.initialHashIndex}"
            step.event == CollisionTraceEvent.COLLISION_DETECTED -> "COLLISION AT [${step.highlightedBucketIndex}]!"
            step.event == CollisionTraceEvent.CHAIN_NODE -> "CHAINED AT [${step.highlightedBucketIndex}]"
            step.event == CollisionTraceEvent.PROBE_NEXT_SLOT -> "PROBING SLOT [${step.currentProbeIndex}]"
            step.event == CollisionTraceEvent.INSERT_ENTRY -> "STORED AT [${step.highlightedBucketIndex}]"
            step.event == CollisionTraceEvent.COMPLETE -> "COMPLETE"
            else -> "READY"
        }

        val statusColor = when {
            isTableFull -> RedAccent
            step.event == CollisionTraceEvent.COLLISION_DETECTED -> RedAccent
            step.event == CollisionTraceEvent.COMPLETE -> GreenAccent
            step.event == CollisionTraceEvent.CHAIN_NODE || step.event == CollisionTraceEvent.INSERT_ENTRY -> OrangeAccent
            step.event == CollisionTraceEvent.PROBE_NEXT_SLOT -> BlueAccent
            else -> TextSecondary
        }

        if (useSceneArchitecture && currentScene != null) {
            val closeLesson = LocalVisualizerClose.current
            val close = { playback.reset(); viewportState.reset(); isExpanded = false; closeLesson() }
            Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                LandscapeOrientationEffect(enabled = true)
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val shortLandscape = maxHeight < 360.dp
                    val detailsWidth = when {
                        maxWidth < 700.dp -> 216.dp
                        maxWidth < 800.dp -> 236.dp
                        else -> 260.dp
                    }
                    val visualHeaderWidth = maxWidth - detailsWidth - 24.dp
                    val playbackSize = if (shortLandscape) 40.dp else 44.dp

                    Surface(color = VisualizerDarkCardBgColor, modifier = Modifier.fillMaxSize()) {
                        Column(
                            Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.width(visualHeaderWidth)
                                ) {
                                    Text(
                                        title,
                                        color = OrangeAccent,
                                        fontSize = 12.sp,
                                        maxLines = 1
                                    )
                                    CollisionStrategySelector(selectedStrategy, compact = true) {
                                        if (it != selectedStrategy) {
                                            playback.reset()
                                            selectedStrategy = it
                                        }
                                    }
                                }
                                Box(Modifier.align(Alignment.TopEnd)) {
                                    ArrayWindowButton("Close", "✕", close)
                                }
                            }

                            Row(
                                Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    key(selectedStrategy) {
                                        HashTableSceneRenderer(
                                            currentScene,
                                            Modifier.fillMaxSize(),
                                            HashTableSceneMode.COLLISION_STRUCTURE,
                                            sequenceEntities,
                                            scenes,
                                            viewportState
                                        )
                                    }
                                }
                                CollisionLandscapeDetailsPanel(
                                    step = step, steps = steps, stepIndex = stepIndex,
                                    modifier = Modifier.width(detailsWidth).fillMaxHeight()
                                )
                            }

                            VisualizerPlaybackBar(
                                isPlaying = playback.isPlaying,
                                isCompleted = playback.isCompleted,
                                canGoPrevious = playback.canGoPrevious,
                                onReset = { playback.reset(); viewportState.reset() },
                                onPrevious = { playback.previous() },
                                onPlayPause = { playback.togglePlayback() },
                                onNext = { playback.next() },
                                controlSize = playbackSize,
                                spacing = if (shortLandscape) 4.dp else 8.dp,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            return
        }

        VisualizerModal(
            title = title,
            statusText = statusText,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            fullWidthVisualWeight = 1.8f,
            detailsScrollable = false,
            statusColor = statusColor,
            onReset = { playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                viewportState.reset()
                isExpanded = false
            },
            topContent = {
                CollisionStrategySelector(
                    selectedStrategy = selectedStrategy,
                    onStrategySelected = { newStrategy ->
                        if (newStrategy != selectedStrategy) {
                            playback.reset()
                            selectedStrategy = newStrategy
                        }
                    }
                )
            },
            visualContent = {
                FitToPane(modifier = Modifier.fillMaxSize()) {
                    HashTableCollisionVisualizationContent(step = step, scale = 1f)
                }
            },
            detailsContent = {
                HashTableCollisionDetailsAndStepsContent(
                    step = step,
                    steps = steps,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    scale = 1f
                )
            }
        )
    }
}

@Composable
private fun CollisionStrategySelector(
    selectedStrategy: CollisionStrategy,
    compact: Boolean = false,
    onStrategySelected: (CollisionStrategy) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(Modifier.padding(bottom = if (compact) 0.dp else 6.dp)) {
        Text(collisionScenarioOptions.first { it.first == selectedStrategy }.second + " ▾", color = OrangeAccent,
            modifier = Modifier.clickable { menuOpen = true }.padding(6.dp))
        AppOverlayMenu(menuOpen, { menuOpen = false }) {
            collisionScenarioOptions.forEach { (strategy, label) ->
                AppOverlayMenuItem(isSelected = strategy == selectedStrategy, text = { Text(label) }, onClick = { menuOpen = false; onStrategySelected(strategy) })
            }
        }
    }
}

@Composable
private fun HashTableCollisionVisualizationContent(step: CollisionTraceStep, scale: Float) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp * scale),
        modifier = Modifier.padding(horizontal = 8.dp)
    ) {
        // Status Card
        Surface(
            color = Color(0xFF13131C),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(10.dp * scale).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp * scale)) {
                    Text(
                        text = if (step.strategy == CollisionStrategy.SEPARATE_CHAINING) "SEPARATE CHAINING (LINKED LISTS)" else "OPEN ADDRESSING (LINEAR PROBING)",
                        color = OrangeAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (step.activeKey != null) {
                        Text(
                            text = "Key: \"${step.activeKey}\" → Value: \"${step.activeValue}\"" +
                                (step.initialHashIndex?.let { " (Hash Index = $it)" } ?: ""),
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text("Select playback steps to observe collision resolution.", color = TextSecondary, fontSize = 11.sp)
                    }
                }

                if (step.event == CollisionTraceEvent.COLLISION_DETECTED) {
                    Surface(
                        color = Color(0xFF381212),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, RedAccent)
                    ) {
                        Text(
                            "COLLISION DETECTED",
                            color = RedAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp * scale, vertical = 4.dp * scale)
                        )
                    }
                }
            }
        }

        // Table Representation based on Strategy
        if (step.strategy == CollisionStrategy.SEPARATE_CHAINING) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top
            ) {
                step.chainingBuckets.forEachIndexed { index, chain ->
                    val isHighlighted = index == step.highlightedBucketIndex
                    val isCollision = isHighlighted && step.event == CollisionTraceEvent.COLLISION_DETECTED

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp * scale),
                        modifier = Modifier.weight(1f).padding(horizontal = 2.dp * scale)
                    ) {
                        Text(
                            text = if (isHighlighted) "↓" else " ",
                            color = if (isCollision) RedAccent else OrangeAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )

                        // Bucket Index Header
                        Surface(
                            color = when {
                                isCollision -> Color(0xFF381212)
                                isHighlighted -> Color(0xFF2A1C12)
                                chain.isNotEmpty() -> Color(0xFF13233A)
                                else -> Color(0xFF13131C)
                            },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isCollision -> RedAccent
                                    isHighlighted -> OrangeAccent
                                    chain.isNotEmpty() -> BlueAccent
                                    else -> CardBorderColor
                                }
                            ),
                            modifier = Modifier.fillMaxWidth().height(26.dp * scale)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "[$index]",
                                    color = if (isCollision) RedAccent else if (isHighlighted) OrangeAccent else TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Linked List Chain Nodes
                        if (chain.isEmpty()) {
                            Text(
                                text = "null",
                                color = TextSecondary.copy(alpha = 0.4f),
                                fontSize = 9.sp
                            )
                        } else {
                            chain.forEachIndexed { nodeIdx, node ->
                                Surface(
                                    color = if (isHighlighted && nodeIdx == chain.lastIndex && step.event == CollisionTraceEvent.CHAIN_NODE) Color(0xFF2A1C12) else Color(0xFF13233A),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, if (isHighlighted && nodeIdx == chain.lastIndex) OrangeAccent else BlueAccent),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 4.dp * scale, vertical = 3.dp * scale),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(node.key, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                        Text(node.value, color = BlueAccent, fontSize = 9.sp, maxLines = 1)
                                    }
                                }
                                Text(
                                    text = if (nodeIdx < chain.lastIndex) "↓" else "• null",
                                    color = TextSecondary,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Linear Probing UI
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                step.linearSlots.forEachIndexed { index, slot ->
                    val isHighlighted = index == step.highlightedBucketIndex
                    val isProbed = index in step.probedIndices
                    val isCollision = isHighlighted && step.event == CollisionTraceEvent.COLLISION_DETECTED
                    val isProbeTarget = index == step.currentProbeIndex && step.event == CollisionTraceEvent.PROBE_NEXT_SLOT
                    val isOccupied = slot != null

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp * scale),
                        modifier = Modifier.weight(1f).padding(horizontal = 2.dp * scale)
                    ) {
                        Text(
                            text = when {
                                isCollision -> "COLLISION"
                                isProbeTarget -> "PROBE"
                                isHighlighted -> "TARGET"
                                isProbed -> "PROBED"
                                else -> " "
                            },
                            color = when {
                                isCollision -> RedAccent
                                isProbeTarget -> BlueAccent
                                isHighlighted -> OrangeAccent
                                isProbed -> TextSecondary
                                else -> Color.Transparent
                            },
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )

                        Surface(
                            color = when {
                                isCollision -> Color(0xFF381212)
                                isProbeTarget -> Color(0xFF13283A)
                                isHighlighted -> Color(0xFF2A1C12)
                                isOccupied -> Color(0xFF13233A)
                                else -> Color(0xFF13131C)
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isCollision -> RedAccent
                                    isProbeTarget -> BlueAccent
                                    isHighlighted -> OrangeAccent
                                    isOccupied -> BlueAccent
                                    else -> CardBorderColor
                                }
                            ),
                            modifier = Modifier.fillMaxWidth().height(58.dp * scale)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(2.dp * scale),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                if (slot != null) {
                                    Text(slot.key, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(slot.value, color = BlueAccent, fontSize = 9.sp, maxLines = 1)
                                } else {
                                    Text("·", color = TextSecondary.copy(alpha = 0.5f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Text(
                            text = "[$index]",
                            color = if (isHighlighted) OrangeAccent else TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HashTableCollisionDetailsAndStepsContent(
    step: CollisionTraceStep,
    steps: List<CollisionTraceStep>,
    stepIndex: Int,
    totalSteps: Int,
    scale: Float,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    R1DataStructureDetails(
        stepKey = step.strategy to stepIndex, stepIndex = stepIndex, totalSteps = totalSteps,
        explanation = step.explanation, operation = step.badgeText, modifier = modifier,
        operationColor = collisionDetailsOperationColor(step),
        secondary = collisionSecondaryDetails(step),
        sequence = steps.map(::collisionEssentialStep)
    )
}

private fun collisionSecondaryDetails(item: CollisionTraceStep): List<R2SecondaryDetail> {
    val occupied = if (item.strategy == CollisionStrategy.SEPARATE_CHAINING) {
        item.chainingBuckets.count { it.isNotEmpty() }
    } else item.linearSlots.count { it != null }
    val tradeoff = if (item.strategy == CollisionStrategy.SEPARATE_CHAINING) {
        "Tradeoff: Extra memory for linked nodes"
    } else "Tradeoff: Primary clustering risk"
    return listOf(R2SecondaryDetail("Occupied buckets: $occupied / ${item.capacity}", TextPrimary), R2SecondaryDetail(tradeoff, TextSecondary))
}

private fun collisionEssentialStep(item: CollisionTraceStep) =
    R2EssentialStep(item.explanation, item.badgeText, collisionSecondaryDetails(item))

private fun collisionDetailsOperationColor(step: CollisionTraceStep) = when {
    step.badgeText == "TABLE FULL" || step.event == CollisionTraceEvent.COLLISION_DETECTED -> RedAccent
    step.event == CollisionTraceEvent.COMPLETE -> GreenAccent
    else -> OrangeAccent
}

/** Open informational panel: match Hash Table Fundamentals without a separate surface.
 * Measure the complete scenario before selecting typography. In a short viewport,
 * keep the operation and secondary facts visible by scrolling only the explanation.
 */
@Composable
internal fun CollisionLandscapeDetailsPanel(
    step: CollisionTraceStep, steps: List<CollisionTraceStep>, stepIndex: Int,
    modifier: Modifier = Modifier
) {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()
    val normal = remember(steps, base) { steps.mapIndexed { i, item ->
        r1DataStructureLines(base, i, steps.size, collisionEssentialStep(item), false)
    } }
    val compact = remember(steps, base) { steps.mapIndexed { i, item ->
        r1DataStructureLines(base, i, steps.size, collisionEssentialStep(item), true)
    } }
    BoxWithConstraints(modifier.fillMaxSize().testTag("collision-details-panel")) {
        val width = with(density) { maxWidth.roundToPx() }
        val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
        val gapPx = with(density) { 2.dp.roundToPx() }
        fun heights(lines: List<VisualizerEssentialText>) = lines.map {
            measurer.visualizerTextHeight(it.text, it.style, width)
        }
        // Exactly the same 2 dp spacing as the open R1 panel.
        fun overhead(count: Int) = (count - 1).coerceAtLeast(0).toLong() * gapPx
        val normalFits = remember(normal, width, height, density, direction, resolver, measurer, gapPx) {
            normal.all { lines ->
                val sizes = heights(lines)
                sizes.all { it >= 0 } && sizes.sumOf { it.toLong() } + overhead(lines.size) <= height.toLong()
            }
        }
        val lines = if (normalFits) normal[stepIndex] else compact[stepIndex]
        val sizes = heights(lines)
        val fixed = sizes.filterIndexed { i, _ -> i != 1 }
        val budget = height.toLong() - fixed.sumOf { it.toLong() } - overhead(lines.size)
        val minimumLine = measurer.visualizerTextHeight("Ag", lines[1].style, width)
        val boundedExplanation = fixed.all { it >= 0 } && sizes[1] >= 0 && minimumLine > 0 && budget >= minimumLine.toLong()
        // Extreme height or failed measurement: preserve access to every text via full-panel scroll.
        val allScroll = !boundedExplanation
        key(step.strategy, stepIndex) {
            val fullScroll = rememberScrollState()
            Column(Modifier.fillMaxSize().testTag("collision-details-content").let {
                if (allScroll) it.verticalScroll(fullScroll) else it
            }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(lines[0].text, style = lines[0].style)
                val explanationScroll = rememberScrollState()
                // Allocate fixed operation rows first using actual Column measurement.
                // A scrollable explanation is measured without a vertical text limit;
                // its viewport receives the remaining height, even if an estimate differs.
                val explanationModifier = if (boundedExplanation) {
                    Modifier.weight(1f, fill = false)
                        .verticalScroll(explanationScroll).testTag("collision-steps-scroll")
                } else Modifier
                Box(Modifier.fillMaxWidth().then(explanationModifier)) {
                    // Exact available width avoids intrinsic-width rounding differences.
                    Text(lines[1].text, modifier = Modifier.fillMaxWidth(), style = lines[1].style)
                }
                lines.drop(2).forEachIndexed { index, line ->
                    Text(line.text, style = if (index == 1) line.style.copy(color = collisionDetailsOperationColor(step)) else line.style)
                }
            }
        }
    }
}


@Composable
internal fun HashTableCollisionCalculation(meta: HashTableStepMeta) {
    Surface(color = Color(0xFF13131C), shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, CardBorderColor)) {
        Column(Modifier.padding(5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (meta.strategy == CollisionStrategy.SEPARATE_CHAINING) "SEPARATE CHAINING" else "LINEAR PROBING",
                    color = OrangeAccent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text("h(key) = sum(ASCII) % ${meta.capacity}", color = TextSecondary, fontSize = 10.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                meta.activeKey?.let {
                    val index = meta.initialHashIndex?.let { value -> " · Hash Index [$value]" }.orEmpty()
                    CalculationBadge("Key: \"$it\" → Value: \"${meta.activeValue.orEmpty()}\"$index", OrangeAccent)
                }
                if (meta.collisionEvent == CollisionTraceEvent.COLLISION_DETECTED || meta.badgeText == "TABLE FULL")
                    CalculationBadge(if (meta.badgeText == "TABLE FULL") "TABLE FULL" else "COLLISION DETECTED", RedAccent)
            }
            meta.charBreakdown?.let { parts ->
                Surface(
                    color = Color(0xFF1A1A26),
                    border = BorderStroke(1.dp, CardBorderColor),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        parts.joinToString(" + ") { "${it.first}(${it.second})" },
                        Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        color = TextPrimary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
            if (meta.hashSum != null || meta.calculatedIndex != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    meta.hashSum?.let { sum -> CalculationBadge("SUM = $sum", GreenAccent) }
                    meta.calculatedIndex?.let { index ->
                        val target = if (meta.strategy == CollisionStrategy.SEPARATE_CHAINING) "bucket" else "slot"
                        CalculationBadge("${meta.hashSum} % ${meta.capacity} = Index [$index] → $target [$index]", OrangeAccent)
                    }
                }
            }
            if (meta.activeKey == null)
                Text("Select a key to view hash calculation step-by-step.", color = TextSecondary, fontSize = 12.sp, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun CalculationBadge(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.12f), border = BorderStroke(1.dp, color), shape = RoundedCornerShape(4.dp)) {
        Text(text, Modifier.padding(horizontal = 4.dp, vertical = 1.dp), color = color,
            fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold)
    }
}

// Collision traces expose the calculated index from COMPUTE_HASH onward.
// Derive the arithmetic from that snapshot's key without advancing the trace.
internal fun collisionCalculationMetadata(meta: HashTableStepMeta): HashTableStepMeta {
    val key = meta.activeKey ?: return meta
    val index = meta.initialHashIndex ?: return meta
    val parts = key.map { it to it.code }
    return meta.copy(
        charBreakdown = parts,
        hashSum = parts.sumOf { it.second },
        calculatedIndex = index
    )
}
