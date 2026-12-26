package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FinalFamilyMotionTest {
    @Test fun treeMotionOnlyFollowsRealChoiceAndUndoEdges() {
        for (n in 0..4) {
            val scene = BacktrackingFundamentalsSceneBuilder.build(BacktrackingFundamentalsTrace.createTrace(n))
            val connections = scene.connections.map { it.parent to it.child }.toSet()
            var moves = 0
            for ((a,b) in scene.frames.zipWithNext()) {
                val motion = fundamentalsTravel(a,b)
                if (b.step.action in listOf(BacktrackingFundamentalsAction.CHOOSE_0,BacktrackingFundamentalsAction.CHOOSE_1,BacktrackingFundamentalsAction.BACKTRACK)) {
                    val m = assertNotNull(motion)
                    assertEquals(a.step.currentString,m.from); assertEquals(b.step.currentString,m.to)
                    assertTrue((if (m.returning) m.to to m.from else m.from to m.to) in connections)
                    moves++
                } else assertNull(motion)
            }
            assertEquals(4*((1 shl n)-1),moves)
        }
    }
    @Test fun memoMotionTracksOccurrenceChangesAndOnlyActualStores() {
        for (n in 0..10) {
            val frames = DpMemoizationSceneBuilder.build(DpMemoizationTrace.createTrace(n)).frames
            var stores = 0
            for ((a,b) in frames.zipWithNext()) {
                val change = memoMotionChange(a,b)
                val changed = a.step.memoArray.indices.filter { a.step.memoArray[it]!=b.step.memoArray[it] }
                if (changed.isNotEmpty()) {
                    val m = assertNotNull(change)
                    assertEquals(changed.single(),m.stored); assertEquals(b.step.currentN,m.stored)
                    assertNull(a.step.memoArray[changed.single()]); stores++
                }
                if (change != null) {
                    assertEquals(a.calls.take(change.prefix),b.calls.take(change.prefix))
                    assertEquals(a.calls.size-change.prefix,change.removed)
                    assertEquals(b.calls.size-change.prefix,change.added)
                }
                if (b.step.action == MemoAction.FINISHED) assertNull(change)
            }
            assertEquals((n-1).coerceAtLeast(0),stores)
        }
    }
    @Test fun memoSiblingTransitionsNeverOverlayTwoOccurrencesInOneSlot() {
        for (i in 0..1000) {
            val p = i/1000f
            assertTrue(memoRemovedAlpha(p)*memoAddedAlpha(p,true)<.00001f)
            if (p<=.55f) assertEquals(0f,memoStoreAlpha(p))
        }
        assertEquals(1f,memoRemovedAlpha(0f)); assertEquals(0f,memoRemovedAlpha(1f))
        assertEquals(0f,memoAddedAlpha(0f,true)); assertEquals(1f,memoAddedAlpha(1f,true),.00001f)
        assertEquals(1f,memoStoreAlpha(1f),.00001f)
    }
    @Test fun counterexampleMotionPreservesCoinIdentitiesAndDoesNotInventSolutions() {
        for ((target,denoms) in listOf(6 to listOf(4,3,1),7 to listOf(4,3),5 to listOf(4,2),0 to listOf(4),10 to listOf(5,1))) {
            val frames = DedicatedGreedyCounterexamplesSceneBuilder.build(GreedyCounterexamplesTrace.createTrace(target,denoms)).frames
            for ((a,b) in frames.zipWithNext()) {
                when (counterMotionKind(a,b)) {
                    CounterMotionKind.TAKE -> {assertEquals(a.greedyCoins,b.greedyCoins.dropLast(1)); assertEquals(a.step.greedyRemaining-b.greedyCoins.last().value,b.step.greedyRemaining)}
                    CounterMotionKind.REVEAL -> {assertTrue(b.step.optimalExists); assertEquals(target,b.optimalCoins.sumOf { it.value }); assertEquals(a.greedyCoins,b.greedyCoins)}
                    null -> assertTrue(b.step.status in listOf(CounterexampleStatus.COMPARE_OPTIMAL,CounterexampleStatus.FINISHED))
                }
            }
        }
    }
    @Test fun recenteringCoinsRemainInsideTheirCardAndDoNotOverlap() {
        val scene = DedicatedGreedyCounterexamplesSceneBuilder.build(GreedyCounterexamplesTrace.createTrace())
        for (diameter in listOf(32f,48f,64f)) for (width in listOf(280f,420f,600f)) for (height in listOf(220f,400f)) {
            val layouts = scene.frames.map { GreedyCounterexamplesSceneLayout.calculate(scene,it,width,diameter,viewportHeight=height) }
            assertTrue(layouts.all { it.width == layouts.first().width && it.height == layouts.first().height })
            for (i in 1 until layouts.size) {
                if (counterMotionKind(scene.frames[i-1],scene.frames[i]) != CounterMotionKind.TAKE) continue
                val a = layouts[i-1]; val b = layouts[i]
                for (j in 0..100) {
                    val p=j/100f; val prior=a.greedyCoins.associateBy { it.id }
                    val visible=b.greedyCoins.mapNotNull { coin ->
                        val old=prior[coin.id]
                        if (old==null && counterNewAlpha(p)==0f) null else coin.circle.copy(x=counterMotionX(old?.circle?.x?:coin.circle.x,coin.circle.x,counterShiftProgress(p)))
                    }
                    assertTrue(visible.all { b.greedyCoinArea.contains(it) })
                    assertTrue(visible.zipWithNext().all { (left,right) -> left.right<=right.x+.0001f })
                }
            }
        }
    }
    @Test fun comparisonRevealIsSequentialAndCanonicalAtEndpoints() {
        for (count in 1..10) {
            for (i in 0 until count) {
                assertEquals(0f,counterRevealAlpha(i,count,0f)); assertEquals(1f,counterRevealAlpha(i,count,1f),.00001f)
            }
            for (j in 0..100) {
                val p=j/100f
                assertTrue((0 until count).map { counterRevealAlpha(it,count,p) }.zipWithNext().all { (a,b) -> a>=b })
            }
        }
        assertEquals(0f,counterNewAlpha(.45f)); assertEquals(1f,counterShiftProgress(.45f)); assertEquals(1f,counterNewAlpha(1f))
    }
}
