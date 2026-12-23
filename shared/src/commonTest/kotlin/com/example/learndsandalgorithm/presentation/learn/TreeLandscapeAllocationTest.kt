package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TreeLandscapeAllocationTest {
    @Test fun aLargerSequenceCanvasCannotHideASmallerFrameClipping() {
        val smallClipped = TreeNaturalEnvelope(100f, 100f, 0f, 0f, 150f, 90f)
        val large = TreeNaturalEnvelope(300f, 100f, 0f, 0f, 250f, 90f)
        val sequence = TreeNaturalEnvelope(300f, 100f, 0f, 0f, 250f, 90f, listOf(smallClipped, large))
        assertNull(treeSceneScale(sequence, 100, 100))
        assertNotNull(treeSceneScale(sequence, 160, 100))
    }
    @Test fun completeTextCandidateSurvivesDownscalingAndInvalidGeometryDoesNot() {
        assertEquals(180, treeChooseCompleteDetails(180, 120, 0.6f, 0.8f))
        assertEquals(220, treeChooseCompleteDetails(180, 220, 0.6f, 0.6f))
        assertEquals(180, treeChooseCompleteDetails(180, 220, 0.6f, 0.5f))
        assertNull(treeChooseCompleteDetails(180, 220, null, 0.6f))
        assertNull(treeChooseCompleteDetails(180, 220, Float.NaN, 0.6f))
    }
    @Test fun fallbackKeepsSelectorAndDetailsSideBySideWheneverBothHaveSpace() {
        assertEquals(120, treeFallbackDetailsWidth(300, 120, 100))
        assertEquals(80, treeFallbackDetailsWidth(300, 160, 220))
        assertEquals(1, treeFallbackDetailsWidth(300, 0, 100))
        assertNull(treeFallbackDetailsWidth(300, 120, 300))
        assertNull(treeFallbackDetailsWidth(1, 1, 0))
    }

    @Test fun allThirteenProductionSequencesHaveMeasuredNaturalGeometry() {
        val fundamentals = TreeFundamentalsTrace.stepsForFundamentals()
        assertEquals(TreeConcept.entries.toSet(), fundamentals.map { it.concept }.toSet())
        val sequences = mutableListOf(TreeFundamentalsSceneBuilder.buildFundamentalsScenes(fundamentals))
        BstComparisonScenario.entries.forEach { scenario ->
            sequences += BstSceneBuilder.buildBstComparisonScenes(BinaryTreeBstTrace.stepsForScenario(scenario))
        }
        TraversalOrder.entries.forEach { order ->
            sequences += TreeTraversalSceneBuilder.buildTraversalScenes(TreeTraversalsTrace.stepsForOrder(order))
        }
        BstOpType.entries.forEach { operation ->
            sequences += BstSceneBuilder.buildBstOperationsScenes(BstOperationsTrace.stepsForOperation(operation))
        }
        assertEquals(13, sequences.size)
        sequences.forEachIndexed { index, scenes ->
            val bounds = assertNotNull(treeNaturalEnvelope(scenes, 1f) { text, badge ->
                (text.length * if (badge) 5 else 7) to if (badge) 9 else 12
            }, "sequence $index")
            assertTrue(bounds.canvasWidth > 0f && bounds.canvasHeight > 0f)
            assertTrue(bounds.right > bounds.left && bounds.bottom > bounds.top)
            scenes.forEach { scene ->
                if (!isFundamentalsGeneralTreeScene(scene)) {
                    val sub = scene.subScenes.first { it.subPaneId == "tree_traversal_tree" || it.type == StructureType.TREE }
                    val reference = if (sub.referenceConnections.isNotEmpty()) sub.copy(connections = sub.referenceConnections) else sub
                    val nodes = extractTraversalNodes(reference)
                    val natural = TreeSceneLayout.calculateLayout(nodes, 0f, 0f)
                    val viewport = TreeSceneLayout.calculateLayout(nodes, 800f, 600f)
                    assertEquals(natural.nodeBounds, viewport.nodeBounds)
                    assertEquals(natural.connectionLines, viewport.connectionLines)
                    assertTrue(viewport.requiredWidth >= natural.requiredWidth && viewport.requiredHeight >= natural.requiredHeight)
                } else {
                    val sub = scene.subScenes.first { it.subPaneId == "tree_fundamentals_tree" }
                    val layout = GeneralTreeSceneLayout.calculateLayout(sub)
                    assertTrue(bounds.canvasWidth >= layout.requiredWidth + 64f)
                    assertTrue(bounds.canvasHeight >= layout.requiredHeight + 32f)
                }
            }
        }
    }

    @Test fun candidateUsesCanvasFitAndRejectsGlyphsOutsideTheCanvas() {
        val envelope = TreeNaturalEnvelope(240f, 200f, 20f, 10f, 220f, 180f)
        assertEquals(1f, treeSceneScale(envelope, 300, 240))
        assertEquals(0.75f, treeSceneScale(envelope, 180, 200))
        assertEquals(0.5f, treeSceneScale(envelope, 300, 100))
        assertNull(treeSceneScale(envelope.copy(top = -1f), 300, 240))
        assertNull(treeSceneScale(envelope.copy(right = 301f), 300, 240))
        assertNull(treeSceneScale(envelope, 0, 100))
    }

    @Test fun unusuallyTallBadgeIsIncludedInNaturalBounds() {
        val scenes = TreeFundamentalsSceneBuilder.buildFundamentalsScenes(TreeFundamentalsTrace.stepsForFundamentals())
        val ordinary = assertNotNull(treeNaturalEnvelope(scenes, 1f) { _, badge -> 12 to if (badge) 9 else 12 })
        val tall = assertNotNull(treeNaturalEnvelope(scenes, 1f) { _, badge -> 12 to if (badge) 90 else 12 })
        assertTrue(tall.top < ordinary.top)
        assertNull(treeSceneScale(tall, 1000, 1000))
    }

    @Test fun productionSequencesRetainTheirStatefulEssentialData() {
        TreeFundamentalsTrace.stepsForFundamentals().forEach { step ->
            val text = treeFundamentalsDetails(step).joinToString("\n") { it.text }
            assertTrue(text.contains(treeFundamentalsConceptTitle(step.concept)))
            assertTrue(text.contains("Total Nodes = ${step.nodes.size}"))
            step.nodes.forEach { node -> assertTrue(text.contains("${node.id}: d${node.depth} · h${node.height}")) }
        }
        BstComparisonScenario.entries.forEach { scenario ->
            BinaryTreeBstTrace.stepsForScenario(scenario).forEach { step ->
                val text = binaryTreeBstDetails(step).joinToString("\n") { it.text }
                assertTrue(text.contains("BST ORDERING RULE"))
                step.violationMessage?.let { assertTrue(text.contains(it)) }
                if (scenario == BstComparisonScenario.BALANCED_VS_SKEWED) assertTrue(text.contains("1 → 2 → 3 → 4 → 5"))
            }
        }
        TraversalOrder.entries.forEach { order ->
            TreeTraversalsTrace.stepsForOrder(order).forEach { step ->
                val text = treeTraversalDetails(step).joinToString("\n") { it.text }
                assertTrue(text.contains("Visited: ${step.visitedNodes.size} / 7"))
                assertTrue(text.contains(step.visitedNodes.takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: "No nodes visited yet"))
                if (order == TraversalOrder.LEVEL_ORDER)
                    assertTrue(text.contains(step.queueValues.takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: "Queue empty"))
            }
        }
        BstOpType.entries.forEach { operation ->
            BstOperationsTrace.stepsForOperation(operation).forEach { step ->
                val text = bstOperationsDetails(step).joinToString("\n") { it.text }
                assertTrue(text.contains("TARGET ${step.targetVal}"))
                assertTrue(text.contains("O(h + 1) · BALANCED O(log N) · SKEWED O(N)"))
                assertTrue(text.contains("INSPECTING:"))
                step.successorVal?.let { assertTrue(text.contains("SUCCESSOR: $it")) }
            }
        }
    }
}
