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
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import java.lang.ref.WeakReference
import java.util.UUID

/** One process owns all Release advertising, evidence and access services. */
internal class ReleaseApplicationAdvertisingProcess(context: Context) {
    private val application = context.applicationContext as Application
    private val processOwnership = try { AdvertisingProcessOwnership.acquire(application, "commercial") } catch (_: Exception) { null }
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val foundation = AndroidReleaseAdvertisingProcess.foundation
    private val billing = checkNotNull(AndroidBillingConnectionOwner.get(application).entitlementOwner)
    val container = AppContainer(createAndroidMonetizationStorage(application),
        enforceQuestionAccess = AndroidCommercialActivation.accessEnforcementEnabled,
        premiumProvider = billing, advertisingOverride = foundation)
    private var policyReference: InterstitialPolicy? = null
    private val admission = AdvertisingStartupAdmission()
    private val onMain = { Looper.myLooper() == Looper.getMainLooper() }
    private val authority = AndroidAdInvocationAuthority(foundation, { policyReference },
        { processOwnership?.currentIdentity != null && ReleaseConsentProcess.controller(application).canRequestNow() }, ReleaseConsentProcess::host,
        onMain, admission, verifiedProvider = billing, verifiedNonPremiumNow = billing::isVerifiedNonPremiumNow)
    private val advertising = AdvertisingCoordinator(
        if (AndroidCommercialActivation.advertisingEnabled) AdvertisingConfiguration.ENABLED else AdvertisingConfiguration.DISABLED,
        AdvertisingPlatform.SUPPORTED, AdvertisingConsent.UNKNOWN, authority.entitlementProvider,
        foundation.fullscreen, foundation.requestPermission)
    private val adapters = ReleaseGoogleAdvertisingAdapters(application, advertising, authority,
        ReleaseConsentProcess::host, main) { AndroidCommercialActivation.advertisingEnabled }
    private val clock = AndroidInterstitialClock(application)
    private val interstitialJournal = DurableInterstitialSequences(AndroidInterstitialSequenceStorage(application, "commercial_interstitial_sequence_v1"), processOwnership) {
        UUID.randomUUID().toString().replace("-", "")
    }
    private val rewardedJournal = DurableRewardedSequences(AndroidRewardedSequenceStorage(application, "commercial_rewarded_sequence_v1"), processOwnership) {
        UUID.randomUUID().toString().replace("-", "")
    }
    private val lessonIds = MutableStateFlow<Set<String>>(emptySet())
    private val questionIds = MutableStateFlow<Set<String>>(emptySet())
    private val verifier = object : AtomicPracticeEvidenceVerifier {
        private fun canonical(candidate: PracticeCompletion) = candidate.questionIds.isNotEmpty() &&
            candidate.questionIds.toSet().size == candidate.questionIds.size && candidate.questionIds.all { it in questionIds.value } &&
            candidate.answeredIds.size == candidate.questionIds.size && candidate.answeredIds.toSet() == candidate.questionIds.toSet() && candidate.activeMillis >= 0L
        override suspend fun verifiesOriginal(candidate: PracticeCompletion) = candidate.completed && !candidate.confirmed &&
            canonical(candidate) && authority.entitlementProvider.entitlement() == CommercialEntitlement.VERIFIED_NON_PREMIUM
        override suspend fun stillAuthorized(candidate: PracticeCompletion) = canonical(candidate) &&
            authority.entitlementProvider.entitlement() == CommercialEntitlement.VERIFIED_NON_PREMIUM
        override fun authorizationCurrent(candidate: PracticeCompletion) = authority.isVerifiedNonPremium() && canonical(candidate)
        override fun runIfAuthorized(candidate: PracticeCompletion, action: () -> Unit) = authority.runPractice({ canonical(candidate) }, action)
    }
    private val practiceJournal = DurablePracticeCompletions(AndroidPracticeCompletionStorage(application, "commercial_practice_completion_v1"), verifier, processOwnership) {
        UUID.randomUUID().toString().replace("-", "")
    }
    private val gateway = PolicyInterstitialGateway(adapters.interstitial, authority, onMain,
        onResolved = { main.launch { adapters.interstitial.load() } })
    val policy = InterstitialPolicy(AndroidInterstitialPolicyStorage(application, "commercial_interstitial_policy_v5"), clock, RandomInterstitialIntervalSource,
        advertising, foundation.fullscreen,
        InterstitialReadinessSource { InterstitialReadiness(adapters.initialized(), ReleaseConsentProcess.host() != null, gateway.ready()) },
        PolicyQuestionValidator { it in questionIds.value }, PolicyLessonValidator { it in lessonIds.value },
        recoveryAuthority = interstitialJournal, clockRecoveryAuthority = AndroidPolicyClockRecoveryAuthority(clock), practiceSequenceAuthority = practiceJournal,
        rewardedSequenceAuthority = rewardedJournal, interstitialSequenceAuthority = interstitialJournal)
    val lessons = LearnCompletionBridge(container.lessonAccessService, policy, worker)
    val interstitial = LearnInterstitialProcess(main, container.lessonAccessService, lessons, policy, gateway, interstitialJournal)
    private val tracking = PolicyRewardedTracking(policy, rewardedJournal)
    private val rewardedOwner = RewardedProcessOwner(advertising, foundation.fullscreen, container.monetizationRepository,
        container.contentRepository, adapters.rewarded, ReleaseConsentProcess::host, rewardedJournal,
        SystemMonetizationClock, Dispatchers.Main.immediate, tracking)
    val rewarded = LearnRewardedProcess(rewardedOwner, main)
    val practiceBridge = PracticeCompletionBridge(policy, practiceJournal)
    private val questionValid: (String) -> Boolean = { it in questionIds.value }
    private val tracker = practiceJournal.newTracker(questionValid)
    val practiceDispatcher = PracticeAttemptDispatcher(worker, practiceJournal.eventDelegate(questionValid), practiceBridge,
        tracker, PracticeEventClock { SystemClock.elapsedRealtime() })
    private val recoveringIdentity = RecoveringPracticeAttemptIdentitySource(practiceDispatcher, practiceBridge, practiceJournal)
    val practiceIdentity = PracticeAttemptIdentitySource { withTimeoutOrNull(100L) { recoveringIdentity.next() } }
    private val reconciliation = AdvertisingCutoverReconciliation(policy, practiceJournal, practiceBridge,
        rewardedJournal, interstitialJournal) {
        val recovered = rewardedOwner.coordinator.recover()
        recovered.phase == RewardedPhase.IDLE && !recovered.sessionUnresolved
    }
    private val cutover = AdvertisingCutoverStorage(application, "advertising_commercial_cutover_v1.json")
    private val provenance = LocalCommercialCutoverProvenance.create(application, cutover, policy, reconciliation)
    private val boundaries: AdvertisingLifecycleBoundaries = AdvertisingLifecycleBoundaries(policy, clock, practiceDispatcher, worker, initiallyPaused = true,
        onObservationLost = { worker.launch { startup.observationLost() } })
    private val startup: AdvertisingStartupCoordinator = AdvertisingStartupCoordinator(cutover, provenance, policy, reconciliation, admission,
        boundaries::activate, rewardedOwner.coordinator::recoverEarnedEvidence)
    val ready = admission.readyState
    private var lifecycleStarted = false
    private var preloadJob: Job? = null

    init {
        admission.requireObservation(boundaries::observationIsReliable)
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
                val lessons = topics.flatMap { content.getLessonsByTopic(it.id) }.map { it.id }.toSet()
                val questions = (container.quizAvailability.generalQuestions(topics).values.flatten() +
                    container.quizAvailability.quickQuestions(topics)).map { it.id }.toSet()
                if (lessons.isNotEmpty() && questions.isNotEmpty()) {
                    lessonIds.value = lessons; questionIds.value = questions
                    if (processOwnership?.available == true) startup.initialize()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Educational navigation remains available. */ }
        }
    }

    private suspend fun retryStartup() {
        if (processOwnership?.available == true && lessonIds.value.isNotEmpty() && questionIds.value.isNotEmpty() && startup.initialize())
            main.launch { refreshAdvertising() }
    }

    fun attach(activity: ComponentActivity) {
        check(onMain())
        if (!lifecycleStarted) {
            lifecycleStarted = true
            val host = WeakReference(activity)
            main.launch {
                if (!boundaries.attach(foundation.fullscreen)) return@launch
                val current = host.get() ?: run { boundaries.observationLost(); return@launch }
                if (AndroidAdvertisingLifecycle.install(application, boundaries, current) { worker.launch { retryStartup() } })
                    worker.launch { retryStartup() }
            }
        }
        refreshAdvertising()
    }

    fun refreshAdvertising() {
        check(onMain())
        if (!ready.value || !AndroidCommercialActivation.advertisingEnabled || preloadJob?.isActive == true) return
        preloadJob = main.launch {
            if (adapters.initializeIfAllowed() is InitializationResult.Blocked) return@launch
            val initialized = withTimeoutOrNull(15_000L) {
                adapters.initializationState.first { it == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED || it == SdkInitializationState.INVOCATION_FAILED }
            }
            if (initialized == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED) adapters.interstitial.load()
        }
    }
}

internal object ReleaseApplicationAdvertisingOwner {
    private var process: ReleaseApplicationAdvertisingProcess? = null
    @Synchronized fun get(context: Context): ReleaseApplicationAdvertisingProcess = process ?:
        ReleaseApplicationAdvertisingProcess(context.applicationContext).also { process = it }
}
