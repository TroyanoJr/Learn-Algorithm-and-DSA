package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AdFormat { REWARDED, INTERSTITIAL }
enum class AdAvailability { DISABLED, UNAVAILABLE, LOADING, READY }
enum class AdRequestResult { DISABLED, UNAVAILABLE }
enum class CommercialEntitlement { VERIFIED_PREMIUM, VERIFIED_NON_PREMIUM, UNKNOWN }
enum class AdvertisingConfiguration { DISABLED, ENABLED }
enum class AdvertisingPlatform { SUPPORTED, UNSUPPORTED }
enum class AdvertisingConsent { GRANTED, DENIED, UNKNOWN }
enum class FullscreenOperation { REWARDED, INTERSTITIAL, CONSENT, PRIVACY_OPTIONS }

/** A future billing adapter must supply verified commercial entitlement independently of the
 * development Boolean premium provider, which is not proof of non-premium status. */
fun interface CommercialEntitlementProvider {
    suspend fun entitlement(): CommercialEntitlement
}

/** No result represents a reward or a successful presentation in this foundation. */
interface AdvertisingGateway {
    fun availability(format: AdFormat): AdAvailability
    suspend fun present(format: AdFormat): AdRequestResult
}

object DisabledAdvertisingGateway : AdvertisingGateway {
    override fun availability(format: AdFormat) = AdAvailability.DISABLED
    override suspend fun present(format: AdFormat) = AdRequestResult.DISABLED
}

/** Process-local ownership only; persistent reward sessions remain the repository's concern. */
class FullscreenGate {
    class Token internal constructor(val operation: FullscreenOperation)
    private val mutex = Mutex()
    private var owner: Token? = null

    suspend fun tryAcquire(operation: FullscreenOperation): Token? = mutex.withLock {
        if (owner != null) null else Token(operation).also { owner = it }
    }

    suspend fun release(token: Token): Boolean = mutex.withLock {
        if (owner !== token) false else { owner = null; true }
    }

    suspend fun isAvailable(): Boolean = mutex.withLock { owner == null }
}

enum class AdvertisingEligibility { PERMITTED, CONFIGURATION_DISABLED, PLATFORM_UNSUPPORTED, CONSENT_NOT_GRANTED, ENTITLEMENT_UNVERIFIED, FULLSCREEN_BUSY }

/** An eligibility snapshot, not authorization to present. Revalidate when presenting later. */
class AdvertisingCoordinator(
    private val configuration: AdvertisingConfiguration,
    private val platform: AdvertisingPlatform,
    private val consent: AdvertisingConsent,
    private val entitlementProvider: CommercialEntitlementProvider,
    private val fullscreen: FullscreenGate
) {
    suspend fun eligibility(): AdvertisingEligibility {
        if (configuration != AdvertisingConfiguration.ENABLED) return AdvertisingEligibility.CONFIGURATION_DISABLED
        if (platform != AdvertisingPlatform.SUPPORTED) return AdvertisingEligibility.PLATFORM_UNSUPPORTED
        if (consent != AdvertisingConsent.GRANTED) return AdvertisingEligibility.CONSENT_NOT_GRANTED
        val entitlement = try { entitlementProvider.entitlement() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { CommercialEntitlement.UNKNOWN }
        if (entitlement != CommercialEntitlement.VERIFIED_NON_PREMIUM) return AdvertisingEligibility.ENTITLEMENT_UNVERIFIED
        if (!fullscreen.isAvailable()) return AdvertisingEligibility.FULLSCREEN_BUSY
        return AdvertisingEligibility.PERMITTED
    }
}

/** One graph per application container. No SDK, platform handle, or coroutine scope is owned. */
class AdvertisingFoundation {
    val fullscreen = FullscreenGate()
    val gateway: AdvertisingGateway = DisabledAdvertisingGateway
    val entitlementProvider = CommercialEntitlementProvider { CommercialEntitlement.UNKNOWN }
    val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.DISABLED,
        AdvertisingPlatform.UNSUPPORTED, AdvertisingConsent.UNKNOWN,
        entitlementProvider, fullscreen)
}
