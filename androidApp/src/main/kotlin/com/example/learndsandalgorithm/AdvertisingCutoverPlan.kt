package com.example.learndsandalgorithm

import org.json.JSONObject

internal enum class AdvertisingCutoverSource {
    VERIFIED_FRESH_INSTALL,
    VERIFIED_LEGACY_POLICY,
    EXPLICIT_DEBUG_CLEAN,
    LOCAL_COMMERCIAL_EPOCH
}

internal enum class AdvertisingCutoverStage {
    PLANNED,
    PRACTICE_INITIALIZED,
    REWARDED_INITIALIZED,
    INTERSTITIAL_INITIALIZED,
    COMPLETED
}

/**
 * Durable migration intent, not independent proof of provenance.
 * Recorded stages must be checked against actual durable records.
 */
internal data class AdvertisingCutoverPlan(
    val version: Int = 1,
    val planId: String,
    val source: AdvertisingCutoverSource,
    val practiceBaseline: Long,
    val rewardedBaseline: Long,
    val interstitialBaseline: Long,
    val policyFingerprint: String?,
    val stage: AdvertisingCutoverStage =
        AdvertisingCutoverStage.PLANNED
) {
    init {
        require(version == 1)

        require(planId.length == 32)
        require(planId.all {
            it in '0'..'9' || it in 'a'..'f'
        })

        require(practiceBaseline in 0 until Long.MAX_VALUE)
        require(rewardedBaseline in 0 until Long.MAX_VALUE)
        require(interstitialBaseline in 0 until Long.MAX_VALUE)

        when (source) {
            AdvertisingCutoverSource.VERIFIED_FRESH_INSTALL,
            AdvertisingCutoverSource.EXPLICIT_DEBUG_CLEAN,
            AdvertisingCutoverSource.LOCAL_COMMERCIAL_EPOCH -> {
                require(practiceBaseline == 0L)
                require(rewardedBaseline == 0L)
                require(interstitialBaseline == 0L)
                require(policyFingerprint == null)
            }

            AdvertisingCutoverSource.VERIFIED_LEGACY_POLICY -> {
                val fingerprint = requireNotNull(policyFingerprint)

                require(fingerprint.length == 64)
                require(fingerprint.all {
                    it in '0'..'9' || it in 'a'..'f'
                })
            }
        }
    }

    fun advance(
        next: AdvertisingCutoverStage
    ): AdvertisingCutoverPlan {
        require(next.ordinal == stage.ordinal + 1)
        return copy(stage = next)
    }
}

internal object AdvertisingCutoverPlanCodec {

    private val expectedFields = setOf(
        "version",
        "planId",
        "source",
        "practiceBaseline",
        "rewardedBaseline",
        "interstitialBaseline",
        "policyFingerprint",
        "stage"
    )

    fun encode(plan: AdvertisingCutoverPlan): String =
        JSONObject().apply {
            put("version", plan.version)
            put("planId", plan.planId)
            put("source", plan.source.name)
            put("practiceBaseline", plan.practiceBaseline)
            put("rewardedBaseline", plan.rewardedBaseline)
            put("interstitialBaseline", plan.interstitialBaseline)
            put(
                "policyFingerprint",
                plan.policyFingerprint ?: JSONObject.NULL
            )
            put("stage", plan.stage.name)
        }.toString()

    fun decode(record: String): AdvertisingCutoverPlan? {
        return try {
            val json = JSONObject(record)
            require(json.keys().asSequence().toSet() == expectedFields)

            val version = exactLong(json, "version")
            require(version == 1L)

            AdvertisingCutoverPlan(
                version = version.toInt(),
                planId = exactString(json, "planId"),
                source = AdvertisingCutoverSource.valueOf(
                    exactString(json, "source")
                ),
                practiceBaseline = exactLong(
                    json, "practiceBaseline"
                ),
                rewardedBaseline = exactLong(
                    json, "rewardedBaseline"
                ),
                interstitialBaseline = exactLong(
                    json, "interstitialBaseline"
                ),
                policyFingerprint =
                    if (json.isNull("policyFingerprint")) {
                        null
                    } else {
                        exactString(json, "policyFingerprint")
                    },
                stage = AdvertisingCutoverStage.valueOf(
                    exactString(json, "stage")
                )
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun exactString(
        json: JSONObject,
        key: String
    ): String {
        val value = json.get(key)
        require(value is String)
        return value
    }

    private fun exactLong(
        json: JSONObject,
        key: String
    ): Long {
        return when (val value = json.get(key)) {
            is Int -> value.toLong()
            is Long -> value
            else -> error("Invalid integer field: $key")
        }
    }
}
