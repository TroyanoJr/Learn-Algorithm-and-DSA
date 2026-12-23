package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Same natural-height layout as Backtracking; preserve each branch decision and metadata. */
@Composable
internal fun BranchBoundResponsiveDetails(
    operationTitle: String,
    badge: String,
    metadata: String,
    explanation: String,
    stepIndex: Int,
    totalSteps: Int,
    completed: Boolean,
    accent: Color,
    sequence: List<VisualizerTimelineEntry>? = null
) = R1SearchDetailsPanel(operationTitle, badge, accent, metadata, explanation,
    stepIndex, totalSteps, completed, sequence)
