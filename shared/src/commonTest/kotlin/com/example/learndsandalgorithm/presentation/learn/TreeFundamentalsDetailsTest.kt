package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals

class TreeFundamentalsDetailsTest {
    @Test fun compactSummaryRetainsEveryNodeMeasurementAndRoleAtEveryStep() {
        TreeFundamentalsTrace.stepsForFundamentals().forEach { step ->
            val entries = treeFundamentalsNodeSummary(step).split(" | ")
            assertEquals(step.nodes.size, entries.size)
            step.nodes.zip(entries).forEach { (node, entry) ->
                assertEquals("${node.id}: d${node.depth} · h${node.height}" +
                    (if (node.parentId == null) " · Root" else "") +
                    (if (node.isLeaf) " · Leaf" else ""), entry)
            }
        }
    }
}
