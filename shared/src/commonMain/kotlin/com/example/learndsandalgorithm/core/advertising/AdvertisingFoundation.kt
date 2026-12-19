package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AdFormat { REWARDED, INTERSTITIAL }
enum class AdAvailability { DISABLED, UNAVAILABLE, LOADING, READY }
enum class AdRequestResult { DISABLED, UNAVAILABLE }
enum class CommercialEntitlement { VERIFIED_PREMIUM, VERIFIED_NON_PREMIUM, UNKNOWN }
enum class AdvertisingConfiguration { DISABLED, ENABLED }
enum class AdvertisingPlatform { SUPPORTED, UNSUPPORTED }
/** Request permission only. GRANTED does not mean consent to personalized ads. */
enum class AdvertisingConsent { GRANTED, DENIED, UNKNOWN }
enum class FullscreenOperation { REWARDED, INTERSTITIAL, CONSENT, PRIVACY_OPTIONS, PURCHASE }

/** A future billing adapter must supply verified commercial entitlement independently of the
 * development Boolean premium provider, which is not proof of non-premium status. */
fun interface CommercialEntitlementProvider {
    suspend fun entitlement(): CommercialEntitlement
}

fun interface AdvertisingConsentProvider {
    suspend fun requestPermission(): AdvertisingConsent
}

/** In-memory observation of the platform's current ad request permission. */
class AdvertisingPermissionState : AdvertisingConsentProvider {
    private val mutablePermission = MutableStateFlow(AdvertisingConsent.UNKNOWN)
    val permission = mutablePermission.asStateFlow()
    private val operationalPermission = MutableStateFlow(AdvertisingConsent.UNKNOWN)
    private val invocationLock = ReentrantMonitor()
    fun update(permission: AdvertisingConsent, requiredFormPending: Boolean = false) {
        withMonitor(invocationLock) {
            operationalPermission.value = if (requiredFormPending) AdvertisingConsent.UNKNOWN else permission
            mutablePermission.value = permission
        }
    }
    override suspend fun requestPermission() = operationalPermission.value

    /** Only the short final invocation belongs here; updates serialize with this action. */
    fun runIfPermitted(action: () -> Unit): Boolean = withMonitor(invocationLock) {
        if (operationalPermission.value != AdvertisingConsent.GRANTED) false else { action(); true }
    }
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

/** Process-owned observer; callbacks must be nonblocking and must not acquire the gate. */
interface FullscreenBoundaryObserver {
    fun changed(occupied: Boolean)
    fun observationLost()
}

/** Process-local ownership only; persistent reward sessions remain the repository's concern. */
class FullscreenGate {
    class Token internal constructor(val operation: FullscreenOperation)
    private val mutex = Mutex()
    private var owner: Token? = null
    private var observer: FullscreenBoundaryObserver? = null
    private var observerClaimed = false
    private fun notifyBoundary(occupied: Boolean) {
        val current = observer ?: return
        try { current.changed(occupied) }
        catch (_: Exception) {
            observer = null
            try { current.observationLost() } catch (_: Exception) { }
        }
    }

    /** One process-lifetime observation stream, including the current gate state. */
    suspend fun observe(boundaries: FullscreenBoundaryObserver): Boolean = mutex.withLock {
        if (observer === boundaries) true else if (observerClaimed) false else {
            observerClaimed = true
            observer = boundaries
            notifyBoundary(owner != null)
            observer === boundaries
        }
    }

    suspend fun tryAcquire(operation: FullscreenOperation): Token? = mutex.withLock {
        if (owner != null) null else Token(operation).also { owner = it; notifyBoundary(true) }
    }

    suspend fun release(token: Token): Boolean = mutex.withLock {
        if (owner !== token) false else { owner = null; notifyBoundary(false); true }
    }

    suspend fun isAvailable(): Boolean = mutex.withLock { owner == null }

    /** The action must be short and non-suspending; ownership cannot change during it. */
    internal suspend fun runIfAvailable(action: () -> Unit): Boolean = mutex.withLock {
        if (owner != null) false else { action(); true }
    }

    /** Never waits at an invocation boundary; a competing owner or release fails closed. */
    internal fun tryRunIfOwned(token: Token, action: () -> Unit): Boolean {
        if (!mutex.tryLock()) return false
        return try {
            if (owner !== token) false else { action(); true }
        } finally { mutex.unlock() }
    }

    /** A presenter can revalidate without treating its own token as a competing operation. */
    suspend fun isAvailableTo(token: Token?): Boolean = mutex.withLock {
        if (token == null) owner == null else owner === token
    }
}

enum class AdvertisingEligibility { PERMITTED, CONFIGURATION_DISABLED, PLATFORM_UNSUPPORTED, CONSENT_NOT_GRANTED, ENTITLEMENT_UNVERIFIED, FULLSCREEN_BUSY }

/** A point-in-time snapshot, not atomic authorization to initialize, load, or present ads. */
class AdvertisingCoordinator(
    private val configuration: AdvertisingConfiguration,
    private val platform: AdvertisingPlatform,
    private val consent: AdvertisingConsent,
    private val entitlementProvider: CommercialEntitlementProvider,
    private val fullscreen: FullscreenGate,
    private val consentProvider: AdvertisingConsentProvider = AdvertisingConsentProvider { consent }
) {
    internal fun sharesFullscreenGate(gate: FullscreenGate): Boolean = fullscreen === gate

    suspend fun eligibility(ownedToken: FullscreenGate.Token? = null): AdvertisingEligibility {
        if (configuration != AdvertisingConfiguration.ENABLED) return AdvertisingEligibility.CONFIGURATION_DISABLED
        if (platform != AdvertisingPlatform.SUPPORTED) return AdvertisingEligibility.PLATFORM_UNSUPPORTED
        val permission = try { consentProvider.requestPermission() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { AdvertisingConsent.UNKNOWN }
        if (permission != AdvertisingConsent.GRANTED) return AdvertisingEligibility.CONSENT_NOT_GRANTED
        val entitlement = try { entitlementProvider.entitlement() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { CommercialEntitlement.UNKNOWN }
        if (entitlement != CommercialEntitlement.VERIFIED_NON_PREMIUM) return AdvertisingEligibility.ENTITLEMENT_UNVERIFIED
        if (ownedToken != null && ownedToken.operation != FullscreenOperation.REWARDED &&
            ownedToken.operation != FullscreenOperation.INTERSTITIAL) return AdvertisingEligibility.FULLSCREEN_BUSY
        if (!fullscreen.isAvailableTo(ownedToken)) return AdvertisingEligibility.FULLSCREEN_BUSY
        val finalPermission = try { consentProvider.requestPermission() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { AdvertisingConsent.UNKNOWN }
        if (finalPermission != AdvertisingConsent.GRANTED) return AdvertisingEligibility.CONSENT_NOT_GRANTED
        return AdvertisingEligibility.PERMITTED
    }
}

/** One graph per application container. No SDK, platform handle, or coroutine scope is owned. */
class AdvertisingFoundation {
    val fullscreen = FullscreenGate()
    val requestPermission = AdvertisingPermissionState()
    val gateway: AdvertisingGateway = DisabledAdvertisingGateway
    val entitlementProvider = CommercialEntitlementProvider { CommercialEntitlement.UNKNOWN }
    val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.DISABLED,
        AdvertisingPlatform.UNSUPPORTED, AdvertisingConsent.UNKNOWN,
        entitlementProvider, fullscreen, requestPermission)
}
