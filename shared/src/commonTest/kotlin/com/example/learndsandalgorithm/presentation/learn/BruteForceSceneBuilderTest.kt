package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BruteForceSceneBuilderTest {
    @Test fun fundamentalsHistoryIndexPreservesFirstEvaluationAndCandidateStates() {
        val trace = BruteForceFundamentalsTrace.stepsForSquareSearch(-16..16, -1)
        val duplicate = trace.last().copy(evaluatedCandidates = listOf(
            CandidateEvaluation(0, 0, false), CandidateEvaluation(0, 0, true)
        ))
        val frames = BruteForceSceneBuilder.fundamentals(trace + duplicate)
        trace.forEachIndexed { index, step ->
            frames[index].entities().forEachIndexed { offset, entity ->
                val candidate = step.rangeMin + offset
                val evaluation = step.evaluatedCandidates.firstOrNull { it.candidate == candidate }
                val expected = when {
                    evaluation?.isMatch == true -> EntityVisualState.TARGET
                    step.event == FundamentalsSearchEvent.EVALUATE_CANDIDATE && candidate == step.currentCandidate -> EntityVisualState.ACTIVE
                    evaluation != null -> EntityVisualState.VISITED
                    else -> EntityVisualState.DEFAULT
                }
                assertEquals(expected, entity.visualState)
            }
        }
        assertEquals(EntityVisualState.VISITED, frames.last().entities().single { it.dataValue == "0" }.visualState)
        val reverseDuplicate = duplicate.copy(evaluatedCandidates = duplicate.evaluatedCandidates.reversed())
        val reversed = BruteForceSceneBuilder.fundamentals(listOf(reverseDuplicate)).single()
        assertEquals(EntityVisualState.TARGET, reversed.entities().single { it.dataValue == "0" }.visualState)
    }
    @Test fun widenedValuesReachTheRenderedOperationWithoutWrapping() {
        val square = BruteForceSceneBuilder.fundamentals(
            BruteForceFundamentalsTrace.stepsForSquareSearch(65536..65536, 0)
        ).first { it.meta.currentCandidate != null }
        assertEquals(4294967296L, square.meta.currentSquare)
        assertTrue(fundamentalsEvaluationText(square.meta).contains("4294967296"))
        val pair = BruteForceSceneBuilder.pairs(
            BruteForcePairProblemsTrace.stepsForFindPair(listOf(Int.MAX_VALUE, 1), Int.MIN_VALUE)
        ).first { it.meta.currentI != null }
        assertEquals(2147483648L, pair.meta.currentSum)
        assertTrue(pairEvaluationText(pair.meta).contains("2147483648"))
    }
    @Test
    fun activeCandidateIsTestingWhilePreviouslyRejectedCandidatesStayVisited() {
        val frame = BruteForceSceneBuilder.fundamentals(
            BruteForceFundamentalsTrace.stepsForSquareSearch()
        ).first { it.meta.currentCandidate == 2 }
        assertEquals(EntityVisualState.ACTIVE, frame.entities().first { it.dataValue == "2" }.visualState)
        assertEquals(EntityVisualState.VISITED, frame.entities().first { it.dataValue == "1" }.visualState)
        assertEquals("TEST", fundamentalsDisplayLabel(false, true, true))
        assertEquals("REJECT", fundamentalsDisplayLabel(false, true, false))
        assertEquals("MATCH", fundamentalsDisplayLabel(true, true, true))
        assertEquals("TEST", fundamentalsDisplayLabel(false, false, true))
        assertEquals("", fundamentalsDisplayLabel(false, false, false))

        assertEquals("READY", fundamentalsStatusLabel("START"))
        assertEquals("TESTING", fundamentalsStatusLabel("EVALUATE_CANDIDATE"))
        assertEquals("MATCH FOUND", fundamentalsStatusLabel("SOLUTION_FOUND"))
        assertEquals("NO MATCH", fundamentalsStatusLabel("SEARCH_COMPLETE"))
    }

    @Test
    fun fundamentalsFramesPreserveTraceAndStableCandidateIdentities() {
        val trace = BruteForceFundamentalsTrace.stepsForSquareSearch()
        val frames = BruteForceSceneBuilder.fundamentals(trace)
        assertEquals(trace.size, frames.size)
        assertEquals(trace.map { it.explanation }, frames.map { it.meta.explanation })
        assertEquals(trace.map { it.badgeText }, frames.map { it.meta.badgeText })
        assertEquals(trace.indices.toList(), frames.map { it.scene.stepIndex })
        frames.forEachIndexed { index, frame ->
            assertEquals(trace[index].evaluatedCandidates, frame.meta.evaluations)
            assertEquals((1..5).map { "fundamentals:candidate:$it" }, frame.entities().map { it.elementId })
        }
        assertEquals(EntityVisualState.TARGET, frames.last().entities().first { it.dataValue == "4" }.visualState)
        assertEquals("MATCH", fundamentalsDisplayLabel(true, true, true))
        assertEquals("4 × 4 = 16 = 16", fundamentalsEvaluationText(frames.last().meta))
        assertEquals("Ready · test each x where x² = 16", fundamentalsEvaluationText(frames.first().meta))
        assertEquals("1 × 1 = 1 ≠ 16", fundamentalsEvaluationText(frames[1].meta))

        val noMatchTrace = BruteForceFundamentalsTrace.stepsForSquareSearch(1..2, 50)
        val noMatch = BruteForceSceneBuilder.fundamentals(noMatchTrace).last()
        assertTrue(noMatch.meta.isTerminal)
        assertNull(noMatch.meta.foundSolution)
        assertTrue(noMatch.entities().all { it.visualState == EntityVisualState.VISITED })
        assertEquals("NO MATCH", fundamentalsStatusLabel(noMatch.meta.eventName))
        assertEquals("Search exhausted: no x in [1..2] has x² = 50", fundamentalsEvaluationText(noMatch.meta))
    }

    @Test
    fun pairFramesPreservePointersHistorySumsAndFailureBeforeSuccess() {
        val trace = BruteForcePairProblemsTrace.stepsForFindPair()
        val frames = BruteForceSceneBuilder.pairs(trace)
        assertEquals(trace.size, frames.size)
        assertEquals(trace.map { it.explanation }, frames.map { it.meta.explanation })
        assertEquals(PairSearchEvent.EVALUATE_PAIR.name, frames[1].meta.eventName)
        assertEquals(PairSearchEvent.PAIR_FOUND.name, frames.last().meta.eventName)
        assertTrue(frames[1].meta.evaluatedPairs.single().isMatch.not())
        assertTrue(frames.last().meta.evaluatedPairs.last().isMatch)
        assertEquals("Ready · find two distinct indices whose values sum to 18", pairEvaluationText(frames.first().meta))
        assertEquals("values[0] + values[1] = 2 + 7 = 9 ≠ 18", pairEvaluationText(frames[1].meta))
        assertEquals("values[1] + values[2] = 7 + 11 = 18 = 18", pairEvaluationText(frames.last().meta))
        assertEquals("READY", pairStatusLabel("START"))
        assertEquals("TESTING PAIR", pairStatusLabel("EVALUATE_PAIR"))
        assertEquals("PAIR FOUND", pairStatusLabel("PAIR_FOUND"))
        assertEquals("NO PAIR FOUND", pairStatusLabel("NO_PAIR_FOUND"))
        assertNull(currentPairHistoryIndex(frames.first().meta))
        assertEquals(0, currentPairHistoryIndex(frames[1].meta))
        assertEquals(3, currentPairHistoryIndex(frames.last().meta))
        assertEquals(EntityVisualState.ACTIVE, frames[1].entities().first { it.elementId == "pair:item:0" }.visualState)
        assertEquals(EntityVisualState.ACTIVE, frames[1].entities().first { it.elementId == "pair:item:1" }.visualState)
        assertTrue(frames.last().entities().filter { it.elementId in setOf("pair:item:1", "pair:item:2") }.all { it.visualState == EntityVisualState.TARGET })
        frames.forEachIndexed { index, frame ->
            assertEquals(trace[index].currentI, frame.meta.currentI)
            assertEquals(trace[index].currentJ, frame.meta.currentJ)
            assertEquals(trace[index].currentSum, frame.meta.currentSum)
            assertEquals(trace[index].evaluatedPairs, frame.meta.evaluatedPairs)
            assertEquals(trace[index].values.indices.map { "pair:item:$it" }, frame.entities().map { it.elementId })
        }
        val noMatch = BruteForceSceneBuilder.pairs(BruteForcePairProblemsTrace.stepsForFindPair(listOf(1, 2, 3), 100)).last()
        assertEquals("Search exhausted · no pair sums to 100", pairEvaluationText(noMatch.meta))
        assertEquals("NO PAIR FOUND", pairStatusLabel(noMatch.meta.eventName))
        assertNull(currentPairHistoryIndex(noMatch.meta))
        assertEquals(
            "(12,13)" to "-123456789 + 987654321 = 864197532 ✕",
            pairHistoryLines(EvaluatedPair(12, 13, -123456789, 987654321, 864197532, false))
        )
    }

    @Test
    fun stringFramesPreserveAlignmentComparisonsOverlapsAndTerminalState() {
        val trace = NaiveStringMatchingTrace.stepsForNaiveMatch()
        val frames = BruteForceSceneBuilder.stringMatching(trace)
        assertEquals(trace.size, frames.size)
        assertEquals(trace.map { it.explanation }, frames.map { it.meta.explanation })
        assertEquals(listOf(0, 2), frames.last().meta.foundMatches)
        assertTrue(frames.last().meta.isTerminal)
        assertNull(frames.last().meta.alignmentStart)
        assertNull(frames.last().meta.comparisonOffset)
        assertNull(frames.last().meta.comparisonMatches)
        assertNull(frames.last().meta.mismatchOffset)
        assertTrue(frames.last().meta.matchedOffsets.isEmpty())
        assertTrue(!frames.last().meta.fullAlignmentMatch)
        val mismatch = frames.first { it.meta.mismatchOffset != null }
        assertEquals(false, mismatch.meta.comparisonMatches)
        assertEquals(mismatch.meta.comparisonOffset, mismatch.meta.mismatchOffset)
        val fullMatches = frames.filter { it.meta.fullAlignmentMatch }
        assertEquals(listOf(0, 2), fullMatches.map { it.meta.alignmentStart })
        assertTrue(fullMatches.all { it.meta.matchedOffsets == setOf(0, 1, 2) })
        assertTrue(frames.first().meta.alignmentStart == 0 && frames.first().meta.comparisonOffset == null)
        assertEquals(listOf(0, 1, 2), frames.mapNotNull { it.meta.alignmentStart }.distinct())
        assertEquals(listOf(0, 2), frames.last().meta.foundMatches)
        val expectedComparisons = listOf(0 to 0, 0 to 1, 0 to 2, 1 to 0, 2 to 0, 2 to 1, 2 to 2)
        assertEquals(
            expectedComparisons,
            frames.zip(trace).filter { (_, step) -> step.event == StringMatchEvent.COMPARE_CHAR }
                .map { (frame, _) -> frame.meta.alignmentStart!! to frame.meta.comparisonOffset!! }
        )
        frames.zip(trace).forEach { (frame, step) ->
            if (step.event == StringMatchEvent.COMPARE_CHAR) {
                val start = step.currentStart!!
                val offset = step.currentOffset!!
                assertEquals(start, frame.meta.alignmentStart)
                assertEquals(offset, frame.meta.comparisonOffset)
                assertEquals(step.text[start + offset], frame.meta.text[start + offset])
                assertEquals(step.pattern[offset], frame.meta.pattern[offset])
                assertEquals(step.isCharMatch, frame.meta.text[start + offset] == frame.meta.pattern[offset])
            }
            val textIds = frame.scene.subScenes.first().entities.map { it.elementId }
            assertEquals(frame.meta.text.indices.map { "text:$it" }, textIds)
            val patternIds = frame.scene.subScenes.getOrNull(1)?.entities.orEmpty().map { it.elementId }
            assertEquals(frame.meta.pattern.indices.map { "pattern:$it" }, patternIds)
            patternIds.forEachIndexed { offset, id -> assertNotEquals("text:$offset", id) }
        }
        assertTrue(frames.all { it.scene.subScenes.first().entities.map(VisualEntity::elementId) == frames.first().scene.subScenes.first().entities.map(VisualEntity::elementId) })
        assertTrue(frames.all { frame ->
            frame.scene.subScenes.getOrNull(1)?.entities.orEmpty().map(VisualEntity::elementId) ==
                frames.first().scene.subScenes.getOrNull(1)?.entities.orEmpty().map(VisualEntity::elementId)
        })

        val overlapping = BruteForceSceneBuilder.stringMatching(NaiveStringMatchingTrace.stepsForNaiveMatch("AAAA", "AA")).last()
        assertEquals(listOf(0, 1, 2), overlapping.meta.foundMatches)
        assertNull(overlapping.meta.alignmentStart)
    }

    @Test
    fun stringEdgeCasesProduceSafeFramesWithoutInventedAlignment() {
        val cases = listOf(
            NaiveStringMatchingTrace.stepsForNaiveMatch("ABC", ""),
            NaiveStringMatchingTrace.stepsForNaiveMatch("AB", "ABCD"),
            NaiveStringMatchingTrace.stepsForNaiveMatch("AAAA", "B")
        )
        cases.forEach { trace ->
            val frames = BruteForceSceneBuilder.stringMatching(trace)
            assertEquals(trace.size, frames.size)
            assertTrue(frames.last().meta.isTerminal)
            assertTrue(frames.all { frame ->
                frame.meta.alignmentStart == null || frame.meta.alignmentStart in 0..(frame.meta.text.length - frame.meta.pattern.length).coerceAtLeast(0)
            })
        }
        assertTrue(BruteForceSceneBuilder.stringMatching(cases[0]).all { it.meta.alignmentStart == null })
        assertTrue(BruteForceSceneBuilder.stringMatching(cases[1]).all { it.meta.alignmentStart == null })
        assertTrue(BruteForceSceneBuilder.stringMatching(cases[2]).last().meta.alignmentStart == null)
    }

    private fun BruteForceSceneFrame.entities(): List<VisualEntity> = scene.subScenes.first().entities
}
