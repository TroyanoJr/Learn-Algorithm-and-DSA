package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.learndsandalgorithm.core.platform.LandscapeOrientationEffect

/**
 * Modos de maquetado explícitos para el contenedor compartido de visualizadores.
 */
internal enum class VisualizerLayoutMode {
    /**
     * Disposición en 2 columnas (Landscape): Visualización a la izquierda, detalles a la derecha.
     * Utilizado para estructuras compactas o verticales como Stack, Queue y Linked List.
     */
    SPLIT_VIEW,

    /**
     * Presupuesto de pantalla "visual con toda la altura" (Landscape): la visualización ocupa la columna
     * izquierda (~62 % del ancho) con TODA la altura útil entre la cabecera y la barra de reproducción;
     * el panel de pasos/explicación va en la columna derecha. El nombre FULL_WIDTH es histórico:
     * lo escaso en un móvil horizontal es la altura, no el ancho.
     */
    FULL_WIDTH,

    /**
     * Disposición apilada (Landscape): visualización arriba (peso 1.8) y detalles abajo (peso 1).
     * Es el comportamiento ANTERIOR de FULL_WIDTH. Solo para visualizadores muy anchos y bajos.
     */
    STACKED
}

/**
 * Uses the complete scenario envelope only when both text and a single scene have
 * supplied measurements. Otherwise the established weighted layout remains in use.
 */
@Composable
internal fun AdaptiveVisualizerRow(
    modifier: Modifier,
    scenarioKey: Any?,
    visualWeight: Float,
    gap: androidx.compose.ui.unit.Dp,
    detailsSpacing: androidx.compose.ui.unit.Dp,
    detailsScrollable: Boolean,
    visualContent: @Composable () -> Unit,
    detailsContent: @Composable () -> Unit
) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val widthPx = with(density) { maxWidth.roundToPx() }
        val heightPx = with(density) { maxHeight.roundToPx() }
        val gapPx = with(density) { gap.roundToPx() }
        val scope = VisualizerAllocationScope(scenarioKey, widthPx, heightPx, gapPx, visualWeight,
            detailsSpacing.value, detailsScrollable, density.density, density.fontScale)
        val owner = remember(scope) {
            VisualizerRequirementsOwner(scenarioKey != null)
        }
        val fontResolver = LocalFontFamilyResolver.current
        val layoutDirection = LocalLayoutDirection.current
        val measurementCache = remember(owner, measurer, fontResolver, layoutDirection) { VisualizerMeasurementCache() }
        val measurementRevision = measurementCache.revision()
        var previousDetails by remember(owner, widthPx, heightPx, density.density, density.fontScale) {
            mutableStateOf<VisualizerDetailsRequirements?>(null)
        }
        val requirements = visualizerRetainedDetails(owner.details, previousDetails, owner.hasStableScenario)
        SideEffect {
            val current = owner.details
            if (current != null) previousDetails = current.takeIf { it.sequence != null }
        }
        val hasInvalidSceneEnvelope = owner.invalidSceneEnvelopes.isNotEmpty()
        val sequence = requirements?.sequence
        val scene = owner.scenes.values.singleOrNull()
        val expectedIdentity = owner.expectedSceneIdentities.values.singleOrNull()
        val responsiveHeap = owner.responsiveHeaps.values.singleOrNull()
        // The allocator needs the number of sources, not their transient viewport values.
        val viewportSourceCount by remember(owner) { derivedStateOf { owner.viewportMeasurements.size } }
        val ambiguousScenes = visualizerAmbiguousSceneSources(owner.scenes.size, owner.expectedSceneIdentities.size,
            owner.responsiveHeaps.size, viewportSourceCount)
        var referenceHeap by remember(owner, widthPx, heightPx, density.density, density.fontScale, sequence) {
            mutableStateOf<ResponsiveHeapRequirements?>(null)
        }
        LaunchedEffect(owner, responsiveHeap, sequence, widthPx, heightPx, density.density, density.fontScale) {
            if (sequence == null) referenceHeap = null
            else if (responsiveHeap != null && (referenceHeap == null || referenceHeap?.sequenceIdentity != responsiveHeap.sequenceIdentity)) {
                referenceHeap = responsiveHeap
            }
        }
        // Keep the reference footprint for the whole sequence. Ordinary playback
        // and viewport gestures do not create a new pane split.
        var referenceScene by remember(owner, widthPx, heightPx, density.density, density.fontScale, sequence) {
            mutableStateOf<VisualizerSceneRequirements?>(null)
        }
        LaunchedEffect(owner, scene, sequence, widthPx, heightPx, density.density, density.fontScale) {
            referenceScene = visualizerSceneReference(referenceScene, scene, sequence != null)
        }
        val outcome = remember(owner, widthPx, heightPx, gapPx, visualWeight, requirements?.sequence,
            requirements?.horizontalPaddingPx, requirements?.verticalPaddingPx, requirements?.stepsCard, requirements?.sequenceGroups, referenceScene, referenceHeap,
            scene != null, visualizerSceneAllocationKey(scene), responsiveHeap, expectedIdentity, hasInvalidSceneEnvelope, ambiguousScenes, density, measurer, measurementCache, measurementRevision) {
            val reference = referenceScene
            val heap = referenceHeap
            val useHeap = heap != null && scene == null
            val stale = hasInvalidSceneEnvelope || ambiguousScenes || (requirements != null && requirements.sequence == null) ||
                visualizerPendingIdentityIncompatible(expectedIdentity, reference, heap, useHeap, scene != null) ||
                (scene != null && reference != null && scene.sequenceIdentity != reference.sequenceIdentity) ||
                (responsiveHeap != null && heap != null && responsiveHeap.sequenceIdentity != heap.sequenceIdentity)
            val measure: (String, TextStyle, Int) -> Int = { text, style, width ->
                measurementCache.textHeight(measurer, text, style, width)
            }
            resolveVisualizerAllocation(requirements, (useHeap || reference != null) && visualWeight.isFinite() && visualWeight > 0f,
                stale, (widthPx - gapPx).coerceAtLeast(0), heightPx, measure) { measured ->
                val preferred = ((widthPx - gapPx).coerceAtLeast(0) / (visualWeight + 1f)).toInt()
                if (useHeap && heap != null && requirements != null)
                    allocateResponsiveHeapRow(widthPx, heightPx, gapPx, preferred, heap, density.density, requirements, measurementCache, measured)
                else if (reference != null && requirements != null)
                    allocateVisualizerHorizontalPanes(widthPx, heightPx, gapPx, preferred, reference, requirements, measurementCache, measured)
                else null
            }
        }
        val allocation = when (outcome) {
            is VisualizerAllocationOutcome.Valid -> outcome.allocation
            else -> null
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
            val sceneModifier = if (allocation == null) Modifier.weight(visualWeight)
                else Modifier.width(with(density) { allocation.visualWidthPx.toDp() })
            Box(sceneModifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalVisualizerSceneRequirements provides owner) { visualContent() }
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight().let { base ->
                    if (detailsScrollable && allocation == null) base.verticalScroll(rememberScrollState()) else base
                },
                verticalArrangement = Arrangement.spacedBy(detailsSpacing)
            ) {
                CompositionLocalProvider(LocalVisualizerRequirements provides owner) { detailsContent() }
            }
        }
    }
}

@Composable
private fun AdaptiveVisualizerColumn(
    modifier: Modifier,
    scenarioKey: Any?,
    visualWeight: Float,
    gap: androidx.compose.ui.unit.Dp,
    detailsSpacing: androidx.compose.ui.unit.Dp,
    detailsScrollable: Boolean,
    trimSceneSurplus: Boolean,
    visualContent: @Composable () -> Unit,
    detailsContent: @Composable () -> Unit
) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val widthPx = with(density) { maxWidth.roundToPx() }
        val heightPx = with(density) { maxHeight.roundToPx() }
        val gapPx = with(density) { gap.roundToPx() }
        val scope = VisualizerAllocationScope(scenarioKey, widthPx, heightPx, gapPx, visualWeight,
            detailsSpacing.value, detailsScrollable, density.density, density.fontScale)
        val owner = remember(scope) {
            VisualizerRequirementsOwner(scenarioKey != null)
        }
        var previousDetails by remember(owner, widthPx, heightPx, density.density, density.fontScale) {
            mutableStateOf<VisualizerDetailsRequirements?>(null)
        }
        val requirements = visualizerRetainedDetails(owner.details, previousDetails, owner.hasStableScenario)
        SideEffect {
            val current = owner.details
            if (current != null) previousDetails = current.takeIf { it.sequence != null }
        }
        val hasInvalidSceneEnvelope = owner.invalidSceneEnvelopes.isNotEmpty()
        val sequence = requirements?.sequence
        val scene = owner.scenes.values.singleOrNull()
        val expectedIdentity = owner.expectedSceneIdentities.values.singleOrNull()
        val responsiveHeap = owner.responsiveHeaps.values.singleOrNull()
        val ambiguousScenes = visualizerAmbiguousSceneSources(owner.scenes.size, owner.expectedSceneIdentities.size,
            owner.responsiveHeaps.size, owner.viewportMeasurements.size)
        var referenceHeap by remember(owner, widthPx, heightPx, density.density, density.fontScale, sequence) {
            mutableStateOf<ResponsiveHeapRequirements?>(null)
        }
        LaunchedEffect(owner, responsiveHeap, sequence, widthPx, heightPx, density.density, density.fontScale) {
            if (sequence == null) referenceHeap = null
            else if (responsiveHeap != null && (referenceHeap == null || referenceHeap?.sequenceIdentity != responsiveHeap.sequenceIdentity)) {
                referenceHeap = responsiveHeap
            }
        }
        var referenceScene by remember(owner, widthPx, heightPx, density.density, density.fontScale, sequence) {
            mutableStateOf<VisualizerSceneRequirements?>(null)
        }
        LaunchedEffect(owner, scene, sequence, widthPx, heightPx, density.density, density.fontScale) {
            referenceScene = visualizerSceneReference(referenceScene, scene, sequence != null)
        }
        val outcome = remember(owner, widthPx, heightPx, gapPx, visualWeight, requirements?.sequence,
            requirements?.horizontalPaddingPx, requirements?.verticalPaddingPx, requirements?.stepsCard, requirements?.sequenceGroups, referenceScene, referenceHeap,
            scene, responsiveHeap, expectedIdentity, hasInvalidSceneEnvelope, ambiguousScenes, density, measurer, trimSceneSurplus) {
            val reference = referenceScene
            val heap = referenceHeap
            val useHeap = heap != null && scene == null
            val stale = hasInvalidSceneEnvelope || ambiguousScenes || (requirements != null && requirements.sequence == null) ||
                visualizerPendingIdentityIncompatible(expectedIdentity, reference, heap, useHeap, scene != null) ||
                (scene != null && reference != null && scene.sequenceIdentity != reference.sequenceIdentity) ||
                (responsiveHeap != null && heap != null && responsiveHeap.sequenceIdentity != heap.sequenceIdentity)
            val measure: (String, TextStyle, Int) -> Int = { text, style, width ->
                measurer.visualizerTextHeight(text, style, width)
            }
            resolveVisualizerAllocation(requirements, (useHeap || reference != null) && visualWeight.isFinite() && visualWeight > 0f,
                stale, widthPx, (heightPx - gapPx).coerceAtLeast(0), measure) { measured ->
                val available = (heightPx - gapPx).coerceAtLeast(0)
                val originalPreferred = (available / (visualWeight + 1f)).toInt()
                val preferred = if (trimSceneSurplus && reference != null && !useHeap)
                    preferredDetailsWithoutSceneSurplus(available, originalPreferred, reference) else originalPreferred
                if (useHeap && heap != null && requirements != null)
                    allocateResponsiveHeapColumn(widthPx, heightPx, gapPx, preferred, heap, density.density, requirements, measured)
                else if (reference != null && requirements != null)
                    allocateVisualizerVerticalPanes(widthPx, heightPx, gapPx, preferred, reference, requirements, measured)
                else null
            }
        }
        val allocation = when (outcome) {
            is VisualizerAllocationOutcome.Valid -> outcome.allocation
            else -> null
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
            val sceneModifier = if (allocation == null) Modifier.weight(visualWeight)
                else Modifier.height(with(density) { allocation.visualHeightPx.toDp() })
            Box(sceneModifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalVisualizerSceneRequirements provides owner) { visualContent() }
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().let { base ->
                    if (detailsScrollable && allocation == null) base.verticalScroll(rememberScrollState()) else base
                },
                verticalArrangement = Arrangement.spacedBy(detailsSpacing)
            ) {
                CompositionLocalProvider(LocalVisualizerRequirements provides owner) { detailsContent() }
            }
        }
    }
}

/** Reserves the measured tallest status in a known scenario to avoid step-driven pane jumps. */
@Composable
private fun VisualizerStatusText(status: String, color: Color, sequence: List<String>?, compactTreeHeader: Boolean = false) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val style = LocalTextStyle.current.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold,
            lineHeight = if (compactTreeHeader) 15.sp else androidx.compose.ui.unit.TextUnit.Unspecified))
        val width = with(density) { maxWidth.roundToPx() }
        val extraStatus = if (sequence?.contains(status) == true) null else status
        val envelope = remember(sequence, extraStatus, style, width, density, measurer) {
            val variants = ((sequence ?: emptyList()) + listOfNotNull(extraStatus)).map { VisualizerEssentialText(it, style) }
            measureVisualizerStatusEnvelope(width, variants) { text, textStyle, available ->
                measurer.measure(text, textStyle, constraints = Constraints(maxWidth = available)).size.height
            }
        }
        Text(
            text = status, style = style.copy(color = color),
            modifier = if (envelope == null) Modifier else Modifier.heightIn(min = with(density) { envelope.toDp() })
        )
    }
}

/**
 * Escala el contenido gráfico para que SIEMPRE quepa en el panel disponible
 * de forma proporcional (sin recortes ni solapes) y lo centra.
 */
@Composable
internal fun FitToPane(
    modifier: Modifier = Modifier,
    maxScale: Float = 1.25f,
    fitMaxScale: Float = maxScale,
    fitFillFraction: Float = 1.0f,
    unboundedWidth: Boolean = false,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier.clipToBounds()) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val childConstraints = Constraints(
            minWidth = 0,
            maxWidth = w,
            minHeight = 0,
            maxHeight = Constraints.Infinity
        ).let { base ->
            // Only for content WITHOUT scroll containers or weights: measure at natural width
            // so that horizontal overflow is scaled down instead of being squeezed or cut.
            if (unboundedWidth) base.copy(maxWidth = Constraints.Infinity) else base
        }
        val placeable = measurables.firstOrNull()?.measure(childConstraints)
        val pWidth = placeable?.width ?: 0
        val pHeight = placeable?.height ?: 0
        val scaleX = if (pWidth > 0) (w.toFloat() * fitFillFraction) / pWidth else 1f
        val scaleY = if (pHeight > 0) (h.toFloat() * fitFillFraction) / pHeight else 1f
        val s = minOf(scaleX, scaleY, fitMaxScale)
        layout(w, h) {
            if (placeable != null && placeable.width > 0 && placeable.height > 0) {
                placeable.placeWithLayer((w - placeable.width) / 2, (h - placeable.height) / 2) {
                    this.scaleX = s
                    this.scaleY = s
                }
            }
        }
    }
}

/**
 * Modal compartido universal para las vistas ampliadas de visualizadores.
 * Proporciona el marco modal, la cabecera, la distribución responsiva (Landscape/Portrait)
 * y la barra inferior de controles de reproducción.
 */
@Composable
internal fun VisualizerModal(
    title: String,
    statusText: String,
    isCompleted: Boolean,
    stepIndex: Int,
    stepCount: Int,
    isPlaying: Boolean,
    onReset: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayback: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    layoutMode: VisualizerLayoutMode = VisualizerLayoutMode.SPLIT_VIEW,
    fullWidthVisualWeight: Float? = null,
    fitUnboundedWidth: Boolean = false,
    fitMaxScale: Float = 1.25f,
    fitFillFraction: Float = 1.0f,
    detailsScrollable: Boolean = true,
    statusColor: Color = if (isCompleted) VisualizerGreenAccent else VisualizerBlueAccent,
    topContent: (@Composable () -> Unit)? = null,
    statusSequence: List<String>? = null,
    allocationScenarioKey: Any? = null,
    trimStackedSceneSurplus: Boolean = false,
    structuredDetails: VisualizerStructuredDetails? = null,
    compactGraphChrome: Boolean = false,
    landscapeBody: (@Composable (Modifier, androidx.compose.ui.unit.Dp, Float, @Composable () -> Unit, @Composable () -> Unit, @Composable () -> Unit) -> Unit)? = null,
    portraitBody: (@Composable (Modifier, @Composable () -> Unit, @Composable () -> Unit) -> Unit)? = null,
    visualContent: @Composable () -> Unit,
    detailsContent: @Composable () -> Unit
) {
    val localClose = LocalVisualizerClose.current
    val combinedClose = {
        onClose()
        localClose()
    }

    val content: @Composable () -> Unit = {
        LandscapeOrientationEffect(enabled = true)
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight
            val isShortLandscape = isLandscape && maxHeight < 360.dp
            val isWideWindow = maxWidth > 900.dp
            val compactTreeHeader = portraitBody != null && isLandscape && LocalDensity.current.fontScale > 1f
            // Only explicitly opted-in graph cards recover decorative vertical space at large text.
            // Keep the existing tree path and every other caller unchanged.
            val compactGraphSpacing = compactGraphChrome && isShortLandscape && LocalDensity.current.fontScale > 1f
            val tightVerticalChrome = compactTreeHeader || compactGraphSpacing

            val verticalPadding = if (tightVerticalChrome) 0.dp else if (isShortLandscape) 4.dp else 8.dp
            val horizontalPadding = if (compactTreeHeader) 4.dp else if (isShortLandscape) 12.dp else 14.dp
            val headerSpacing = if (tightVerticalChrome) 0.dp else if (isShortLandscape) 2.dp else 4.dp
            val spacerHeight = if (tightVerticalChrome) 0.dp else if (isShortLandscape) 2.dp else 4.dp

            Surface(
                color = VisualizerDarkCardBgColor,
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = horizontalPadding, vertical = verticalPadding),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // REGION A: Top Bar & Scenarios Header Row
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(headerSpacing)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(if (tightVerticalChrome) 0.dp else 2.dp)
                            ) {
                                Text(
                                    text = title.uppercase(),
                                    color = VisualizerOrangeAccent,
                                    fontSize = 12.sp,
                                    lineHeight = if (compactTreeHeader) 15.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                                    fontWeight = FontWeight.Bold
                                )
                                VisualizerStatusText(statusText, statusColor, statusSequence, compactTreeHeader)
                            }
                            ArrayWindowButton(text = "Close", icon = "✕", onClick = combinedClose)
                        }

                        // Region A Scenario Selector Tabs (if provided)
                        if (!(isLandscape && layoutMode == VisualizerLayoutMode.FULL_WIDTH && landscapeBody != null)) {
                            topContent?.invoke()
                        }
                    }

                    Spacer(modifier = Modifier.height(spacerHeight))

                    // REGION B & C: Central Area
                    if (isLandscape) {
                        when (layoutMode) {
                            VisualizerLayoutMode.SPLIT_VIEW -> {
                                AdaptiveVisualizerRow(
                                    modifier = Modifier.weight(1f).fillMaxWidth(), scenarioKey = allocationScenarioKey,
                                    visualWeight = if (isWideWindow) 2.0f else 1.3f,
                                    gap = 16.dp, detailsSpacing = if (isShortLandscape) 4.dp else 8.dp,
                                    detailsScrollable = detailsScrollable, visualContent = visualContent, detailsContent = detailsContent
                                )
                            }
                            VisualizerLayoutMode.FULL_WIDTH -> {
                                val visualWeight = fullWidthVisualWeight ?: if (isWideWindow) 2.2f else 1.6f
                                if (landscapeBody != null) {
                                    landscapeBody(Modifier.weight(1f).fillMaxWidth(), headerSpacing, visualWeight, topContent ?: {}, visualContent, detailsContent)
                                } else if (structuredDetails != null) {
                                    StructuredVisualizerRow(Modifier.weight(1f).fillMaxWidth(), visualWeight, 12.dp,
                                        structuredDetails, visualContent, detailsScrollable)
                                } else {
                                    AdaptiveVisualizerRow(
                                        modifier = Modifier.weight(1f).fillMaxWidth(), scenarioKey = allocationScenarioKey,
                                        visualWeight = visualWeight, gap = 12.dp,
                                        detailsSpacing = if (isShortLandscape) 4.dp else 6.dp,
                                        detailsScrollable = detailsScrollable, visualContent = visualContent, detailsContent = detailsContent
                                    )
                                }
                            }
                            VisualizerLayoutMode.STACKED -> {
                                if (structuredDetails != null) {
                                    StructuredVisualizerColumn(Modifier.weight(1f).fillMaxWidth(), 1.8f,
                                        if (isShortLandscape) 4.dp else 6.dp, structuredDetails, visualContent, detailsScrollable)
                                } else {
                                    AdaptiveVisualizerColumn(
                                        modifier = Modifier.weight(1f).fillMaxWidth(), scenarioKey = allocationScenarioKey,
                                        visualWeight = 1.8f, gap = if (isShortLandscape) 4.dp else 6.dp,
                                        detailsSpacing = if (isShortLandscape) 4.dp else 6.dp,
                                        detailsScrollable = detailsScrollable, trimSceneSurplus = trimStackedSceneSurplus,
                                        visualContent = visualContent, detailsContent = detailsContent
                                    )
                                }
                            }
                        }
                    } else {
                        // Portrait Layout
                        if (portraitBody != null) {
                            portraitBody(Modifier.weight(1f).fillMaxWidth(), visualContent, detailsContent)
                        } else if (structuredDetails != null) {
                            StructuredVisualizerColumn(Modifier.weight(1f).fillMaxWidth(), 1.4f, 8.dp,
                                structuredDetails, visualContent, detailsScrollable)
                        } else {
                            AdaptiveVisualizerColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(), scenarioKey = allocationScenarioKey,
                                visualWeight = 1.4f, gap = 8.dp, detailsSpacing = 8.dp,
                                detailsScrollable = detailsScrollable, trimSceneSurplus = trimStackedSceneSurplus,
                                visualContent = visualContent, detailsContent = detailsContent
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(spacerHeight))

                    // REGION C: Bottom Playback Controls Row
                    VisualizerPlaybackBar(
                        isPlaying = isPlaying,
                        isCompleted = isCompleted,
                        canGoPrevious = stepIndex > 0,
                        onReset = onReset,
                        onPrevious = onPrevious,
                        onPlayPause = onTogglePlayback,
                        onNext = onNext
                    )
                }
            }
        }
    }

    Dialog(
        onDismissRequest = combinedClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        content()
    }
}
