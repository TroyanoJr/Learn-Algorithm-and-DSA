package com.example.learndsandalgorithm.core.advertising

import kotlinx.serialization.Serializable

/** A callback is evidence, not authorization. IDs are bound before SDK presentation. */
@Serializable
enum class RewardProvenance { GOOGLE_REWARDED_SDK, GOOGLE_OFFICIAL_TEST_AD }

@Serializable
data class RewardEvidence(
    val presentationId: String,
    val sessionId: String,
    val eventId: String,
    val lessonId: String?,
    val earnedAtMillis: Long,
    val provenance: RewardProvenance
)
