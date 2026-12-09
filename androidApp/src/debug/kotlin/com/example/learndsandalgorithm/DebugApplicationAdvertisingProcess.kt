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
    private fun canonical(candidate: PracticeCompletion): Boolean = candidate.questionIds.size == 8 &&
        candidate.questionIds.toSet().size == 8 && candidate.questionIds.all { questionValid(it) } &&
        candidate.answeredIds.toSet() == candidate.questionIds.toSet() && candidate.activeMillis >= 60_000L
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
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val foundation = DebugConsentProcess.foundation
    private val billing = checkNotNull(AndroidBillingConnectionOwner.get(application).entitlementOwner)
    val container = AppContainer(createAndroidMonetizationStorage(application),
        premiumProvider = billing, advertisingOverride = foundation)
    private val ads = debugAdvertisingProcess(application)
    private var policyReference: InterstitialPolicy? = null
    private val startupAdmission = AdvertisingStartupAdmission()
    private val authority = androidAdInvocationAuthority(application, startupAdmission, billing) { policyReference }
    private val advertising = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
        AdvertisingConsent.UNKNOWN, authority.entitlementProvider, foundation.fullscreen, foundation.requestPermission)
    private val clock = AndroidInterstitialClock(application)
    private val interstitialJournal = androidInterstitialSequences(application)
    private val rewardedJournal = androidRewardedSequences(application)
    private val lessonIds = MutableStateFlow<Set<String>>(emptySet())
    private val questionIds = MutableStateFlow<Set<String>>(emptySet())
    private val practiceVerifier = AndroidPracticeEvidenceVerifier(authority) { it in questionIds.value }
    val practiceJournal = DurablePracticeCompletions(AndroidPracticeCompletionStorage(application), practiceVerifier) {
        UUID.randomUUID().toString().replace("-", "")
    }
    private val catalogReady = MutableStateFlow(false)
    val ready = catalogReady.asStateFlow()
    private val onMain = { Looper.myLooper() == Looper.getMainLooper() }
    private val gateway = PolicyInterstitialGateway(ads.interstitial, authority, onMain)
    val policy = InterstitialPolicy(AndroidInterstitialPolicyStorage(application), clock, RandomInterstitialIntervalSource,
        advertising, foundation.fullscreen,
        InterstitialReadinessSource {
            InterstitialReadiness(ads.initializer.state() == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED,
                DebugConsentProcess.host() != null, gateway.ready())
        }, PolicyQuestionValidator { it in questionIds.value }, PolicyLessonValidator { it in lessonIds.value },
        recoveryAuthority = interstitialJournal, practiceSequenceAuthority = practiceJournal,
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
    private val startup = AdvertisingStartupCoordinator(cutoverStorage, cutoverProvenance,
        policy, reconciliation, startupAdmission)
    private val explicitInitializationLock = Mutex()
    private val mutableCutoverStatus = MutableStateFlow("Advertising accounting blocked pending verification")
    val cutoverStatus = mutableCutoverStatus.asStateFlow()
    private val boundaries = AdvertisingLifecycleBoundaries(policy, clock, practiceDispatcher, worker)
    private var lifecycleStarted = false

    init {
        policyReference = policy
        worker.launch {
            explicitInitializationLock.withLock {
            try {
                val content = container.contentRepository
                val topics = content.getTopics()
                val ids = topics.flatMap { content.getLessonsByTopic(it.id) }.map { it.id }.toSet()
                val general = container.quizAvailability.generalQuestions(topics).values.flatten()
                val quick = container.quizAvailability.quickQuestions(topics)
                val questions = (general + quick).map { it.id }.toSet()
                if (ids.isNotEmpty() && questions.isNotEmpty()) {
                    lessonIds.value = ids; questionIds.value = questions
                    if (startup.initialize()) {
                        catalogReady.value = true
                        mutableCutoverStatus.value = "Debug advertising accounting ready"
                    }
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { /* No unverified lesson becomes advertising evidence. */ }
            if (!catalogReady.value) startupAdmission.block()
            }
        }
    }

    fun authorizeCleanDebugInitialization() {
        worker.launch {
            explicitInitializationLock.withLock {
                try {
                    if (startupAdmission.state() != AdvertisingStartupAdmission.State.BLOCKED ||
                        lessonIds.value.isEmpty() || questionIds.value.isEmpty() ||
                        !cutoverProvenance.authorizeExplicitly() ||
                        !startupAdmission.retryAfterExplicitDebugAuthorization()) {
                        mutableCutoverStatus.value = "Initialization refused: records or authorization are unavailable"
                        return@withLock
                    }
                    if (startup.initialize()) {
                        catalogReady.value = true
                        mutableCutoverStatus.value = "Debug advertising accounting ready"
                    } else mutableCutoverStatus.value = "Initialization blocked; existing records were preserved"
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) {
                    startupAdmission.block()
                    mutableCutoverStatus.value = "Initialization blocked; existing records were preserved"
                }
            }
        }
    }

    fun attach(activity: ComponentActivity) {
        check(onMain())
        if (lifecycleStarted) return
        lifecycleStarted = true
        val host = WeakReference(activity)
        main.launch {
            if (!boundaries.attach(foundation.fullscreen)) return@launch
            val current = host.get() ?: run { boundaries.observationLost(); return@launch }
            AndroidAdvertisingLifecycle.install(application, boundaries, current)
        }
    }
}

internal object DebugApplicationAdvertisingOwner {
    private var process: DebugApplicationAdvertisingProcess? = null
    fun get(context: Context): DebugApplicationAdvertisingProcess = process ?:
        DebugApplicationAdvertisingProcess(context.applicationContext).also { process = it }
}
