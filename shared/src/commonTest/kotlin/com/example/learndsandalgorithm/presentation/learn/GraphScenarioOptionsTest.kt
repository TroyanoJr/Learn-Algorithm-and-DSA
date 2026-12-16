package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphScenarioOptionsTest {
    @Test
    fun dropdownsRetainAllScenariosExactlyOnce() {
        assertEquals(GraphConceptTopic.entries.toSet(), graphFundamentalsOptions.map { it.first }.toSet())
        assertEquals(GraphConceptTopic.entries.size, graphFundamentalsOptions.size)
        assertEquals(RepresentationView.entries.toSet(), graphRepresentationOptions.map { it.first }.toSet())
        assertEquals(RepresentationView.entries.size, graphRepresentationOptions.size)
        assertEquals(ComponentCycleTopic.entries.toSet(), graphComponentOptions.map { it.first }.toSet())
        assertEquals(ComponentCycleTopic.entries.size, graphComponentOptions.size)
        assertTrue((graphFundamentalsOptions.map { it.second } + graphRepresentationOptions.map { it.second } +
            graphComponentOptions.map { it.second }).all { it.isNotBlank() })
    }
}
