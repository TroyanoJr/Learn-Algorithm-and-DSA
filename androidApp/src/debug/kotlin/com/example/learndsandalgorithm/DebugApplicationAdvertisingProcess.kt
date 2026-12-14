package com.example.learndsandalgorithm

import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.core.platform.createAndroidMonetizationStorage
import com.example.learndsandalgorithm.data.repository.SystemMonetizationClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.lang.ref.WeakReference
import java.util.UUID

/** The same verifier is used by the worker's durable candidate delivery and Main's final
 * invocation. Only the latter requires the synchronous dispatcher-bound authorization. */
internal class AndroidPracticeEvidenceVerifier<H : Any>(
    private val authority: AndroidAdInvocationAuthority<H>,
    private val questionValid: (String) -> Boolean
) : AtomicPracticeEvidenceVerifier {
    private fun canonical(candidate: PracticeCompletion): Boolean = candidate.questionIds.isNotEmpty() &&
        candidate.questionIds.toSet().size == candidate.questionIds.size && candidate.questionIds.all { questionValid(it) } &&
        candidate.answeredIds.size == candidate.questionIds.size && candidate.answeredIds.toSet() == candidate.questionIds.toSet() && candidate.activeMillis >= 0L
    override suspend fun verifiesOriginal(candidate: PracticeCompletion): Boolean =
        candidate.completed && !candidate.confirmed && canonical(candidate) &&
            authority.entitlementProvider.entitlement() == CommercialEntitlement.VERIFIED_NON_PREMIUM
    override suspend fun stillAuthorized(candidate: PracticeCompletion) = canonical(candidate) &&
        authority.entitlementProvider.entitlement() == CommercialEntitlement.VERIFIED_NON_PREMIUM
    override fun authorizationCurrent(candidate: PracticeCompletion) = authority.isVerifiedNonPremium() && canonical(candidate)
    override fun runIfAuthorized(candidate: PracticeCompletion, action: () -> Unit): Boolean =
        authority.runPractice({ canonical(candidate) }, action)
}

/** One Debug process graph. Commercial decisions come from Billing; SDK rewards remain test-only. */
internal class DebugApplicationAdvertisingProcess(context: Context) {
    private val application = context.applicationContext as Application
    private val processOwnership = try { AdvertisingProcessOwnership.acquire(application, "debug") } catch (_: Exception) { null }
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val foundation = DebugConsentProcess.foundation
    private val billing = checkNotNull(AndroidBillingConnectionOwner.get(application).entitlementOwner)
    val container = AppContainer(createAndroidMonetizationStorage(application),
        premiumProvider = billing, advertisingOverride = foundation)
    private val ads = debugAdvertisingProcess(application)
    private var policyReference: InterstitialPolicy? = null
    private val startupAdmission = AdvertisingStartupAdmission()
    private val authority = androidAdInvocationAuthority(application, startupAdmission, billing, processOwnership) { policyReference }
    private val advertising = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
        AdvertisingConsent.UNKNOWN, authority.entitlementProvider, foundation.fullscreen, foundation.requestPermission)
    private val clock = AndroidInterstitialClock(application)
    private val interstitialJournal = DurableInterstitialSequences(AndroidInterstitialSequenceStorage(application), processOwnership) {
        UUID.randomUUID().toString().replace("-", "")
    }
    private val rewardedJournal = DurableRewardedSequences(AndroidRewardedSequenceStorage(application), processOwnership) {
        UUID.randomUUID().toString().replace("-", "")
    }
    private val lessonIds = MutableStateFlow<Set<String>>(emptySet())
    private val questionIds = MutableStateFlow<Set<String>>(emptySet())
    private val practiceVerifier = AndroidPracticeEvidenceVerifier(authority) { it in questionIds.value }
    val practiceJournal = DurablePracticeCompletions(AndroidPracticeCompletionStorage(application), practiceVerifier, processOwnership) {
        UUID.randomUUID().toString().replace("-", "")
    }
    val ready = startupAdmission.readyState
    private val onMain = { Looper.myLooper() == Looper.getMainLooper() }
    private val policyInterstitial = FullscreenAdController(advertising, foundation.fullscreen,
        { ads.initializer.state() == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED },
        DebugConsentProcess::host, GoogleInterstitialBackend(), main, SystemClock::elapsedRealtime,
        AdFormat.INTERSTITIAL, authorizeLoad = { action ->
            val host = DebugConsentProcess.host()
            host != null && authority.runRewarded(host, { DebugConsentProcess.host() === host }, action)
        }, autoReload = { ready.value })
    private val gateway = PolicyInterstitialGateway(policyInterstitial, authority, onMain,
        onResolved = { main.launch { policyInterstitial.load() } })
    val policy = InterstitialPolicy(AndroidInterstitialPolicyStorage(application), clock, RandomInterstitialIntervalSource,
        advertising, foundation.fullscreen,
        InterstitialReadinessSource {
            InterstitialReadiness(ads.initializer.state() == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED,
                DebugConsentProcess.host() != null, gateway.ready())
        }, PolicyQuestionValidator { it in questionIds.value }, PolicyLessonValidator { it in lessonIds.value },
        recoveryAuthority = interstitialJournal, clockRecoveryAuthority = AndroidPolicyClockRecoveryAuthority(clock), practiceSequenceAuthority = practiceJournal,
        rewardedSequenceAuthority = rewardedJournal,
        interstitialSequenceAuthority = interstitialJournal)
    val lessons = LearnCompletionBridge(container.lessonAccessService, policy, worker)
    val interstitial = LearnInterstitialProcess(main, container.lessonAccessService, lessons, policy, gateway, interstitialJournal)
    private val rewardedTracking = PolicyRewardedTracking(policy, rewardedJournal)
    private val rewardedGateway = AtomicTestRewardedSdkGateway(
        TestRewardedSdkGateway(GoogleRewardedBackend(),
            { ads.initializer.state() == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED }, onMain, SystemClock::elapsedRealtime), authority)
    private val rewardedOwner = RewardedProcessOwner(advertising, foundation.fullscreen, container.monetizationRepository,
        container.contentRepository, rewardedGateway, DebugConsentProcess::host, rewardedJournal,
        SystemMonetizationClock, Dispatchers.Main.immediate, rewardedTracking)
    val rewarded = LearnRewardedProcess(rewardedOwner, main)
    val practiceBridge = PracticeCompletionBridge(policy, practiceJournal)
    private val questionValid: (String) -> Boolean = { it in questionIds.value }
    private val practiceTracker = practiceJournal.newTracker(questionValid)
    val practiceDispatcher = PracticeAttemptDispatcher(worker, practiceJournal.eventDelegate(questionValid), practiceBridge,
        practiceTracker, PracticeEventClock { SystemClock.elapsedRealtime() })
    private val recoveringPracticeIdentity = RecoveringPracticeAttemptIdentitySource(practiceDispatcher, practiceBridge, practiceJournal)
    val practiceIdentity = PracticeAttemptIdentitySource {
        withTimeoutOrNull(100L) { recoveringPracticeIdentity.next() }
    }
    private val reconciliation = AdvertisingCutoverReconciliation(policy, practiceJournal, practiceBridge,
        rewardedJournal, interstitialJournal) {
        val result = rewardedOwner.coordinator.recover()
        result.phase == RewardedPhase.IDLE && !result.sessionUnresolved
    }
    private val cutoverStorage = AdvertisingCutoverStorage(application)
    private val cutoverProvenance = DebugFreshCutoverProvenance(
        AdvertisingCutoverStorage(application, "advertising_debug_authorization_v1.json"), cutoverStorage,
        policy, reconciliation) { UUID.randomUUID().toString().replace("-", "") }
    private val boundaries: AdvertisingLifecycleBoundaries = AdvertisingLifecycleBoundaries(policy, clock, practiceDispatcher, worker, initiallyPaused = true,
        onObservationLost = { worker.launch { startup.observationLost() } })
    private val startup: AdvertisingStartupCoordinator = AdvertisingStartupCoordinator(cutoverStorage, cutoverProvenance,
        policy, reconciliation, startupAdmission, boundaries::activate, rewardedOwner.coordinator::recoverEarnedEvidence)
    private val mutableCutoverStatus = MutableStateFlow("Advertising accounting blocked pending verification")
    val cutoverStatus = mutableCutoverStatus.asStateFlow()
    private var lifecycleStarted = false
    private val startupModeLock = Mutex()
    private enum class SimulationAccounting { NORMAL, SUSPENDING, SUSPENDED, UNCERTAIN }
    @Volatile private var simulationAccounting = SimulationAccounting.NORMAL
    private val simulationSuspended get() = simulationAccounting != SimulationAccounting.NORMAL
    val simulationSuspensionConfirmed get() = simulationAccounting == SimulationAccounting.SUSPENDED

    init {
        startupAdmission.requireObservation { !simulationSuspended && boundaries.observationIsReliable() }
        main.launch {
            combine(ready, ads.initializer.observedState) { allowed, state ->
                allowed && state == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED
            }.collect { allowed -> if (allowed) policyInterstitial.load() }
        }
        worker.launch {
            billing.verifiedObservation.collect { entitlement ->
                if (entitlement == CommercialEntitlement.VERIFIED_NON_PREMIUM) retryStartup()
            }
        }
        policyReference = policy
        worker.launch {
            try {
                val content = container.contentRepository
                val topics = content.getTopics()
                val ids = topics.flatMap { content.getLessonsByTopic(it.id) }.map { it.id }.toSet()
                val general = container.quizAvailability.generalQuestions(topics).values.flatten()
                val quick = container.quizAvailability.quickQuestions(topics)
                val questions = (general + quick).map { it.id }.toSet()
                if (ids.isNotEmpty() && questions.isNotEmpty()) {
                    lessonIds.value = ids; questionIds.value = questions
                    retryStartup()
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { /* No unverified lesson becomes advertising evidence. */ }
        }
    }

    private suspend fun retryStartup() {
        startupModeLock.withLock {
            if (!simulationSuspended && processOwnership?.available == true && lessonIds.value.isNotEmpty() && questionIds.value.isNotEmpty() && startup.initialize()) {
                mutableCutoverStatus.value = "Debug advertising accounting ready"
                main.launch { policyInterstitial.load() }
            }
        }
    }

    /** Freeze normal policy observation before isolated simulation is exposed to the UI. */
    suspend fun suspendForSimulation(): Boolean = startupModeLock.withLock {
        if (simulationAccounting == SimulationAccounting.SUSPENDED) return@withLock boundaries.observationIsReliable()
        simulationAccounting = SimulationAccounting.SUSPENDING
        try {
            val success = !rewarded.hasUnresolvedOperation() && !interstitial.hasPendingOpportunity() &&
                lessons.awaitPreviousEvents() && practiceDispatcher.awaitPreviousEvents() && boundaries.suspendAccounting()
            simulationAccounting = if (success) SimulationAccounting.SUSPENDED else SimulationAccounting.UNCERTAIN
            success
        } catch (e: Exception) {
            simulationAccounting = SimulationAccounting.UNCERTAIN
            throw e
        }
    }

    suspend fun resumeAfterSimulation(): Boolean = startupModeLock.withLock {
        if (!simulationSuspended) return@withLock true
        if (ready.value && boundaries.activate() != LifecycleActivation.READY) return@withLock false
        if (!boundaries.observationIsReliable()) return@withLock false
        simulationAccounting = SimulationAccounting.NORMAL
        main.launch { policyInterstitial.load() }
        worker.launch { retryStartup() }
        true
    }

    fun authorizeCleanDebugInitialization() {
        worker.launch {
                try {
                    startupModeLock.withLock {
                        if (simulationSuspended || processOwnership?.available != true || lessonIds.value.isEmpty() || questionIds.value.isEmpty()) {
                            mutableCutoverStatus.value = "Initialization refused: records or authorization are unavailable"
                            return@withLock
                        }
                        if (startup.initialize { cutoverProvenance.authorizeExplicitly() }) {
                            mutableCutoverStatus.value = "Debug advertising accounting ready"
                        } else mutableCutoverStatus.value = "Initialization blocked; existing records were preserved"
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) {
                    mutableCutoverStatus.value = "Initialization blocked; existing records were preserved"
                }
        }
    }

    fun attach(activity: ComponentActivity, isolated: DebugPolicyBoundaryRelay) {
        check(onMain())
        if (lifecycleStarted) return
        lifecycleStarted = true
        val host = WeakReference(activity)
        main.launch {
            val fanout = DebugFullscreenBoundaryFanout(boundaries, isolated)
            if (!foundation.fullscreen.observe(fanout)) {
                fanout.observationLost()
                return@launch
            }
            val current = host.get() ?: run { fanout.observationLost(); return@launch }
            DebugIsolatedAdvertisingLifecycle.install(application, isolated, current)
            if (AndroidAdvertisingLifecycle.install(application, boundaries, current) { worker.launch { retryStartup() } })
                worker.launch { retryStartup() }
            if (ready.value) policyInterstitial.load()
        }
    }
}

internal object DebugApplicationAdvertisingOwner {
    private var process: DebugApplicationAdvertisingProcess? = null
    @Synchronized fun get(context: Context): DebugApplicationAdvertisingProcess = process ?:
        DebugApplicationAdvertisingProcess(context.applicationContext).also { process = it }
}
