package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val OrangeAccent = Color(0xFFFBBF24)
private val GreenAccent = Color(0xFF4ADE80)
private val TextSecondary = Color(0xFFB8C3D1)
private const val DETAILS_BUTTON_MIN_HEIGHT_DP = 48f
internal const val TRADEOFF_PLAYBACK_DELAY_MILLIS = 3000L

@Composable
internal fun DivideConquerTradeoffsVisualizationCard(
    title: String = "Partition Split Balance"
) {
    var selectedTree by rememberSaveable { mutableStateOf(TradeoffTreeSelection.BALANCED) }
    val steps = remember { partitionSplitVisualizerSteps() }
    val sceneFrames = remember(steps) { DivideConquerTradeoffsSceneBuilder.build(steps) }
    val balancedPhases = remember(sceneFrames) { tradeoffPlaybackPhases(sceneFrames, TradeoffTreeSelection.BALANCED) }
    val unbalancedPhases = remember(sceneFrames) { tradeoffPlaybackPhases(sceneFrames, TradeoffTreeSelection.UNBALANCED) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }
    val balancedPlayback = rememberVisualizerPlaybackState(
        stepCount = balancedPhases.size,
        initialStep = 0,
        stepDelayMillis = TRADEOFF_PLAYBACK_DELAY_MILLIS,
        key = "partition_split_balanced"
    )
    val unbalancedPlayback = rememberVisualizerPlaybackState(
        stepCount = unbalancedPhases.size,
        initialStep = 0,
        stepDelayMillis = TRADEOFF_PLAYBACK_DELAY_MILLIS,
        key = "partition_split_unbalanced"
    )
    val phases = if (selectedTree == TradeoffTreeSelection.BALANCED) balancedPhases else unbalancedPhases
    val playback = if (selectedTree == TradeoffTreeSelection.BALANCED) balancedPlayback else unbalancedPlayback
    val phaseIndex = playback.safeStepIndex
    val phase = phases[phaseIndex]
    val step = steps[phase.semanticStepIndex]
    val frame = sceneFrames[phase.semanticStepIndex]
    val detailsScrollState = rememberScrollState()
    val detailsScope = rememberCoroutineScope()
    val returnDetailsToStart = { detailsScope.launch { detailsScrollState.animateScrollTo(0) } }

    if (!autoExpand) {
        ArrayWindowButton(text = "Open Partition Split Balance visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        VisualizerModal(
            title = title,
            statusText = "${phase.label.uppercase()} · N = ${step.inputN}",
            statusSequence = remember(phases, steps) {
                phases.map { item -> "${item.label.uppercase()} · N = ${steps[item.semanticStepIndex].inputN}" }
            },
            isCompleted = playback.isCompleted,
            stepIndex = phaseIndex,
            stepCount = phases.size,
            isPlaying = playback.isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            fullWidthVisualWeight = 1.5f,
            statusColor = OrangeAccent,
            detailsScrollable = false,
            onReset = {
                playback.reset()
                returnDetailsToStart()
            },
            onPrevious = { playback.previous(); returnDetailsToStart() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next(); returnDetailsToStart() },
            onClose = {
                balancedPlayback.reset()
                unbalancedPlayback.reset()
                isExpanded = false
            },
            visualContent = {
                TradeoffRecursionTree(
                    frame = frame,
                    phase = phase,
                    selection = selectedTree,
                    onSelectionChanged = { selection ->
                        selectedTree = selectTradeoffTree(
                            current = selectedTree,
                            next = selection,
                            balancedPlayback = balancedPlayback,
                            unbalancedPlayback = unbalancedPlayback
                        )
                        returnDetailsToStart()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            },
            detailsContent = {
                DivideConquerTradeoffsDetailsAndStepsContent(
                    step = step,
                    sequence = steps,
                    phase = phase,
                    phases = phases,
                    phaseIndex = phaseIndex,
                    totalPhases = phases.size,
                    detailsScrollState = detailsScrollState
                )
            }
        )
    }
}

@Composable
internal fun DivideConquerTradeoffsDetailsAndStepsContent(
    step: TradeoffsTraceStep,
    sequence: List<TradeoffsTraceStep>,
    phase: TradeoffPlaybackPhase,
    phases: List<TradeoffPlaybackPhase>,
    phaseIndex: Int,
    totalPhases: Int,
    detailsScrollState: androidx.compose.foundation.ScrollState
) {
    var showMetadata by rememberSaveable(step.scenario, phaseIndex) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val density = androidx.compose.ui.platform.LocalDensity.current
      val measurer = androidx.compose.ui.text.rememberTextMeasurer()
      val base = androidx.compose.material3.LocalTextStyle.current
      val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
      val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
      val width = with(density) { maxWidth.roundToPx() }
      val directLayout = remember(sequence, phases, totalPhases, width, maxHeight, density, base, measurer, direction, resolver) {
          if (width <= 0 || width == androidx.compose.ui.unit.Constraints.Infinity || phases.isEmpty() || phases.size != totalPhases ||
              phases.any { it.semanticStepIndex !in sequence.indices }) return@remember null
          val labelStyle = base.merge(androidx.compose.ui.text.TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
          val counterStyle = base.merge(androidx.compose.ui.text.TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
          val bodyStyle = base.merge(androidx.compose.ui.text.TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
          val headingStyle = base.merge(androidx.compose.ui.text.TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))
          val operationStyle = base.merge(androidx.compose.ui.text.TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp))
          val badgeStyle = base.merge(androidx.compose.ui.text.TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
          val metadataStyle = base.merge(androidx.compose.ui.text.TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
          val analysisStyle = base.merge(androidx.compose.ui.text.TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
          fun height(text: String, style: androidx.compose.ui.text.TextStyle, available: Int): Int? =
              measurer.visualizerTextHeight(text, style, available).takeIf { it >= 0 }
          val labelWidth = measurer.measure("Steps", labelStyle, softWrap = false).size.width
          val operationHeading = height("CURRENT OPERATION", headingStyle, width) ?: return@remember null
          val analysisHeading = height("ANALYSIS SCENARIO", headingStyle, width) ?: return@remember null
          val metadataHeading = height("Divide & Conquer Complexity", metadataStyle, width) ?: return@remember null
          var maxOperation = 0
          var maxAnalysis = 0
          phases.forEach { candidate ->
              val item = sequence[candidate.semanticStepIndex]
              val operation = height(tradeoffOperationText(candidate, item), operationStyle, width) ?: return@remember null
              val badge = height(item.badgeText, badgeStyle, width) ?: return@remember null
              val analysis = if (item.explanation == candidate.explanation) 0L else
                  (height(item.explanation, analysisStyle, width) ?: return@remember null).toLong() + with(density) { 8.dp.roundToPx() }
              val operationTotal = operationHeading.toLong() + operation
              val analysisTotal = analysisHeading.toLong() + badge + metadataHeading + analysis
              if (operationTotal > Int.MAX_VALUE || analysisTotal > Int.MAX_VALUE) return@remember null
              maxOperation = maxOf(maxOperation, operationTotal.toInt())
              maxAnalysis = maxOf(maxAnalysis, analysisTotal.toInt())
          }
          fun candidate(mode: DetailsDensity): TradeoffDirectLayout? {
              val metrics = stepsCardLayoutMetrics(mode)
              val cardWidth = width - with(density) { 2 * metrics.horizontalPadding.roundToPx() }
              if (cardWidth <= 0) return null
              val labelHeight = height("Steps", labelStyle, cardWidth) ?: return null
              val headerGap = with(density) { metrics.headerGap.roundToPx() }
              var maxSteps = 0
              phases.forEachIndexed { index, phase ->
                  val counter = "STEP ${index + 1} / $totalPhases"
                  val counterWidth = measurer.measure(counter, counterStyle, softWrap = false).size.width
                  val counterHeight = height(counter, counterStyle, cardWidth) ?: return null
                  val header = visualizerStepsHeaderHeight(cardWidth, labelWidth, counterWidth,
                      headerGap, labelHeight, counterHeight)
                  val explanation = height(phase.explanation, bodyStyle, cardWidth) ?: return null
                  val combined = header.toLong() + explanation
                  if (combined > Int.MAX_VALUE) return null
                  maxSteps = maxOf(maxSteps, combined.toInt())
              }
              val stepsHeight = maxSteps.toLong() + with(density) {
                  2L * metrics.verticalPadding.roundToPx() + metrics.sectionGap.roundToPx()
              }
              val operationHeight = maxOperation.toLong() + with(density) { 2.dp.roundToPx() }
              val totalGap = with(density) { 2L * 6.dp.roundToPx() }
              if (listOf(stepsHeight, operationHeight, totalGap).any { it > Int.MAX_VALUE }) return null
              return with(density) {
                  TradeoffDirectLayout(mode, TradeoffDirectEnvelope(
                      steps = stepsHeight.toInt().toDp().value,
                      operation = operationHeight.toInt().toDp().value,
                      analysis = maxAnalysis.toDp().value,
                      gaps = totalGap.toInt().toDp().value
                  ))
              }
          }
          tradeoffFirstFitting(DetailsDensity.entries.asSequence().mapNotNull(::candidate), maxHeight.value)
      }
      val direct = phases.getOrNull(phaseIndex) == phase && sequence.getOrNull(phase.semanticStepIndex) == step &&
          directLayout != null
      androidx.compose.runtime.LaunchedEffect(direct) { if (direct) showMetadata = false }
      if (direct && directLayout != null) {
        val directEnvelope = directLayout.envelope
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.fillMaxWidth().height(directEnvelope.steps.dp)) {
                StepsCard("Steps", phase.explanation, phaseIndex, totalPhases,
                    isCompleted = phase.kind == TradeoffPlaybackPhaseKind.COMPLETE, cardDensity = directLayout.cardDensity)
            }
            Column(Modifier.fillMaxWidth().height(directEnvelope.operation.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("CURRENT OPERATION", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(tradeoffOperationText(phase, step), color = OrangeAccent, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.fillMaxWidth()) {
                Text(tradeoffMetadataLines(step).first(), color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(step.badgeText, color = OrangeAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(tradeoffMetadataLines(step).last(), color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                if (step.explanation != phase.explanation) {
                    Spacer(Modifier.height(8.dp))
                    Text(step.explanation, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
        }
      } else Column(
        modifier = Modifier.fillMaxSize().verticalScroll(detailsScrollState),
        verticalArrangement = Arrangement.Top
      ) {
        val baseStyle = androidx.compose.material3.LocalTextStyle.current
        val operationHeaderStyle = baseStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold)
        val operationValueStyle = baseStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
        StepsCard(
            label = "Steps",
            explanation = phase.explanation,
            stepIndex = phaseIndex,
            totalSteps = totalPhases,
            isCompleted = phase.kind == TradeoffPlaybackPhaseKind.COMPLETE
        )
        Spacer(Modifier.height(6.dp))
        key(phaseIndex, "tradeoff-operation") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("CURRENT OPERATION", color = TextSecondary, style = operationHeaderStyle, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { showMetadata = true },
                        modifier = Modifier.heightIn(min = DETAILS_BUTTON_MIN_HEIGHT_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) { Text("Details", fontSize = 10.sp) }
                }
                Text(
                    tradeoffOperationText(phase, step),
                    modifier = Modifier.fillMaxWidth(),
                    color = OrangeAccent,
                    style = operationValueStyle
                )
            }
        }
      }
    if (showMetadata && !direct) {
        AlertDialog(
            onDismissRequest = { showMetadata = false },
            title = { Text("Analysis Details") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Text(tradeoffMetadataLines(step).first(), color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text(
                        step.badgeText,
                        color = OrangeAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(tradeoffMetadataLines(step).last(), color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(step.explanation, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showMetadata = false }) { Text("Close") } }
        )
    }
    }
}

internal data class TradeoffDirectEnvelope(val steps: Float, val operation: Float, val analysis: Float, val gaps: Float)

internal data class TradeoffDirectLayout(val cardDensity: DetailsDensity, val envelope: TradeoffDirectEnvelope)

internal fun tradeoffFirstFitting(candidates: Sequence<TradeoffDirectLayout>, available: Float): TradeoffDirectLayout? =
    candidates.firstOrNull { tradeoffDirectFits(available, it.envelope) }

internal fun tradeoffDirectFits(available: Float, envelope: TradeoffDirectEnvelope): Boolean =
    available.isFinite() && available >= 0f &&
        listOf(envelope.steps, envelope.operation, envelope.analysis).all { it.isFinite() && it > 0f } &&
        envelope.gaps.isFinite() && envelope.gaps >= 0f &&
        envelope.steps + envelope.operation + envelope.analysis + envelope.gaps <= available

internal fun tradeoffMetadataLines(step: TradeoffsTraceStep): List<String> =
    listOf("ANALYSIS SCENARIO", step.badgeText, "Divide & Conquer Complexity")

internal fun partitionSplitVisualizerSteps(): List<TradeoffsTraceStep> =
    DivideConquerTradeoffsTrace.stepsForScenario(TradeoffScenario.BALANCED_VS_UNBALANCED_SPLIT)

internal fun tradeoffOperationText(phase: TradeoffPlaybackPhase, step: TradeoffsTraceStep): String =
    "${phase.label}\n${if (phase.kind == TradeoffPlaybackPhaseKind.COMPLETE) step.badgeText else phase.operation}"
