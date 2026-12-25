package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertNull
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Density

class VisualizerEssentialAllocationTest {
    @Test fun onlyOptedInSceneReportsIgnoreViewportFitChanges() {
        val scene = VisualizerSceneRequirements(100, 120, 1f, false, "stage")
        assertTrue(visualizerSceneAllocationKey(scene) != visualizerSceneAllocationKey(scene.copy(automaticFitScale = .8f)))
        val stable = scene.copy(stableAllocationIdentity = true)
        assertEquals(visualizerSceneAllocationKey(stable), visualizerSceneAllocationKey(stable.copy(automaticFitScale = .8f)))
        assertTrue(visualizerSceneAllocationKey(stable) != visualizerSceneAllocationKey(stable.copy(sequenceIdentity = "other")))
    }
    @Test fun measurementOwnerScopeChangesWithConstraintsDensityAndScenario() {
        val scope = VisualizerAllocationScope("scenario", 600, 300, 8, 1f, 4f, false, 1f, 1f)
        assertTrue(scope != scope.copy(width = 601))
        assertTrue(scope != scope.copy(height = 301))
        assertTrue(scope != scope.copy(gap = 9))
        assertTrue(scope != scope.copy(density = 2f))
        assertTrue(scope != scope.copy(fontScale = 1.5f))
        assertTrue(scope != scope.copy(scenario = "other"))
        assertEquals(scope, scope.copy())
    }
    @Test fun allocationMeasurementCacheKeysAllInputsAndExpiresWithPass() {
        var calls = 0
        val measure: (String, TextStyle, Int) -> Int = { _, _, width -> calls++; width }
        val cached = allocationMeasurementCache(measure)
        val style = TextStyle()
        assertEquals(20, cached("a", style, 20))
        assertEquals(20, cached("a", style, 20))
        assertEquals(1, calls)
        cached("b", style, 20)
        cached("a", style, 21)
        cached("a", TextStyle(color = androidx.compose.ui.graphics.Color.Red), 20)
        assertEquals(4, calls)
        allocationMeasurementCache(measure)("a", style, 20)
        assertEquals(5, calls)
    }

    @Test fun allocationCacheReplaysOverflowAndInvalidResults() {
        var calls = 0
        val cached = allocationMeasurementCache { text, _, _ ->
            calls++
            if (text == "overflow") VISUALIZER_TEXT_WIDTH_OVERFLOW else -1
        }
        repeat(2) {
            assertEquals(VISUALIZER_TEXT_WIDTH_OVERFLOW, cached("overflow", TextStyle(), 10))
            assertEquals(-1, cached("invalid", TextStyle(), 10))
        }
        assertEquals(2, calls)
    }
    @Test fun cachedAllocationMatchesUncachedAndReusesRepeatedText() {
        val item = VisualizerEssentialText("same", TextStyle())
        val requirements = VisualizerDetailsRequirements(listOf(item), 0, 0, List(8) { listOf(item) })
        val scene = VisualizerSceneRequirements(20, 20, 1f, false)
        var cachedCalls = 0
        val outcome = resolveVisualizerAllocation(requirements, true, false, 90, 100,
            { _, _, _ -> cachedCalls++; 20 }) { measured ->
            allocateVisualizerHorizontalPanes(100, 100, 10, 30, scene, requirements, measured)
        }
        var plainCalls = 0
        val plain = allocateVisualizerHorizontalPanes(100, 100, 10, 30, scene, requirements) { _, _, _ -> plainCalls++; 20 }
        assertEquals(plain, (outcome as VisualizerAllocationOutcome.Valid<VisualizerHorizontalAllocation>).allocation)
        assertTrue(cachedCalls < plainCalls)
    }
    @Test fun sequenceCacheReusesEquivalentPassesAndInvalidatesContentAndWidth() {
        val item = VisualizerEssentialText("same", TextStyle())
        val requirements = VisualizerDetailsRequirements(listOf(item), 0, 0, List(4) { listOf(item) })
        val cache = VisualizerMeasurementCache()
        var calls = 0
        val measure: (String, TextStyle, Int) -> Int = { _, _, _ -> calls++; 20 }
        val first = cache.sequenceHeight(requirements, requirements.sequence!!, 100, measure)
        val afterFirst = calls
        assertEquals(first, cache.sequenceHeight(requirements, requirements.sequence!!, 100, measure))
        assertEquals(afterFirst, calls)
        cache.sequenceHeight(requirements, requirements.sequence!!, 101, measure)
        assertTrue(calls > afterFirst)
        val beforeContent = calls
        val changed = listOf(listOf(VisualizerEssentialText("changed", TextStyle())))
        cache.sequenceHeight(requirements.copy(sequence = changed), changed, 100, measure)
        assertTrue(calls > beforeContent)
        val beforeScenario = calls
        VisualizerMeasurementCache().sequenceHeight(requirements, requirements.sequence!!, 100, measure)
        assertTrue(calls > beforeScenario)
    }
    @Test fun crossPassSequenceReusePreservesAllocationAndDoesNotCacheInvalidMeasurements() {
        val item = VisualizerEssentialText("required", TextStyle())
        val requirements = VisualizerDetailsRequirements(listOf(item), 0, 0, List(3) { listOf(item) })
        val scene = VisualizerSceneRequirements(20, 20, 1f, false)
        val cache = VisualizerMeasurementCache()
        var calls = 0
        val measure: (String, TextStyle, Int) -> Int = { _, _, _ -> calls++; 20 }
        val first = allocateVisualizerHorizontalPanes(100, 100, 10, 30, scene, requirements, cache, measure)
        val afterFirst = calls
        val second = allocateVisualizerHorizontalPanes(100, 100, 10, 30, scene, requirements, cache, measure)
        assertEquals(first, second)
        assertEquals(afterFirst, calls)
        val broken = VisualizerMeasurementCache()
        var invalidCalls = 0
        val invalid: (String, TextStyle, Int) -> Int = { _, _, _ -> invalidCalls++; -1 }
        assertNull(allocateVisualizerHorizontalPanes(100, 100, 10, 30, scene, requirements, broken, invalid))
        val afterInvalid = invalidCalls
        assertNull(allocateVisualizerHorizontalPanes(100, 100, 10, 30, scene, requirements, broken, invalid))
        assertTrue(invalidCalls > afterInvalid)
    }
    @Test fun structuredCandidateWidthsRejectInvalidOrImpossiblePaneDimensions() {
        assertTrue(structuredCandidateWidths(100, 100, 40, 1).isEmpty())
        assertTrue(structuredCandidateWidths(100, 30, 40, 0).isEmpty())
        assertTrue(structuredCandidateWidths(100, 30, 40, 71).isEmpty())
        assertEquals(listOf(40, 20, 45, 70), structuredCandidateWidths(100, 30, 40, 20))
        assertEquals(listOf(20), structuredCandidateWidths(50, 30, 10, 20))
    }
    @Test fun stepsCardMetricsMatchMeasuredRowAndStackForEveryDensity() {
        val density = Density(1f)
        for (mode in DetailsDensity.entries) {
            val spec = stepsCardLayoutMetrics(mode)
            val horizontal = with(density) { 2 * spec.horizontalPadding.roundToPx() }
            val vertical = with(density) { 2 * spec.verticalPadding.roundToPx() }
            val section = with(density) { spec.sectionGap.roundToPx() }
            val gap = with(density) { spec.headerGap.roundToPx() }
            val items = listOf("label", "counter", "explanation").map { VisualizerEssentialText(it, TextStyle()) }
            val metrics = VisualizerStepsCardMetrics(20, mapOf("counter" to 30), gap, section)
            val requirements = VisualizerDetailsRequirements(items, horizontal, vertical, stepsCard = metrics)
            val measure: (String, TextStyle, Int) -> Int = { text, _, _ -> when (text) {
                "label" -> 10
                "counter" -> 20
                else -> 30
            } }
            assertEquals(20 + 30 + section + vertical, measureVisualizerDetails(requirements, horizontal + 100, measure), "$mode row")
            assertEquals(10 + 20 + 30 + section + vertical, measureVisualizerDetails(requirements, horizontal + 40, measure), "$mode stack")
            assertNull(measureVisualizerDetails(requirements, horizontal, measure), "$mode zero content width")
        }
    }
    @Test fun textWidthOverflowRejectsNarrowCandidatesButAllowsAWiderFit() {
        val text = listOf(VisualizerEssentialText("required", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 0, 0, listOf(text))
        val scene = VisualizerSceneRequirements(20, 20, 1f, false)
        val measure: (String, TextStyle, Int) -> Int = { _, _, width ->
            if (width < 40) VISUALIZER_TEXT_WIDTH_OVERFLOW else 20
        }
        val outcome = resolveVisualizerAllocation(requirements, true, false, 90, 100, measure) { measured ->
            allocateVisualizerHorizontalPanes(100, 100, 10, 1, scene, requirements, measured)
        }
        assertTrue(outcome is VisualizerAllocationOutcome.Valid)
        assertEquals(40, (outcome as VisualizerAllocationOutcome.Valid<VisualizerHorizontalAllocation>).allocation.detailsWidthPx)

        val noCandidate = resolveVisualizerAllocation(requirements, true, false, 90, 100,
            { _, _, _ -> VISUALIZER_TEXT_WIDTH_OVERFLOW }) { measured ->
            allocateVisualizerHorizontalPanes(100, 100, 10, 1, scene, requirements, measured)
        }
        assertEquals(VisualizerAllocationOutcome.NoValidCandidate, noCandidate)
        val invalid = resolveVisualizerAllocation(requirements, true, false, 90, 100,
            { _, _, width -> if (width < 40) -1 else 20 }) { measured ->
            allocateVisualizerHorizontalPanes(100, 100, 10, 1, scene, requirements, measured)
        }
        assertEquals(VisualizerAllocationOutcome.MissingOrInvalidMeasurement, invalid)
        assertEquals(VISUALIZER_TEXT_WIDTH_OVERFLOW, visualizerMeasuredTextHeight(10, true, false))
        assertEquals(-1, visualizerMeasuredTextHeight(10, false, true))
        assertEquals(10, visualizerMeasuredTextHeight(10, false, false))
    }

    @Test fun heapCandidateSearchRecoversFromTextWidthOverflow() {
        val text = listOf(VisualizerEssentialText("required", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 0, 0, listOf(text))
        val heap = ResponsiveHeapRequirements(5 to 5, 0.1f, "scenario")
        val allocation = allocateResponsiveHeapRow(600, 300, 10, 1, heap, 1f, requirements) { _, _, width ->
            if (width < 40) VISUALIZER_TEXT_WIDTH_OVERFLOW else 20
        }
        assertEquals(40, allocation?.detailsWidthPx)
    }

    @Test fun stackedAllocationDoesNotAcceptHorizontallyOverflowingText() {
        val text = listOf(VisualizerEssentialText("required", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 0, 0, listOf(text))
        val scene = VisualizerSceneRequirements(20, 20, 1f, false)
        val outcome = resolveVisualizerAllocation(requirements, true, false, 50, 90,
            { _, _, _ -> VISUALIZER_TEXT_WIDTH_OVERFLOW }) { measured ->
            allocateVisualizerVerticalPanes(50, 100, 10, 30, scene, requirements, measured)
        }
        assertEquals(VisualizerAllocationOutcome.NoValidCandidate, outcome)
    }
    @Test fun searchAndSortScenarioStatusesReserveTheirTallestStep() {
        val scenarios = listOf(
            SearchSortSceneBuilder.buildLinearSearchFrames(LinearSearchTrace.steps, LinearSearchTrace.values, LinearSearchTrace.target),
            SearchSortSceneBuilder.buildBinarySearchFrames(BinarySearchTrace.steps, BinarySearchTrace.values, BinarySearchTrace.target),
            SearchSortSceneBuilder.buildBubbleSortFrames(BubbleSortTrace.steps),
            SearchSortSceneBuilder.buildSelectionSortFrames(SelectionSortTrace.steps),
            SearchSortSceneBuilder.buildInsertionSortFrames(InsertionSortTrace.steps)
        )
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 10
        }
        scenarios.forEach { frames ->
            val statuses = frames.map { VisualizerEssentialText(it.meta.statusText, TextStyle()) }
            listOf(5, 13).forEach { width ->
                val envelope = measureVisualizerStatusEnvelope(width, statuses, measure)
                assertEquals(statuses.maxOf { measure(it.text, it.style, width) }, envelope)
            }
        }
    }

    @Test fun mergePlaybackStatusEnvelopeUsesTheCompleteTrace() {
        val trace = MergeSortFullTrace.stepsForFullSort()
        val statuses = trace.map(MergeSortFullSceneBuilder::statusText)
        val text = statuses.map { VisualizerEssentialText(it, TextStyle()) }
        val envelope = measureVisualizerStatusEnvelope(12, text) { value, _, width ->
            ((value.length + width - 1) / width) * 10
        }
        assertEquals(statuses.maxOf { ((it.length + 11) / 12) * 10 }, envelope)
    }

    @Test fun greedyScenarioStatusesAreMeasuredAcrossEachExistingTrace() {
        val statuses = listOf(
            GreedyFundamentalsTrace.createTrace().map(::greedyFundamentalsStatusText),
            GreedyCoinChangeTrace.createTrace().map(::greedyCoinChangeStatusText),
            ActivitySelectionTrace.createTrace().map(::activitySelectionStatusText),
            FractionalKnapsackTrace.createTrace().map(::fractionalKnapsackStatusText),
            GreedyCounterexamplesTrace.createTrace().map(::greedyCounterexampleStatusText)
        )
        statuses.forEach { scenario ->
            val entries = scenario.map { VisualizerEssentialText(it, TextStyle()) }
            val envelope = measureVisualizerStatusEnvelope(12, entries) { value, _, width ->
                ((value.length + width - 1) / width) * 10
            }
            assertEquals(scenario.maxOf { ((it.length + 11) / 12) * 10 }, envelope)
        }
    }
    @Test fun sequenceCanvasRejectsMissingOrMismatchedFrames() {
        val sequence = listOf("first", "second")
        assertTrue(visualizerSequenceFrameIsCurrent(sequence, 1, "second"))
        assertFalse(visualizerSequenceFrameIsCurrent(sequence, 1, "first"))
        assertFalse(visualizerSequenceFrameIsCurrent(sequence, 2, "second"))
        assertFalse(visualizerSequenceFrameIsCurrent(emptyList<String>(), 0, "first"))
    }
    @Test fun stepsCardMeasurementMatchesItsHeaderRowAndStackBoundaries() {
        val style = TextStyle()
        val items = listOf(VisualizerEssentialText("label", style), VisualizerEssentialText("counter", style),
            VisualizerEssentialText("explanation", style), VisualizerEssentialText("footer", style))
        val requirements = VisualizerDetailsRequirements(items, 0, 0, listOf(items),
            VisualizerStepsCardMetrics(40, mapOf("counter" to 30), 8, 4))
        val measure: (String, TextStyle, Int) -> Int = { text, _, _ -> when (text) {
            "label" -> 10; "counter" -> 12; "explanation" -> 20; else -> 8
        } }
        assertEquals(48, measureVisualizerDetails(requirements, 78, measure))
        assertEquals(58, measureVisualizerDetails(requirements, 77, measure))
        assertNull(measureVisualizerDetails(requirements.copy(stepsCard = requirements.stepsCard!!.copy(counterWidthsPx = emptyMap())), 78, measure))
    }

    @Test fun stepsCardAllocationExpandsUntilTheActualHeaderFitsOnOneRow() {
        val style = TextStyle()
        val items = listOf("label", "counter", "explanation").map { VisualizerEssentialText(it, style) }
        val requirements = VisualizerDetailsRequirements(items, 0, 0, listOf(items),
            VisualizerStepsCardMetrics(40, mapOf("counter" to 30), 8, 4))
        val scene = VisualizerSceneRequirements(100, 40, 1f, false)
        val allocation = allocateVisualizerHorizontalPanes(240, 40, 10, 60, scene, requirements) { text, _, _ ->
            when (text) { "label" -> 10; "counter" -> 12; else -> 20 }
        }
        assertEquals(78, allocation?.detailsWidthPx)
        assertEquals(36, allocation?.requiredDetailsHeightPx)
    }

    @Test fun stepsCardMeasurementKeepsDecisionPrefixAtOuterWidth() {
        val style = TextStyle()
        val items = listOf("decision", "badge", "complexity", "label", "counter", "explanation")
            .map { VisualizerEssentialText(it, style) }
        val requirements = VisualizerDetailsRequirements(items, 0, 0, listOf(items),
            VisualizerStepsCardMetrics(40, mapOf("counter" to 30), 8, 4,
                prefixCount = 3, prefixSpacingPx = 14, cardHorizontalPaddingPx = 24, cardVerticalPaddingPx = 24))
        val widths = mutableListOf<Pair<String, Int>>()
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            widths.add(text to width)
            when (text) { "label" -> 10; "counter" -> 12; "explanation" -> 20; else -> 10 }
        }
        assertEquals(104, measureVisualizerDetails(requirements, 102, measure))
        assertTrue(widths.contains("decision" to 102))
        assertTrue(widths.contains("explanation" to 78))
        assertEquals(114, measureVisualizerDetails(requirements, 101, measure))
    }

    @Test fun candidateSearchIncludesNestedCardPaddingInMinimumDetailsWidth() {
        val items = listOf("decision", "badge", "complexity", "label", "counter", "explanation")
            .map { VisualizerEssentialText(it, TextStyle()) }
        val metrics = VisualizerStepsCardMetrics(0, mapOf("counter" to 0), 0, 0,
            prefixCount = 3, prefixSpacingPx = 14, cardHorizontalPaddingPx = 24, cardVerticalPaddingPx = 24)
        val requirements = VisualizerDetailsRequirements(items, 0, 0, listOf(items), metrics)
        val scene = VisualizerSceneRequirements(20, 20, 1f, false)
        val allocation = allocateVisualizerHorizontalPanes(100, 100, 10, 1, scene, requirements) { _, _, _ -> 1 }
        assertEquals(25, visualizerMinimumDetailsWidth(requirements))
        assertEquals(25, allocation?.detailsWidthPx)
        assertTrue(allocation!!.requiredDetailsHeightPx <= 100)
        val heap = ResponsiveHeapRequirements(5 to 5, 0.1f, "scenario")
        val heapAllocation = allocateResponsiveHeapRow(600, 300, 10, 1, heap, 1f, requirements) { _, _, _ -> 1 }
        assertEquals(25, heapAllocation?.detailsWidthPx)
        assertNull(visualizerMinimumDetailsWidth(requirements.copy(horizontalPaddingPx = Int.MAX_VALUE)))
        assertNull(visualizerMinimumDetailsWidth(requirements.copy(stepsCard = metrics.copy(cardHorizontalPaddingPx = -1))))
    }
    @Test fun essentialSplitReservesBothTextsWhenEqualHalvesWouldScroll() {
        assertEquals(1f to 1f, visualizerEssentialSplitWeights(100, 40, 45))
        val (first, second) = visualizerEssentialSplitWeights(100, 75, 20)
        assertTrue(first / (first + second) * 100 >= 75)
        assertTrue(second / (first + second) * 100 >= 20)
        assertEquals(1f to 1f, visualizerEssentialSplitWeights(90, 75, 20))
    }

    @Test fun circularSequenceKeepsReportedCanvasDimensionsForEveryScenario() {
        CircularLinkedListTrace.scenarios.forEach { scenario ->
            val steps = CircularLinkedListTrace.steps(scenario)
            val slots = CircularLinkedListSceneLayout.slots(scenario, steps)
            val scenes = CircularLinkedListSceneBuilder.build(steps)
            val sizes = scenes.map { CircularLinkedListSceneLayout.calculate(it, slots).let { layout -> layout.width to layout.height } }
            assertEquals(1, sizes.distinct().size, scenario)
        }
    }

    @Test fun stackSequencesSatisfySceneReportingGuard() {
        StackDemonstration.entries.forEach { demonstration ->
            val steps = StackTrace.stepsFor(demonstration)
            val scenes = StackSceneBuilder.buildScenes(steps)
            assertEquals(steps.size, scenes.size)
            scenes.forEachIndexed { index, scene ->
                assertEquals(index, scene.stepIndex)
                assertEquals(steps.first().representation, steps[index].representation)
            }
        }
    }
    @Test fun requiredMissingEnvelopeCannotReuseAnOlderSceneReference() {
        val actual = IntSize(120, 80)
        assertTrue(visualizerInvalidSceneEnvelope(true, null, actual))
        assertTrue(visualizerInvalidSceneEnvelope(true, null, null))
        assertTrue(visualizerInvalidSceneEnvelope(true, IntSize(130, 80), actual))
        assertFalse(visualizerInvalidSceneEnvelope(true, actual, actual))
        assertFalse(visualizerInvalidSceneEnvelope(true, actual, null))
        assertFalse(visualizerInvalidSceneEnvelope(false, null, actual))
        val text = listOf(VisualizerEssentialText("operation", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 0, 0, listOf(text))
        val previous = VisualizerSceneRequirements(120, 80, 1f, false, "scenario")
        val retained = visualizerSceneReference(previous, null, true)
        assertEquals(previous, retained)
        val outcome = resolveVisualizerAllocation(requirements, retained != null,
            visualizerInvalidSceneEnvelope(true, null, actual), 200, 80, { _, _, _ -> 20 }) { measured ->
            allocateVisualizerHorizontalPanes(300, 80, 10, 100, retained!!, requirements, measured)
        }
        assertEquals(VisualizerAllocationOutcome.StaleOrIncompatibleReport, outcome)
    }

    @Test fun retainedSceneReferenceRequiresCompatiblePendingIdentity() {
        val reference = VisualizerSceneRequirements(120, 80, 1f, false, "scenario-a")
        val compatible = VisualizerExpectedSceneIdentity("scenario-a")
        val changedScenario = VisualizerExpectedSceneIdentity("scenario-b")
        assertFalse(visualizerSceneIdentityIncompatible(compatible, reference))
        assertTrue(visualizerSceneIdentityIncompatible(changedScenario, reference))
        assertFalse(visualizerSceneIdentityIncompatible(null, reference))
        assertFalse(visualizerSceneIdentityIncompatible(changedScenario, null))
        val text = listOf(VisualizerEssentialText("operation", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 0, 0, listOf(text))
        val retained = visualizerSceneReference(reference, null, true)
        assertEquals(reference, retained)
        val valid = resolveVisualizerAllocation(requirements, true,
            visualizerSceneIdentityIncompatible(compatible, retained), 200, 80, { _, _, _ -> 20 }) { measured ->
            allocateVisualizerHorizontalPanes(300, 80, 10, 100, retained!!, requirements, measured)
        }
        assertTrue(valid is VisualizerAllocationOutcome.Valid)
        val outcome = resolveVisualizerAllocation(requirements, true,
            visualizerSceneIdentityIncompatible(changedScenario, reference), 200, 80, { _, _, _ -> 20 }) { measured ->
            allocateVisualizerHorizontalPanes(300, 80, 10, 100, reference, requirements, measured)
        }
        assertEquals(VisualizerAllocationOutcome.StaleOrIncompatibleReport, outcome)
    }

    @Test fun retainedSingleSceneReferenceCannotAuthorizeMultipleViewportSources() {
        assertFalse(visualizerAmbiguousSceneSources(1, 1, 0, 1))
        assertFalse(visualizerAmbiguousSceneSources(0, 0, 1, 1))
        assertTrue(visualizerAmbiguousSceneSources(2, 1, 0, 1))
        assertTrue(visualizerAmbiguousSceneSources(1, 2, 0, 1))
        assertTrue(visualizerAmbiguousSceneSources(0, 0, 2, 1))
        assertTrue(visualizerAmbiguousSceneSources(1, 1, 0, 2))
        assertTrue(visualizerAmbiguousSceneSources(1, 1, 1, 1))
        val text = listOf(VisualizerEssentialText("operation", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 0, 0, listOf(text))
        val outcome = resolveVisualizerAllocation(requirements, true,
            visualizerAmbiguousSceneSources(2, 2, 0, 2), 200, 80, { _, _, _ -> 20 }) { 1 }
        assertEquals(VisualizerAllocationOutcome.StaleOrIncompatibleReport, outcome)
    }

    @Test fun retainedResponsiveHeapRequiresCompatiblePendingIdentity() {
        val reference = ResponsiveHeapRequirements(5 to 5, 1f, "heap-a")
        assertEquals(VisualizerExpectedSceneIdentity("heap-a", false), visualizerExpectedSceneIdentity(false, null, "heap-a"))
        assertNull(visualizerExpectedSceneIdentity(false, null, null))
        assertNull(visualizerExpectedSceneIdentity(true, null, "heap-a"))
        assertNull(visualizerExpectedSceneIdentity(true, IntSize.Zero, "heap-a"))
        assertEquals(VisualizerExpectedSceneIdentity("heap-a"),
            visualizerExpectedSceneIdentity(true, IntSize(120, 80), "heap-a"))
        assertFalse(visualizerHeapIdentityIncompatible(VisualizerExpectedSceneIdentity("heap-a"), reference))
        assertTrue(visualizerHeapIdentityIncompatible(VisualizerExpectedSceneIdentity("heap-b"), reference))
        assertFalse(visualizerHeapIdentityIncompatible(null, reference))
        assertFalse(visualizerHeapIdentityIncompatible(VisualizerExpectedSceneIdentity("heap-b"), null))
        val text = listOf(VisualizerEssentialText("operation", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 0, 0, listOf(text))
        val outcome = resolveVisualizerAllocation(requirements, true,
            visualizerHeapIdentityIncompatible(VisualizerExpectedSceneIdentity("heap-b"), reference),
            200, 80, { _, _, _ -> 20 }) { 1 }
        assertEquals(VisualizerAllocationOutcome.StaleOrIncompatibleReport, outcome)
    }

    @Test fun pendingIdentityChecksOnlyTheSelectedReferenceKind() {
        val scene = VisualizerSceneRequirements(120, 80, 1f, false, "scene")
        val heap = ResponsiveHeapRequirements(5 to 5, 1f, "heap")
        assertFalse(visualizerPendingIdentityIncompatible(VisualizerExpectedSceneIdentity("scene"), scene, heap, false, true))
        assertFalse(visualizerPendingIdentityIncompatible(VisualizerExpectedSceneIdentity("heap", false), scene, heap, true, false))
        assertTrue(visualizerPendingIdentityIncompatible(VisualizerExpectedSceneIdentity("other"), scene, heap, false, true))
        assertTrue(visualizerPendingIdentityIncompatible(VisualizerExpectedSceneIdentity("other", false), scene, heap, true, false))
        assertTrue(visualizerPendingIdentityIncompatible(VisualizerExpectedSceneIdentity("scene", false), scene, heap, false, false))
        assertFalse(visualizerPendingIdentityIncompatible(VisualizerExpectedSceneIdentity("scene", false), scene, heap, false, true))
        assertTrue(visualizerPendingIdentityIncompatible(VisualizerExpectedSceneIdentity("heap"), scene, heap, true, false))
    }
    @Test fun viewportReportRequiresFreshMatchingMeasuredGeometry() {
        val viewport = IntSize(200, 150)
        val content = IntSize(100, 80)
        val report = visualizerCurrentViewportMeasurement(viewport, content, viewport, content, "scenario", 1f, false)
        assertEquals(viewport, report?.viewport)
        assertEquals("scenario", report?.sequenceIdentity)
        assertNull(visualizerCurrentViewportMeasurement(viewport, content, IntSize(201, 150), content, "scenario", 1f, false))
        assertNull(visualizerCurrentViewportMeasurement(viewport, content, viewport, IntSize(101, 80), "scenario", 1f, false))
        assertNull(visualizerCurrentViewportMeasurement(IntSize.Zero, content, IntSize.Zero, content, "scenario", 1f, false))
    }

    @Test fun productionResolverDistinguishesValidMissingStaleAndNoCandidate() {
        val step = listOf(VisualizerEssentialText("required", TextStyle()))
        val requirements = VisualizerDetailsRequirements(step, 0, 0, listOf(step))
        val scene = VisualizerSceneRequirements(60, 20, 1f, false)
        val measure: (String, TextStyle, Int) -> Int = { _, _, _ -> 20 }
        val valid = resolveVisualizerAllocation(requirements, true, false, 90, 20, measure) { measured ->
            allocateVisualizerHorizontalPanes(100, 20, 10, 20, scene, requirements, measured)
        }
        assertTrue(valid is VisualizerAllocationOutcome.Valid)
        assertEquals(VisualizerAllocationOutcome.MissingOrInvalidMeasurement,
            resolveVisualizerAllocation<Int>(null, true, false, 90, 20, measure) { 1 })
        assertEquals(VisualizerAllocationOutcome.StaleOrIncompatibleReport,
            resolveVisualizerAllocation<Int>(requirements, true, true, 90, 20, measure) { 1 })
        assertEquals(VisualizerAllocationOutcome.NoValidCandidate,
            resolveVisualizerAllocation<Int>(requirements, true, false, 90, 20, measure) { null })
        assertEquals(VisualizerAllocationOutcome.MissingOrInvalidMeasurement,
            resolveVisualizerAllocation<Int>(requirements, true, false, 90, 20, { _, _, _ -> -1 }) { measured ->
                measured("required", TextStyle(), 90); null
            })
    }

    @Test fun deficitRequiresMeasuredEssentialContentExceedingAllAvailableHeight() {
        val short = listOf(VisualizerEssentialText("short", TextStyle()))
        val long = listOf(VisualizerEssentialText("limiting explanation and values", TextStyle()))
        val requirements = VisualizerDetailsRequirements(short, 0, 4, listOf(short, long))
        val result = resolveVisualizerAllocation<Int>(requirements, true, false, 80, 30,
            { text, _, _ -> if (text == "short") 10 else 40 }) { null }
        assertEquals(VisualizerAllocationOutcome.InsufficientSpace(80, 30, 44, 1, long), result)
    }
    @Test fun allocationScopeChangesForScenarioAndGeometryInputs() {
        val scope = VisualizerAllocationScope("scenario", 600, 300, 10, 1.6f, 4f, false, 2f, 1f)
        assertEquals(scope, scope.copy())
        assertFalse(scope == scope.copy(scenario = "other"))
        assertFalse(scope == scope.copy(width = 601))
        assertFalse(scope == scope.copy(height = 301))
        assertFalse(scope == scope.copy(gap = 11))
        assertFalse(scope == scope.copy(fontScale = 1.2f))
        assertFalse(scope == scope.copy(density = 3f))
        assertFalse(scope == scope.copy(detailsScrollable = true))
    }
    @Test fun missingDetailsMayReuseOnlyACompleteReportFromAStableScenario() {
        val text = listOf(VisualizerEssentialText("operation and essential values", TextStyle()))
        val complete = VisualizerDetailsRequirements(text, 4, 6, listOf(text))
        assertEquals(complete, visualizerRetainedDetails(null, complete, true))
        assertNull(visualizerRetainedDetails(null, complete, false))
        assertNull(visualizerRetainedDetails(null, complete.copy(sequence = null), true))
        assertNull(visualizerRetainedDetails(null, null, true))
    }

    @Test fun explicitlyInvalidOrChangedDetailsNeverReuseAnOldSequence() {
        val old = listOf(VisualizerEssentialText("old scenario", TextStyle()))
        val changed = listOf(VisualizerEssentialText("changed operation", TextStyle()))
        val previous = VisualizerDetailsRequirements(old, 4, 6, listOf(old))
        val invalid = VisualizerDetailsRequirements(changed, 4, 6, null)
        val next = VisualizerDetailsRequirements(changed, 4, 6, listOf(changed))
        assertEquals(invalid, visualizerRetainedDetails(invalid, previous, true))
        assertEquals(next, visualizerRetainedDetails(next, previous, true))
    }
    @Test fun responsiveHeapRowFitsAllStepsWithoutReducingInitialFit() {
        val short = listOf(VisualizerEssentialText("x", TextStyle()))
        val long = listOf(VisualizerEssentialText("x".repeat(4000), TextStyle()))
        val requirements = VisualizerDetailsRequirements(short, 0, 0, listOf(short, long))
        val heap = ResponsiveHeapRequirements(3 to 3, 1f, "scenario")
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 20
        }
        val allocation = allocateResponsiveHeapRow(600, 300, 10, 150, heap, 1f, requirements, measure)!!
        assertTrue(allocation.detailsWidthPx > 150)
        assertTrue(allocation.requiredDetailsHeightPx <= 300)
        assertEquals(1f, heapCandidateFit(heap.counts, allocation.visualWidthPx, 300, 1f))
        assertNull(allocateResponsiveHeapRow(600, 300, 10, 150, heap, 1f,
            requirements.copy(sequence = listOf(listOf(VisualizerEssentialText("x".repeat(100000), TextStyle())))), measure))
        assertNull(allocateResponsiveHeapRow(600, 300, 10, 150, heap, 1f, requirements.copy(sequence = null), measure))
    }

    @Test fun responsiveHeapColumnReservesDetailsAndPreservesFit() {
        val step = listOf(VisualizerEssentialText("x".repeat(600), TextStyle()))
        val requirements = VisualizerDetailsRequirements(step, 0, 0, listOf(step))
        val heap = ResponsiveHeapRequirements(3 to 3, 1f, "scenario")
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 20
        }
        val allocation = allocateResponsiveHeapColumn(300, 500, 10, 100, heap, 1f, requirements, measure)!!
        assertEquals(40, allocation.requiredDetailsHeightPx)
        assertEquals(1f, heapCandidateFit(heap.counts, 300, allocation.visualHeightPx, 1f))
        assertNull(allocateResponsiveHeapColumn(300, 260, 10, 100, heap, 1f, requirements, measure))
    }
    @Test fun onlyActualChildFitCanAuthorizeAnIdenticalSequenceEnvelope() {
        val viewport = IntSize(200, 150)
        val actual = IntSize(100, 80)
        val report = visualizerActualChildSceneReport(actual, actual, viewport, 1f, false, "scenario")
        assertEquals(100, report?.widthPx)
        assertEquals(80, report?.heightPx)
        assertEquals(1f, report?.automaticFitScale)
        assertNull(visualizerActualChildSceneReport(IntSize(120, 80), actual, viewport, 1f, false))
        assertNull(visualizerActualChildSceneReport(IntSize(90, 80), actual, viewport, 1f, false))
        assertNull(visualizerActualChildSceneReport(null, actual, viewport, 1f, false))
    }
    @Test fun detailsSequenceMustContainTheDisplayedOperationAndValues() {
        val first = listOf(VisualizerEssentialText("first", TextStyle()))
        val second = listOf(VisualizerEssentialText("operation and required value", TextStyle()))
        val sequence = listOf(first, second)
        assertEquals(sequence, visualizerVerifiedDetailsSequence(sequence, second, 1, 2))
        assertNull(visualizerVerifiedDetailsSequence(sequence, first, 1, 2))
        assertNull(visualizerVerifiedDetailsSequence(sequence, second, 1, 3))
        assertNull(visualizerVerifiedDetailsSequence(sequence, second, 2, 2))
    }
    @Test fun sceneReferenceIsStableDuringPlaybackAndChangesOnlyForANewScenario() {
        val first = VisualizerSceneRequirements(200, 100, 0.8f, false, "one")
        val changedFrame = first.copy(widthPx = 160, automaticFitScale = 1f, hasUserInteracted = true)
        assertEquals(first, visualizerSceneReference(first, changedFrame, true))
        assertEquals(first, visualizerSceneReference(first, null, true))
        val next = first.copy(widthPx = 250, sequenceIdentity = "two")
        assertEquals(next, visualizerSceneReference(first, next, true))
        assertNull(visualizerSceneReference(first, next.copy(hasUserInteracted = true), true))
        assertNull(visualizerSceneReference(null, next, false))
    }
    @Test fun sceneReportRequiresAValidEnvelopeCoveringTheCurrentStep() {
        val envelope = IntSize(200, 120)
        val identity = "scenario"
        val report = visualizerSequenceSceneReport(envelope, IntSize(100, 80), IntSize(150, 100), 0.75f, false, identity)!!
        assertEquals(200, report.widthPx)
        assertEquals(120, report.heightPx)
        assertEquals(identity, report.sequenceIdentity)
        assertNull(visualizerSequenceSceneReport(envelope, IntSize(201, 80), IntSize(150, 100), 0.75f, false))
        assertNull(visualizerSequenceSceneReport(envelope, IntSize(100, 121), IntSize(150, 100), 0.75f, false))
        assertTrue(visualizerSceneExceedsEnvelope(envelope, IntSize(201, 80)))
        assertTrue(visualizerSceneExceedsEnvelope(envelope, IntSize(100, 121)))
        assertFalse(visualizerSceneExceedsEnvelope(envelope, IntSize(200, 120)))
        assertFalse(visualizerSceneExceedsEnvelope(null, IntSize(200, 120)))
        assertNull(visualizerSequenceSceneReport(envelope, IntSize(100, 80), IntSize.Zero, 0.75f, false))
        assertNull(visualizerSequenceSceneReport(envelope, IntSize(100, 80), IntSize(150, 100), Float.NaN, false))
        assertNull(visualizerSequenceSceneReport(null, IntSize(100, 80), IntSize(150, 100), 1f, false))
    }

    @Test fun changingCurrentStepDoesNotChangeAllocationWhenSequenceIsUnchanged() {
        val short = listOf(VisualizerEssentialText("short", TextStyle()))
        val long = listOf(VisualizerEssentialText("long explanation with required values", TextStyle()))
        val requirements = VisualizerDetailsRequirements(short, 4, 6, listOf(short, long))
        val scene = VisualizerSceneRequirements(60, 20, 1f, false)
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 10
        }
        val first = allocateVisualizerHorizontalPanes(180, 36, 4, 30, scene, requirements, measure)
        assertEquals(first, allocateVisualizerHorizontalPanes(180, 36, 4, 30, scene, requirements.copy(text = long), measure))
        assertTrue(first != null)
    }

    @Test fun horizontalAndVerticalAllocatorsRespectExactSequenceBoundaries() {
        val step = listOf(VisualizerEssentialText("required", TextStyle()))
        val requirements = VisualizerDetailsRequirements(step, 0, 0, listOf(step))
        val scene = VisualizerSceneRequirements(60, 40, 1f, false)
        val measure: (String, TextStyle, Int) -> Int = { _, _, width -> if (width >= 30) 20 else 40 }
        val horizontal = allocateVisualizerHorizontalPanes(100, 20, 10, 20, scene.copy(heightPx = 20), requirements, measure)
        assertEquals(30, horizontal?.detailsWidthPx)
        assertNull(allocateVisualizerHorizontalPanes(99, 20, 10, 20, scene.copy(heightPx = 20), requirements, measure))
        val vertical = allocateVisualizerVerticalPanes(60, 70, 10, 10, scene, requirements, measure)
        assertEquals(20, vertical?.detailsHeightPx)
        assertEquals(40, vertical?.visualHeightPx)
        assertNull(allocateVisualizerVerticalPanes(60, 69, 10, 10, scene, requirements, measure))
        assertNull(allocateVisualizerVerticalPanes(60, 70, 10, 10, scene, requirements) { _, _, _ -> -1 })
    }
    @Test fun stepHeaderStacksOnlyWhenBothMeasuredLabelsAndGapCannotFit() {
        assertFalse(visualizerStepHeaderNeedsStack(108, 40, 60, 8))
        assertTrue(visualizerStepHeaderNeedsStack(107, 40, 60, 8))
        assertTrue(visualizerStepHeaderNeedsStack(100, -1, 60, 8))
        assertTrue(visualizerStepHeaderNeedsStack(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, 0))
    }
    @Test fun stepsHeaderBudgetIncludesBothLinesWhenTheHeaderStacks() {
        assertEquals(24, visualizerStepsHeaderHeight(108, 40, 60, 8, 24, 20))
        assertEquals(44, visualizerStepsHeaderHeight(107, 40, 60, 8, 24, 20))
        assertEquals(64, visualizerStepsHeaderHeight(60, 40, 60, 8, 24, 40))
    }
    @Test fun acceptsExactFitAndRejectsContentExceedingTheAvailableRegion() {
        assertTrue(visualizerEssentialsFit(154f, 44f, 110f))
        assertFalse(visualizerEssentialsFit(154f, 60f, 110f))
        assertTrue(visualizerEssentialsFit(0f, 0f))
    }

    @Test fun rejectsInvalidBoundsAndMeasurements() {
        assertFalse(visualizerEssentialsFit(Float.NaN, 1f))
        assertFalse(visualizerEssentialsFit(Float.POSITIVE_INFINITY, 1f))
        assertFalse(visualizerEssentialsFit(10f, -1f))
        assertFalse(visualizerEssentialsFit(10f, Float.NaN))
    }

    @Test fun reportsTheActualCombinedDeficitWithoutClassifyingRequiredContentAsOptional() {
        val fits = visualizerEssentialSpace(154f, 44f, 110f)!!
        assertTrue(fits.fits)
        assertEquals(0f, fits.deficit)
        val overflow = visualizerEssentialSpace(154f, 60f, 110f)!!
        assertFalse(overflow.fits)
        assertEquals(170f, overflow.required)
        assertEquals(16f, overflow.deficit)
        assertNull(visualizerEssentialSpace(100f, Float.NaN))
        assertNull(visualizerEssentialSpace(Float.POSITIVE_INFINITY, 1f))
    }

    @Test fun dynamicProgrammingPanelUsesTheSameFiniteFitBoundary() {
        assertTrue(DpDetailsFit(44f, 104f, 6f, 154f).fits)
        assertFalse(DpDetailsFit(44f, 105f, 6f, 154f).fits)
        assertFalse(DpDetailsFit(Float.NaN, 20f, 6f, 154f).fits)
    }

    @Test fun completeTextIsMeasuredAtTheRequestedWidthAndInvalidMeasurementsAreRejected() {
        val items = listOf(
            VisualizerEssentialText("12345678", TextStyle()),
            VisualizerEssentialText("1234", TextStyle())
        )
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 10
        }
        assertEquals(30, measureVisualizerEssentialText(4, items, measure))
        assertEquals(20, measureVisualizerEssentialText(8, items, measure))
        assertNull(measureVisualizerEssentialText(0, items, measure))
        var measuredZeroWidth = false
        assertNull(measureVisualizerEssentialText(0, items) { _, _, _ -> measuredZeroWidth = true; 1 })
        assertFalse(measuredZeroWidth)
        assertNull(measureVisualizerEssentialText(4, items) { _, _, _ -> -1 })
        val overflow = measureVisualizerEssentialText(4, items) { _, _, _ -> VISUALIZER_TEXT_WIDTH_OVERFLOW }
        assertNull(overflow)
        assertTrue(r2DetailsNeedFallback(100, overflow ?: Int.MAX_VALUE, 10))
        assertNull(measureVisualizerEssentialText(4, items) { _, _, _ -> Int.MAX_VALUE })
        assertTrue(r2DetailsNeedFallback(Int.MAX_VALUE, Int.MAX_VALUE, 1))
    }

    @Test fun detailRequirementsUseTheSameInnerWidthAndPaddingAsThePanel() {
        val requirements = VisualizerDetailsRequirements(
            listOf(VisualizerEssentialText("12345678", TextStyle())),
            horizontalPaddingPx = 4,
            verticalPaddingPx = 6
        )
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 10
        }
        assertEquals(26, measureVisualizerDetails(requirements, 8, measure))
        assertEquals(16, measureVisualizerDetails(requirements, 12, measure))
        assertNull(measureVisualizerDetails(requirements, 4, measure))
    }

    @Test fun statusEnvelopeUsesTheTallestWrappedVariantAtTheActualWidth() {
        val variants = listOf(
            VisualizerEssentialText("short", TextStyle()),
            VisualizerEssentialText("longer status", TextStyle())
        )
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 10
        }
        assertEquals(30, measureVisualizerStatusEnvelope(5, variants, measure))
        assertEquals(20, measureVisualizerStatusEnvelope(7, variants, measure))
        assertNull(measureVisualizerStatusEnvelope(0, variants, measure))
        assertNull(measureVisualizerStatusEnvelope(5, emptyList(), measure))
    }

    @Test fun adaptiveColumnsFitEveryStepWithoutReducingTheMeasuredScene() {
        val short = listOf(VisualizerEssentialText("x".repeat(40), TextStyle()))
        val long = listOf(VisualizerEssentialText("x".repeat(320), TextStyle()))
        val requirements = VisualizerDetailsRequirements(short, 20, 0, sequence = listOf(short, long))
        val scene = VisualizerSceneRequirements(200, 40, 1f, false)
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 20
        }
        val allocation = allocateVisualizerHorizontalPanes(600, 40, 10, 120, scene, requirements, measure)!!
        assertEquals(180, allocation.detailsWidthPx)
        assertEquals(410, allocation.visualWidthPx)
        assertEquals(40, allocation.requiredDetailsHeightPx)
        assertTrue(allocation.visualWidthPx >= scene.widthPx)
    }

    @Test fun adaptiveColumnsRejectUnknownOrInfeasibleRequirements() {
        val step = listOf(VisualizerEssentialText("x".repeat(320), TextStyle()))
        val requirements = VisualizerDetailsRequirements(step, 20, 0, sequence = listOf(step))
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 20
        }
        val scene = VisualizerSceneRequirements(200, 40, 1f, false)
        assertNull(allocateVisualizerHorizontalPanes(300, 40, 10, 80, scene, requirements, measure))
        assertNull(allocateVisualizerHorizontalPanes(600, 40, 10, 120, scene.copy(hasUserInteracted = true), requirements, measure))
        assertNull(allocateVisualizerHorizontalPanes(600, 40, 10, 120, scene, requirements.copy(sequence = null), measure))
        assertNull(allocateVisualizerHorizontalPanes(600, 39, 10, 120, scene, requirements, measure))
    }

    @Test fun adaptiveColumnsCanExpandBeyondAnInitiallyTooNarrowPaddedPane() {
        val text = listOf(VisualizerEssentialText("x", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 20, 0, sequence = listOf(text))
        val scene = VisualizerSceneRequirements(30, 20, 1f, false)
        val allocation = allocateVisualizerHorizontalPanes(100, 20, 0, 10, scene, requirements) { _, _, _ -> 20 }!!
        assertEquals(21, allocation.detailsWidthPx)
        assertEquals(79, allocation.visualWidthPx)
    }

    @Test fun adaptiveStackReservesTheWholeSequenceAndTheMeasuredScene() {
        val short = listOf(VisualizerEssentialText("x".repeat(20), TextStyle()))
        val long = listOf(VisualizerEssentialText("x".repeat(80), TextStyle()))
        val requirements = VisualizerDetailsRequirements(short, 0, 0, sequence = listOf(short, long))
        val scene = VisualizerSceneRequirements(40, 100, 1f, false)
        val measure: (String, TextStyle, Int) -> Int = { text, _, width ->
            ((text.length + width - 1) / width) * 20
        }
        val allocation = allocateVisualizerVerticalPanes(40, 180, 10, 20, scene, requirements, measure)!!
        assertEquals(130, allocation.visualHeightPx)
        assertEquals(40, allocation.detailsHeightPx)
        assertEquals(40, allocation.requiredDetailsHeightPx)
        assertNull(allocateVisualizerVerticalPanes(40, 140, 10, 20, scene, requirements, measure))
        assertNull(allocateVisualizerVerticalPanes(40, 180, 10, 20, scene.copy(hasUserInteracted = true), requirements, measure))
        assertNull(allocateVisualizerVerticalPanes(40, 180, 10, 20, scene, requirements.copy(sequence = null), measure))
    }
}
