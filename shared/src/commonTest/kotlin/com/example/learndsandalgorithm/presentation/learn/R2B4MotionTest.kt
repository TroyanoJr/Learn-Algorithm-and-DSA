package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNotNull

class R2B4MotionTest {
    private fun sub(s: VisualizationScene, id: String) = s.subScenes.first { it.subPaneId == id }
    private fun inside(p: Point2D, d: Rect2D, half: Float) = p.x-half >= d.left-.01f && p.x+half <= d.right+.01f && p.y-half >= d.top-.01f && p.y+half <= d.bottom+.01f
    private fun avoids(p: Point2D, r: Rect2D, half: Float) = p.x+half <= r.left+.01f || p.x-half >= r.right-.01f || p.y+half <= r.top+.01f || p.y-half >= r.bottom-.01f

    @Test fun dfsBacktracksAlongExistingBranchesForAllOrders() {
        for (order in listOf(TraversalOrder.PRE_ORDER,TraversalOrder.IN_ORDER,TraversalOrder.POST_ORDER)) {
            val scenes = TreeTraversalSceneBuilder.buildTraversalScenes(TreeTraversalsTrace.stepsForOrder(order))
            for (i in 1 until scenes.lastIndex) {
                val old = sub(scenes[i-1],"tree_traversal_tree")
                val next = sub(scenes[i],"tree_traversal_tree")
                val plan = assertNotNull(b4TreeTeaching(old,next,R2B4TreeMotion.DFS))
                val edges = next.connections.map { e -> setOf(next.entities.first { it.visualKey == e.fromVisualKey }.slotKey,next.entities.first { it.visualKey == e.toVisualKey }.slotKey) }
                assertTrue(plan.slots.isNotEmpty())
                assertTrue(plan.slots.zipWithNext().all { (a,b) -> setOf(a,b) in edges })
                assertEquals(next.entities.single { it.visualState==EntityVisualState.ACTIVE }.slotKey,plan.slots.last())
                assertEquals(null,b4TreeTeaching(old,next,null))
            }
        }
        val pre = TreeTraversalSceneBuilder.buildTraversalScenes(TreeTraversalsTrace.stepsForOrder(TraversalOrder.PRE_ORDER))
        assertEquals(listOf("tree_slot:N4","tree_slot:N3","tree_slot:N5","tree_slot:N7"),b4TreeTeaching(pre[4].subScenes.first(),pre[5].subScenes.first(),R2B4TreeMotion.DFS)?.slots)
    }

    @Test fun successorSearchAndCopyKeepSourceAndTargetIdentities() {
        val scenes = BstSceneBuilder.buildBstOperationsScenes(BstOperationsTrace.stepsForOperation(BstOpType.DELETE_CASE_3_TWO_CHILDREN))
        val search = assertNotNull(b4TreeTeaching(scenes[0].subScenes.first(),scenes[1].subScenes.first(),R2B4TreeMotion.SUCCESSOR))
        assertEquals(listOf("tree_slot:N10","tree_slot:N15","tree_slot:N12"),search.slots)
        val copy = assertNotNull(b4TreeTeaching(scenes[1].subScenes.first(),scenes[2].subScenes.first(),R2B4TreeMotion.SUCCESSOR))
        assertEquals("node:N12",copy.copySource?.elementId);assertEquals("node:N10",copy.copyTarget?.elementId)
        assertEquals("12",copy.copySource?.dataValue);assertEquals("12",copy.copyTarget?.dataValue)
        assertEquals("10",scenes[1].subScenes.first().entities.first { it.elementId=="node:N10" }.dataValue)
        assertEquals(null,b4TreeTeaching(scenes[2].subScenes.first(),scenes[3].subScenes.first(),R2B4TreeMotion.SUCCESSOR))
        val layout = TreeSceneLayout.calculateLayout(listOf(TraversalNode("N10",10,"N5","N15"),TraversalNode("N5",5),TraversalNode("N15",15,"N12","N20"),TraversalNode("N12",12),TraversalNode("N20",20)),0f,0f)
        val from = layout.nodeBounds.getValue("tree_slot:N12").center;val to=layout.nodeBounds.getValue("tree_slot:N10").center
        val domain=Rect2D(0f,0f,layout.requiredWidth,layout.requiredHeight)
        val stationary=layout.nodeBounds.filterKeys { it !in setOf("tree_slot:N12","tree_slot:N10") }.values.toList()
        val route=b4SafeRoute(from,to,domain,stationary,11f)
        assertTrue(route.isNotEmpty(),"Successor route must exist at natural size")
        for (i in 0..100) { val at=assertNotNull(b4PointAlong(route,i/100f));assertTrue(inside(at,domain,11f));assertTrue(stationary.all { avoids(at,it,11f) }) }
    }

    @Test fun heapSortComparisonsAndSwapsAreIndividualAndSuffixNeverChanges() {
        for (input in listOf(emptyList(),listOf(1),listOf(4,1,3,2),listOf(1,5,5,5),listOf(-3,4,0,-3,8,2))) {
            val steps=HeapSortTrace.stepsForHeapSort(input)
            for (i in 1..steps.lastIndex) {
                val a=steps[i-1];val b=steps[i]
                assertTrue(b.heapBoundaryIndex <= a.heapBoundaryIndex)
                assertEquals(a.array.drop(a.heapBoundaryIndex+1),b.array.drop(a.heapBoundaryIndex+1))
                if (b.event==HeapSortEvent.BUILD_COMPARE || b.event==HeapSortEvent.SIFT_COMPARE) {
                    assertEquals(a.array,b.array);assertEquals(null,b.swappedIndices)
                    val parent=assertNotNull(b.currentRootIndex);val child=assertNotNull(b.largerChildIndex)
                    assertTrue(child in listOf(parent*2+1,parent*2+2));assertTrue(child<=b.heapBoundaryIndex)
                }
                val swap=b.swappedIndices
                if(swap!=null) {val expected=a.array.toMutableList();val tmp=expected[swap.first];expected[swap.first]=expected[swap.second];expected[swap.second]=tmp;assertEquals(expected,b.array)} else assertEquals(a.array,b.array)
                assertTrue(b.buildSwaps.isEmpty())
            }
            assertEquals(input.sorted(),steps.last().array);assertEquals(-1,steps.last().heapBoundaryIndex)
        }
    }

    @Test fun defaultSortValueRoutesAvoidAllOccupiedCellsAndNodes() {
        val steps=HeapSortTrace.stepsForHeapSort(); val scenes=HeapSceneBuilder.buildSortScenes(steps)
        for(width in listOf(160f,240f,320f,480f)) for(half in listOf(11f,13f)) {
            val layout=HeapSceneLayout.calculateLayout(4,4,width,220f)
            for(i in 1..steps.lastIndex) if(steps[i].swappedIndices!=null) {
                for(id in listOf("heap_tree","heap_array")) {
                    val a=sub(scenes[i-1],id).entities; val b=sub(scenes[i],id).entities
                    val bounds=if(id=="heap_tree")layout.treeNodeBounds else layout.arrayCellBounds
                    val domain=if(id=="heap_tree")b4HeapTreeDomain(layout) else b4HeapArrayDomain(layout)
                    val plan=assertNotNull(b4SwapPlan(a,b,bounds,domain,half),"$id step $i width $width half $half")
                    val stationary=a.filter { it.elementId !in plan.movingIds }.map { bounds.getValue(it.slotKey) }
                    for(j in 0..100) {
                        val tokens=plan.tokens(j/100f).filter { it.alpha>0f }
                        assertTrue(tokens.all { inside(it.center,domain,half) && stationary.all { r -> avoids(it.center,r,half) } },"$id step $i fraction $j")
                        if(tokens.size==2){val x=tokens[0].center;val y=tokens[1].center;assertTrue(kotlin.math.abs(x.x-y.x)>=2*half-.01f || kotlin.math.abs(x.y-y.y)>=2*half-.01f,"Tokens overlap $id $i $j")}
                    }
                }
            }
        }
    }

    @Test fun extractionSavesMinimumBeforeMovingLastAndKeepsItOutsideLiveHeap() {
        val scenes=HeapSceneBuilder.buildExtractScenes(HeapExtractSiftDownTrace.stepsForExtract())
        for(width in listOf(160f,240f,320f,480f)) for(half in listOf(11f,13f)) {
            val layout=HeapSceneLayout.calculateLayout(7,7,width,220f)
            val old=sub(scenes[0],"heap_tree").entities;val next=sub(scenes[1],"heap_tree").entities
            val plan=assertNotNull(b4ExtractionTreePlan(old,next,layout,half),"width $width half $half")
            val saved=assertNotNull(b4SavedMinCenter(layout,7))
            assertEquals("1",plan.first.dataValue);assertEquals("3",plan.second?.dataValue)
            assertEquals(saved,plan.tokens(.5f).first().center)
            assertEquals(layout.treeNodeBounds.getValue("tree_slot:6").center,plan.tokens(.5f)[1].center)
            assertEquals(layout.treeNodeBounds.getValue("tree_slot:0").center,plan.tokens(1f)[1].center)
            val stationary=old.filter { it.elementId !in plan.movingIds }.map { layout.treeNodeBounds.getValue(it.slotKey) }
            for(i in 0..100) {
                val tokens=plan.tokens(i/100f)
                assertTrue(tokens.all { inside(it.center,b4HeapTreeDomain(layout),half) && stationary.all { r -> avoids(it.center,r,half) } })
                val x=tokens[0].center;val y=tokens[1].center
                assertTrue(kotlin.math.abs(x.x-y.x)>=2*half-.01f || kotlin.math.abs(x.y-y.y)>=2*half-.01f)
            }
            val arrayOld=sub(scenes[0],"heap_array").entities; val arrayNew=sub(scenes[1],"heap_array").entities
            assertNotNull(b4SwapPlan(arrayOld,arrayNew,layout.arrayCellBounds,b4HeapArrayDomain(layout),half))
        }
        val singleton=HeapSceneBuilder.buildExtractScenes(HeapExtractSiftDownTrace.stepsForExtract(listOf(7)))
        val layout=HeapSceneLayout.calculateLayout(1,1,160f,220f)
        assertNotNull(b4ExtractionTreePlan(singleton[0].subScenes.first().entities,singleton[1].subScenes.first().entities,layout,11f))
    }
}
