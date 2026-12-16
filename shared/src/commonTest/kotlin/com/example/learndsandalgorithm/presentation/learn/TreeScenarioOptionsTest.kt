package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TreeScenarioOptionsTest {
    @Test
    fun dropdownsRetainEveryScenarioExactlyOnce() {
        assertEquals(BstComparisonScenario.entries.toSet(), bstScenarioOptions.map { it.first }.toSet())
        assertEquals(BstComparisonScenario.entries.size, bstScenarioOptions.size)
        assertEquals(TraversalOrder.entries.toSet(), traversalOrderOptions.map { it.first }.toSet())
        assertEquals(TraversalOrder.entries.size, traversalOrderOptions.size)
        assertEquals(BstOpType.entries.toSet(), bstOperationOptions.map { it.first }.toSet())
        assertEquals(BstOpType.entries.size, bstOperationOptions.size)
        assertTrue((bstScenarioOptions.map { it.second } + traversalOrderOptions.map { it.second } +
            bstOperationOptions.map { it.second }).all { it.isNotBlank() })
    }
}
