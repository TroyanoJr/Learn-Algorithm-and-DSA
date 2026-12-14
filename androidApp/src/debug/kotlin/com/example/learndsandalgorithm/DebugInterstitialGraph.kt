package com.example.learndsandalgorithm

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.domain.model.Question
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Advances only the supplied isolated clock and leaves authorization to the real loader. */
internal suspend fun prepareDebugInterstitial(
    policy: InterstitialPolicy,
    advance: suspend (Long) -> Boolean,
    load: suspend () -> Unit
): Boolean {
    val snapshot = policy.snapshot() ?: return false
    val amount = maxOf((snapshot.intervalMillis - snapshot.activeMillis).coerceAtLeast(0L),
        snapshot.rewardedCooldownRemainingMillis)
    if (!advance(amount)) return false
    load()
    return true
}

/** Process-local test graph. It does not use Billing or normal advertising storage. */
internal class DebugInterstitialGraph(context: Context, environment: MonetizationDebugEnvironment) {
    private val app = context.applicationContext
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val foundation = DebugConsentProcess.foundation
    private val sdk = debugAdvertisingProcess(app)
    private val onMain = { Looper.myLooper() == Looper.getMainLooper() }
    private val mutableActive = MutableStateFlow(false)
    private var policyReference: InterstitialPolicy? = null
    val clock = DebugInterstitialClock()
    val container = AppContainer(environment.storage, true, environment.clock, environment.premium,
        advertisingOverride = foundation)
    private val authority: AndroidAdInvocationAuthority<ComponentActivity> = AndroidAdInvocationAuthority(foundation, { policyReference },
        { DebugConsentProcess.controller(app).canRequestNow() }, DebugConsentProcess::host, onMain,
        verifiedProvider = CommercialEntitlementProvider {
            if (environment.premium.unavailable) CommercialEntitlement.UNKNOWN
            else if (environment.premium.enabled) CommercialEntitlement.VERIFIED_PREMIUM
            else CommercialEntitlement.VERIFIED_NON_PREMIUM
        }, verifiedNonPremiumNow = { !environment.premium.enabled && !environment.premium.unavailable })
    private val advertising = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
        AdvertisingConsent.UNKNOWN, authority.entitlementProvider, foundation.fullscreen, foundation.requestPermission)
    private val initialized = { sdk.initializer.state() == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED }
    private val controller = FullscreenAdController(advertising, foundation.fullscreen, initialized,
        DebugConsentProcess::host, GoogleInterstitialBackend(), main, SystemClock::elapsedRealtime, AdFormat.INTERSTITIAL,
        authorizeLoad = { action ->
            val host = DebugConsentProcess.host()
            host != null && mutableActive.value && authority.runRewarded(host,
                { mutableActive.value && DebugConsentProcess.host() === host }, action)
        }, autoReload = { mutableActive.value })
    val adState = controller.state
    private val gateway = PolicyInterstitialGateway(controller, authority, onMain,
        onResolved = { main.launch { controller.load() } })
    private val lessonIds = MutableStateFlow<Set<String>>(emptySet())
    private val questionCatalog = MutableStateFlow<Map<String, Question>>(emptyMap())
    private val questionValid: (String) -> Boolean = { it in questionCatalog.value }
    private val verifier = DebugPracticeEvidenceVerifier(environment, authority, container.questionAccessResolver) { questionCatalog.value }
    private val accounting = DebugInterstitialAccounting(clock, advertising, foundation.fullscreen,
        InterstitialReadinessSource { InterstitialReadiness(initialized(), DebugConsentProcess.host() != null, gateway.ready()) },
        PolicyQuestionValidator(questionValid), PolicyLessonValidator { it in lessonIds.value }, verifier)
    val policy = accounting.policy
    val rewardedTracking = accounting.rewardedTracking
    val lessons = LearnCompletionBridge(container.lessonAccessService, policy, worker)
    private val mutablePracticeDecision = MutableStateFlow("No Practice decision yet")
    val practiceDecision = mutablePracticeDecision.asStateFlow()
    val interstitial = LearnInterstitialProcess(main, container.lessonAccessService, lessons, policy, gateway,
        accounting.interstitialSequences, practiceDiagnostic = { mutablePracticeDecision.value = it })
    val practiceBridge = PracticeCompletionBridge(policy, accounting.practiceJournal)
    private val tracker = accounting.practiceJournal.newTracker(questionValid)
    val practiceDispatcher = PracticeAttemptDispatcher(worker, accounting.practiceJournal.eventDelegate(questionValid),
        practiceBridge, tracker, PracticeEventClock { SystemClock.elapsedRealtime() })
    private val recoveringIdentity = RecoveringPracticeAttemptIdentitySource(practiceDispatcher, practiceBridge, accounting.practiceJournal)
    val practiceIdentity = PracticeAttemptIdentitySource { withTimeoutOrNull(100L) { recoveringIdentity.next() } }
    private val mutableObservationReliable = MutableStateFlow(true)
    val observationReliable = mutableObservationReliable.asStateFlow()
    val boundaries = AdvertisingLifecycleBoundaries(policy, clock, practiceDispatcher, worker, initiallyPaused = true,
        onObservationLost = { mutableObservationReliable.value = false })
    private val mutableCatalogReady = MutableStateFlow(false)
    val catalogReady = mutableCatalogReady.asStateFlow()
    val active = mutableActive.asStateFlow()
    private var activationAttempted = false
    val needsDeactivation get() = mutableActive.value || activationAttempted
    private val timeControl = Mutex()

    init {
        policyReference = policy
        main.launch {
            sdk.initializer.observedState.collect { state ->
                if (mutableActive.value && state == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED) controller.load()
            }
        }
        worker.launch {
            try {
                val content = container.contentRepository
                val topics = content.getTopics()
                val lessons = topics.flatMap { content.getLessonsByTopic(it.id) }
                val questions = (topics.flatMap { content.getQuestionsByTopic(it.id) } +
                    lessons.flatMap { content.getQuestionsByLessonId(it.id) }).associateBy { it.id }
                if (lessons.isNotEmpty() && questions.isNotEmpty()) {
                    lessonIds.value = lessons.map { it.id }.toSet()
                    questionCatalog.value = questions
                    mutableCatalogReady.value = true
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { /* Missing catalog data never authorizes a presentation. */ }
        }
    }

    /** A missing lifecycle observation or catalog cannot authorize the isolated graph. */
    suspend fun activate(): Boolean {
        if (mutableActive.value) return boundaries.observationIsReliable()
        if (!mutableCatalogReady.value || !boundaries.observationIsReliable() || !foundation.fullscreen.isAvailable()) return false
        activationAttempted = true
        if (boundaries.activate() != LifecycleActivation.READY) return false
        mutableActive.value = true
        activationAttempted = false
        main.launch { controller.load() }
        return true
    }

    suspend fun deactivate(): Boolean {
        if (!needsDeactivation) return true
        val paused = boundaries.pause()
        if (paused) { mutableActive.value = false; activationAttempted = false }
        return paused
    }

    /** This is an admission check, not proof that an unresolved operation has ended. */
    suspend fun safeForModeChange(): Boolean {
        return try {
            if (interstitial.hasPendingOpportunity() || !foundation.fullscreen.isAvailable() || !lessons.awaitPreviousEvents() ||
                !practiceDispatcher.awaitPreviousEvents()) return false
            val snapshot = policy.snapshot() ?: return false
            snapshot.unresolvedPresentation == null && snapshot.unresolvedRewarded == 0 &&
                !snapshot.rewardedTrackingUncertain && accounting.interstitialSequences.pending() == null &&
                accounting.practiceJournal.noUnresolvedRecords() && interstitial.canContinueNavigation()
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }

    /** Advance only after a real foreground host and the shared gate are observed idle. */
    suspend fun advancePolicyTime(millis: Long): Boolean = timeControl.withLock {
        require(millis >= 0)
        if (!mutableActive.value || !onMain() || !boundaries.observationIsReliable() || !safeForModeChange()) return@withLock false
        if (policy.snapshot() == null || !foundation.fullscreen.isAvailable() || DebugConsentProcess.host() == null || !onMain()) return@withLock false
        clock.advance(millis)
        policy.snapshot() != null && boundaries.observationIsReliable()
    }

    /** Drive the real policy's background and foreground boundaries around the simulated gap. */
    suspend fun simulateSessionGap(): Boolean = timeControl.withLock {
        if (!mutableActive.value || !onMain() || !boundaries.observationIsReliable() || !safeForModeChange()) return@withLock false
        val host = DebugConsentProcess.host() ?: return@withLock false
        if (policy.foregroundChanged(false) != PolicyDecision.Eligible) return@withLock false
        var result = false
        try {
            if (!foundation.fullscreen.isAvailable() || DebugConsentProcess.host() !== host || !onMain()) return@withLock false
            clock.advance(1_800_000L)
            result = policy.foregroundChanged(true) == PolicyDecision.Eligible
        } finally {
            val synchronized = withContext(NonCancellable) { boundaries.activate() == LifecycleActivation.READY }
            result = result && synchronized
        }
        result
    }

    suspend fun advanceToNextUtcDay(): Boolean {
        val wall = clock.sample().wallMillis
        return advancePolicyTime(86_400_000L - wall % 86_400_000L)
    }

    fun loadInterstitial() { main.launch { controller.load() } }

    /** Only simulated time advances; policy caps and completion evidence remain untouched. */
    suspend fun prepareInterstitialTest(): Boolean {
        if (!mutableActive.value || !onMain()) return false
        return prepareDebugInterstitial(policy, ::advancePolicyTime, controller::load)
    }

    /** Only a verified idle mode transition may discard this process-local test graph. */
    fun close() {
        main.cancel()
        worker.cancel()
        container.lessonAccessService.close()
    }
}
