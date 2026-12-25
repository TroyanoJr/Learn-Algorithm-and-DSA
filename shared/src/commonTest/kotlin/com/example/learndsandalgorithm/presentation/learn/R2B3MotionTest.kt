package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class R2B3MotionTest {
    private fun inside(r: Rect2D, w: Float, h: Float) = r.left >= -.001f && r.top >= -.001f && r.right <= w + .001f && r.bottom <= h + .001f
    private fun overlap(a: Rect2D, b: Rect2D) = a.left < b.right - .001f && a.right > b.left + .001f && a.top < b.bottom - .001f && a.bottom > b.top + .001f
    private fun frames() = (0..100).map { it / 100f }

    @Test fun delimiterInputTracksTheActualMatchingPairsAndFailures() {
        val steps = StackTrace.stepsFor(StackDemonstration.DELIMITER_MATCHING)
        assertTrue(steps.all { it.delimiterInput == listOf("(", "[", "{", "}", "]", ")") })
        assertEquals((0..5).toList(), steps.mapNotNull { it.delimiterCursor })
        assertTrue(steps.first().delimiterStates.all { it == DelimiterInputState.UNPROCESSED })
        assertEquals(listOf(DelimiterInputState.OPEN, DelimiterInputState.OPEN, DelimiterInputState.MATCHED, DelimiterInputState.MATCHED,
            DelimiterInputState.UNPROCESSED, DelimiterInputState.UNPROCESSED), steps[4].delimiterStates)
        assertTrue(steps.last().delimiterStates.all { it == DelimiterInputState.MATCHED })
        assertEquals(true, steps.last().isValid)
        val open = StackOperation.OpenDelimiter("(")
        val close = StackOperation.CloseDelimiter(")")
        val mismatch = StackTrace.generate(listOf(open, StackOperation.CloseDelimiter("]"), close)).last()
        assertEquals(listOf(DelimiterInputState.INVALID, DelimiterInputState.INVALID, DelimiterInputState.UNPROCESSED), mismatch.delimiterStates)
        assertEquals(false, mismatch.isValid)
        val overflow = StackTrace.generate(listOf(open, open, close), capacity = 1).last()
        assertEquals(listOf(DelimiterInputState.OPEN, DelimiterInputState.CAPACITY_BLOCKED, DelimiterInputState.UNPROCESSED), overflow.delimiterStates)
        assertTrue(overflow.validationIncomplete)
        assertNull(overflow.isValid)
        val unmatched = StackTrace.generate(listOf(close, open)).last()
        assertEquals(listOf(DelimiterInputState.INVALID, DelimiterInputState.UNPROCESSED), unmatched.delimiterStates)
        assertEquals(false, unmatched.isValid)
        assertEquals(DelimiterInputState.OPEN, StackTrace.generate(listOf(open)).last().delimiterStates.single())
        StackDemonstration.entries.filter { it != StackDemonstration.DELIMITER_MATCHING }.forEach { demo ->
            assertTrue(StackTrace.stepsFor(demo).all { it.delimiterInput.isEmpty() && it.delimiterStates.isEmpty() && it.delimiterCursor == null })
        }
    }

    @Test fun delimiterStripDoesNotCoverTheOriginalStackAtEitherMetricProfile() {
        listOf(1f, 1.5f).forEach { factor ->
            val base = StackSceneLayout.calculate(3, maxValueWidthDp = 40f * factor, maxValueHeightDp = 16f * factor, includeEmptyState = true)
            val layout = stackDelimiterLayout(base, 6, 27f * factor, 28f * factor, 15f * factor)
            assertEquals(base, stackDelimiterLayout(base, 0, 27f, 28f, 15f))
            assertTrue(layout.delimiterCells.all { inside(it, layout.requiredSceneWidth, layout.requiredSceneHeight) })
            assertTrue(layout.delimiterCells.all { it.bottom + 3f <= layout.topLabelBounds.top })
            assertTrue(layout.arrayBounds.values.all { inside(it, layout.requiredSceneWidth, layout.requiredSceneHeight) })
            assertTrue(layout.delimiterCells.zipWithNext().all { (a,b) -> !overlap(a,b) })
            assertEquals(base.arrayBounds.values.map { it.width }, layout.arrayBounds.values.map { it.width })
        }
    }

    @Test fun circularReferencesWrapWithoutMovingStoredSlotsOrCoveringTheOtherLane() {
        val steps = QueueTrace.stepsFor(QueueDemonstration.CIRCULAR_BUFFER)
        var wraps = 0
        for (f in listOf(1f, 1.5f)) {
            val base = QueueSceneLayout.calculate(4,4,false, pointerTextHeightDp = 14f * f, valueTextHeightDp = 24f * f)
            val layout = queueCircularReferenceLayout(base)
            steps.zipWithNext().forEach { (a,b) ->
                if (a.nextRearIndex == 3 && b.nextRearIndex == 0) wraps++
                for (p in frames()) {
                    val front = assertNotNull(queueReferencePose(layout, a.frontIndex, b.frontIndex, false, p))
                    val rear = assertNotNull(queueReferencePose(layout, a.nextRearIndex, b.nextRearIndex, true, p))
                    assertTrue(inside(front,layout.requiredSceneWidth,layout.requiredSceneHeight))
                    assertTrue(inside(rear,layout.requiredSceneWidth,layout.requiredSceneHeight))
                    assertFalse(overlap(front,rear))
                    assertTrue(rear.bottom <= layout.arraySlotBounds.values.minOf { it.top })
                    if (p == 1f) {
                        assertEquals(layout.arraySlotBounds.getValue(b.frontIndex).center.x,front.center.x)
                        assertEquals(layout.arraySlotBounds.getValue(b.nextRearIndex).center.x,rear.center.x)
                    }
                }
            }
            assertEquals(base.arraySlotBounds.mapValues { it.value.width },layout.arraySlotBounds.mapValues { it.value.width })
            assertTrue(steps.any { it.size == 0 && it.frontIndex == it.nextRearIndex })
            assertTrue(steps.any { it.size == it.capacity && it.frontIndex == it.nextRearIndex })
        }
        assertTrue(wraps > 0)
    }

    @Test fun fundamentalsAndLinearProbingTransferOnlyNewActualEntries() {
        val sequences = listOf(HashTableSceneBuilder.buildFundamentalsScenes(HashTableTrace.stepsForFundamentals()),
            HashTableSceneBuilder.buildCollisionScenes(HashTableCollisionTrace.stepsForStrategy(CollisionStrategy.LINEAR_PROBING)))
        var transfers = 0
        var probes = 0
        for (scenes in sequences) for (f in listOf(1f,1.5f)) {
            for ((before, after) in scenes.zipWithNext()) {
                val meta = after.hashTableMeta!!
                val lane = 32f * f + 8f
                val layout = HashTableSceneLayout.calculateLayout(meta.capacity, 400f, subScene = after.subScenes.first(),
                    hasActiveKey = meta.activeKey != null, hasBreakdown = meta.charBreakdown != null, strategy = meta.strategy,
                    mode = if (meta.strategy == null) HashTableSceneMode.COMPLETE else HashTableSceneMode.COLLISION_STRUCTURE,
                    metrics = HashTableStructuralMetrics(64f,38f,52f,18f), motionLaneHeight = lane)
                val flight = hashEntryFlight(before, after, layout, lane)
                if (flight != null) {
                    transfers++
                    assertTrue(flight.entity.elementId !in before.subScenes.flatMap { it.entities }.filter { it.entryKey != null }.map { it.elementId })
                    assertEquals(meta.activeKey,flight.entity.entryKey)
                    assertEquals(flight.target.center,flight.boundsAt(1f).center)
                    val occupied = after.subScenes.flatMap { it.entities }.filter { it.entryKey != null && it.elementId != flight.entity.elementId }.mapNotNull { layout.entryBounds[it.slotKey] ?: layout.bucketBounds[it.slotKey] }
                    for (p in frames()) {
                        val r = flight.boundsAt(p)
                        assertTrue(inside(r,layout.requiredSceneWidth,layout.requiredSceneHeight))
                        assertTrue(occupied.none { overlap(it,r) })
                        if (meta.strategy == null) assertFalse(overlap(r,layout.hashCardBounds))
                    }
                }
                val route = hashProbeRoute(before,after,layout,lane)
                if (route.isNotEmpty()) {
                    probes++
                    assertEquals(meta.currentProbeIndex, layout.bucketBounds.entries.single { it.value.center.x == route.last().x }.key.substringAfterLast(':').toInt())
                    assertTrue(route.all { it.x in 0f..layout.requiredSceneWidth && it.y >= 0f && it.y < layout.bucketBounds.values.minOf { it.top } })
                }
                assertNull(hashAddedEntry(after,before))
            }
        }
        assertTrue(transfers > 0 && probes > 0)
    }

    @Test fun chainingUsesTheActualAppendEventAndDoesNotIntersectExistingNodesOrNull() {
        val scenes = HashTableSceneBuilder.buildCollisionScenes(HashTableCollisionTrace.stepsForStrategy(CollisionStrategy.SEPARATE_CHAINING))
        var appends = 0
        for ((before,after) in scenes.zipWithNext()) {
            val entity = hashAddedEntry(before,after) ?: continue
            val meta = after.hashTableMeta!!
            if (meta.collisionEvent == CollisionTraceEvent.CHAIN_NODE) appends++
            for (f in listOf(1f,1.5f)) {
                val layout = HashTableSceneLayout.calculateLayout(meta.capacity,400f, subScene = after.subScenes.first(), strategy = meta.strategy,
                    maxChainDepth = meta.maxChainDepth, mode = HashTableSceneMode.COLLISION_STRUCTURE,
                    metrics = HashTableStructuralMetrics(64f,38f*f,52f*f,18f*f))
                val target = layout.chainNodeBounds.getValue(entity.slotKey)
                assertTrue(layout.chainConnectionLines.keys.any { it.endsWith("->${entity.slotKey}") })
                for (p in frames()) {
                    val r = hashChainNodePose(target,p)
                    assertTrue(inside(r,layout.requiredSceneWidth,layout.requiredSceneHeight))
                    assertTrue(layout.chainNodeBounds.filterKeys { it != entity.slotKey }.values.none { overlap(it,r) })
                    assertTrue(layout.chainNullBounds.values.none { overlap(it,r) })
                }
            }
        }
        assertTrue(appends > 0)
    }

    @Test fun rehashFullEntryStaysClearOfHeadingsAndPreviouslyTransferredEntries() {
        val steps = HashTableOperationsTrace.stepsForOperations()
        for (metrics in listOf(HashOperationsMetrics(), HashOperationsMetrics(64f,48f,62f,23f,26f,22f,255f))) {
            var transfers = 0
            for (step in steps) {
                val layout = HashTableOperationsSceneLayout.calculate(step,90f,metrics)
                val flight = rehashFlight(step,layout) ?: continue
                transfers++
                assertEquals(step.activeKey,flight.entry.key)
                assertEquals(flight.source.center,flight.boundsAt(0f).center)
                assertEquals(flight.target.center,flight.boundsAt(1f).center)
                val fixed = layout.currentSlotBounds.filterKeys { it != step.targetIndex && step.buckets[it] != null }.values
                for (p in frames()) {
                    val tile = flight.boundsAt(p)
                    assertTrue(inside(tile,layout.requiredSceneWidth,layout.requiredSceneHeight))
                    assertFalse(overlap(tile,layout.loadCardBounds))
                    assertFalse(overlap(tile,layout.oldHeadingBounds))
                    assertFalse(overlap(tile,layout.currentHeadingBounds), "$p $tile ${layout.currentHeadingBounds}")
                    assertTrue(fixed.none { overlap(it,tile) })
                    assertTrue(layout.currentIndexBounds.values.none { overlap(it,tile) })
                    assertTrue(layout.oldSlotBounds.values.filter { it != flight.source }.none { overlap(it,tile) })
                }
            }
            assertEquals(3,transfers)
        }
    }
}
