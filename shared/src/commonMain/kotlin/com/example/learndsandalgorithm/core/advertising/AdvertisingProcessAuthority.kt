package com.example.learndsandalgorithm.core.advertising

/** Process-scoped evidence. Null never authorizes recovery of a legacy record. */
interface AdvertisingProcessAuthority {
    val currentIdentity: String?
    fun verifiesPreviousOwner(identity: String): Boolean
}
