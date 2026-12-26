package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BacktrackingMotionTest {
    @Test fun durationAndReverseEdgeRespectPlaybackSpeeds() {
        for ((speed, duration) in listOf(.5f to 840, 1f to 420, 1.5f to 280, 2f to 210)) {
            assertEquals(duration, backtrackingMotionDuration(speed))
            assertEquals(duration / 2, backtrackingMotionDuration(speed, .5f))
        }
        assertEquals(BacktrackingMotionEdge(1, 2, .5f), backtrackingMotionEdge(2, 1.5f, 4))
        assertEquals(BacktrackingMotionEdge(1, 2, .5f), backtrackingMotionEdge(1, 1.5f, 4))
        assertNull(backtrackingMotionEdge(0, 3f, 4))
        assertNull(backtrackingMotionEdge(2, 2f, 4))
        assertNull(backtrackingMotionEdge(0, Float.NaN, 4))
    }
    @Test fun swapsFollowOccurrenceIdentityAndSkipSelfSwaps() {
        for (input in listOf(listOf(1,2,3), listOf(1,1,2), listOf(1,2,3,4,5))) {
            val frames = PermutationsSceneBuilder.build(PermutationsTrace.createTrace(input)).frames
            var swaps = 0
            for ((before, after) in frames.zipWithNext()) {
                val pair = permutationMotionPair(before, after)
                if (after.swap != null && after.swap.first != after.swap.second) {
                    val (a,b) = assertNotNull(pair)
                    assertEquals(before.working[a], after.working[b]); assertEquals(before.working[b], after.working[a]); swaps++
                } else assertNull(pair)
            }
            assertTrue(swaps > 0)
        }
    }
    @Test fun permutationPathsRetainEndpointsAndSeparateCrossingLanes() {
        for (height in listOf(44f, 52f, 64f)) for (glyph in listOf(20f, 30f, height - 8f)) for (distance in 1..4) {
            val a = PermutationRect(10f, 20f, 50f, height)
            val b = a.copy(x = a.x + distance * 54f)
            assertEquals(PermutationMotionPose(a.centerX, a.y + height / 2f, 1f), permutationMotionPose(a,b,0f,glyph,distance>1))
            assertEquals(PermutationMotionPose(b.centerX, b.y + height / 2f, 1f), permutationMotionPose(a,b,1f,glyph,distance>1))
            for (i in 0..100) {
                val p=i/100f; val left=permutationMotionPose(a,b,p,glyph,distance>1); val right=permutationMotionPose(b,a,p,glyph,distance>1)
                for (pose in listOf(left,right)) {
                    assertTrue(pose.centerY - glyph * pose.textScale / 2f >= a.y - .001f)
                    assertTrue(pose.centerY + glyph * pose.textScale / 2f <= a.bottom + .001f)
                }
                if (i==50) assertTrue(right.centerY-left.centerY >= glyph*left.textScale-.001f)
                if (distance>1 && i in 20..80) {
                    val middle = glyph*permutationMiddleScale(a,glyph,p)
                    assertTrue(a.y+height/2f-left.centerY >= (glyph*left.textScale+middle)/2f-.001f)
                }
            }
        }
    }
    @Test fun combinationPushPopUseExactRepeatedOccurrenceAndGaugeEndpoints() {
        val frames = CombinationsPruningSceneBuilder.build(CombinationsPruningTrace.createTrace()).frames
        var pushes=0; var pops=0
        for ((before,after) in frames.zipWithNext()) {
            val moving=combinationMotionItem(before,after)
            if (after.pushed != null || after.popped != null) {
                val item=assertNotNull(moving)
                assertEquals(after.pushed ?: after.popped,item.occurrence)
                if (item.pushing) pushes++ else pops++
                val a=combinationProgress(before.step.currentSum,before.step.target); val b=combinationProgress(after.step.currentSum,after.step.target)
                assertEquals(a,backtrackingMix(a,b,0f),.0001f); assertEquals(b,backtrackingMix(a,b,1f),.0001f)
                assertTrue(backtrackingMix(a,b,.5f) in minOf(a,b)..maxOf(a,b))
            } else assertNull(moving)
        }
        assertTrue(pushes>0 && pops==pushes)
        val repeated=frames.first { it.stack.size>=2 && it.stack[0].value==it.stack[1].value }
        assertTrue(repeated.stack[0].id!=repeated.stack[1].id)
    }
    @Test fun combinationRouteStaysInsideRegionAndAvoidsOperationText() {
        val presentation=CombinationsPruningSceneBuilder.build(CombinationsPruningTrace.createTrace())
        for (font in listOf(1f,1.5f)) {
            val m=CombinationLayoutMetrics(itemWidth=40f*font,itemHeight=24f*font,operationHeight=12f*font)
            val layout=CombinationsPruningSceneLayout.calculate(presentation,300f,220f,m)
            for (candidate in layout.candidates) for (slot in layout.stack) for (labelWidth in listOf(55f*font,layout.operation.width)) {
                for(i in 0..100) {
                    val rect=combinationMotionBounds(candidate,slot,i/100f,layout.operation,labelWidth,layout.stackRegion,slot.y==layout.stack.first().y)
                    assertTrue(rect.x>=layout.stackRegion.x-.001f && rect.right<=layout.stackRegion.right+.001f)
                    assertTrue(rect.y>=layout.stackRegion.y-.001f && rect.bottom<=layout.stackRegion.bottom+.001f)
                    assertTrue(rect.bottom<=layout.operation.y+.001f || rect.y>=layout.operation.bottom-.001f || rect.x>=layout.operation.x+labelWidth-.001f)
                    if(i==100) assertEquals(slot,rect)
                }
            }
        }
    }
    @Test fun queenRevealUsesOnlyRealTryConflictsAndRetainsPruneSnapshot() {
        val frames=NQueensSceneBuilder.build(NQueensTrace.createTrace()).frames
        var column=false; var diagonal=false; var safe=false
        for ((before,after) in frames.zipWithNext()) {
            if (queenCheckMotion(before,after)) {
                assertEquals(NQueensAction.TRY_POSITION,after.step.action)
                assertTrue(after.conflicts.all { it.from in after.placed && it.to==after.testing })
                column=column || after.conflicts.any { it.kind==QueenConflictKind.COLUMN }
                diagonal=diagonal || after.conflicts.any { it.kind==QueenConflictKind.DIAGONAL }
                val index=frames.indexOf(after)
                val rejected=frames[index+1]
                assertEquals(NQueensAction.CONFLICT_PRUNE,rejected.step.action)
                assertEquals(after.conflicts,rejected.conflicts)
                assertTrue(!queenCheckMotion(after,rejected))
            } else if (after.step.action==NQueensAction.TRY_POSITION && after.conflicts.isEmpty()) safe=true
        }
        assertTrue(column && diagonal && safe)
    }
}
