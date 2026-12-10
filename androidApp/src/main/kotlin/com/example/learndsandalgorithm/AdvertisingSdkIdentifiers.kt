package com.example.learndsandalgorithm

/** Structural validation only. Valid identifiers do not authorize SDK use, prove ownership,
 * establish consent, or enable monetization. No default or production identifiers are supplied. */
internal data class AdvertisingSdkIdentifiers(
    val appId: String,
    val rewardedUnitId: String,
    val interstitialUnitId: String
) {
    init {
        val publisher = requireNotNull(APP.matchEntire(appId)) { "Invalid advertising application ID" }.groupValues[1]
        val rewardedPublisher = requireNotNull(UNIT.matchEntire(rewardedUnitId)) { "Invalid rewarded unit ID" }.groupValues[1]
        val interstitialPublisher = requireNotNull(UNIT.matchEntire(interstitialUnitId)) { "Invalid interstitial unit ID" }.groupValues[1]
        require(publisher == rewardedPublisher && publisher == interstitialPublisher) { "Advertising publisher mismatch" }
        require(rewardedUnitId != interstitialUnitId) { "Advertising unit IDs must be distinct" }
    }

    private companion object {
        val APP = Regex("ca-app-pub-([0-9]{16})~[0-9]{10}")
        val UNIT = Regex("ca-app-pub-([0-9]{16})/[0-9]{10}")
    }
}
