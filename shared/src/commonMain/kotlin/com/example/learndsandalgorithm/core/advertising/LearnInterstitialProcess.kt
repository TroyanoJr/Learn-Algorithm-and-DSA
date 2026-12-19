package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.domain.model.LessonAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** Contains no screen, navigation callback or platform host. Invalidations are irreversible. */
class LearnRouteLease {
    private val valid = MutableStateFlow(true)
    private val invocationLock = ReentrantMonitor()
    val isCurrent: Boolean get() = valid.value
    fun invalidate() { withMonitor(invocationLock) { valid.value = false } }

    /** Serialize the final, non-suspending invocation with this lease's revocation.
     * Other authorization sources must still be serialized by the platform gateway. */
    fun invokeWhileCurrent(invoke: () -> Unit): Boolean = withMonitor(invocationLock) {
        if (!valid.value) false else { invoke(); true }
    }
}

enum class LearnInvocation { STARTED, NEVER_INVOKED, AMBIGUOUS }

/** No loading occurs here. invokeIfCurrent must serialize its final lease, consent, verified
 * entitlement, host and immediate-ad readiness checks with SDK invocation; if it cannot establish
 * non-invocation it returns AMBIGUOUS. Only an actual
 * terminal callback may invoke terminal. The gateway must not acquire or release the policy gate. */
interface LearnInterstitialGateway {
    /** Called after the policy has resolved a real presentation and released its permit. */
    fun presentationResolved() {}
    /** Immediate, nonblocking readiness snapshot; it must never start or await a load. */
    fun ready(): Boolean
    fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit): LearnInvocation
    /** Capture the ad available at the Learn tap; platform gateways must return its exact identity. */
    fun learnReadyToken(): Any? = if (ready()) this else null
    fun invokeLearnIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, readyToken: Any,
        current: () -> Boolean, terminal: () -> Unit): LearnInvocation =
        if (current()) invokeIfCurrent(permit, lease, terminal) else LearnInvocation.NEVER_INVOKED
    /** A legacy Learn gateway cannot reserve Practice presentation accounting. */
    fun supportsPractice(): Boolean = false
    /** Real platform gateways must not accept a legacy snapshot-only Practice producer. */
    fun requiresAtomicPracticeAuthorization(): Boolean = false
    /** Opaque process-owned identity of the ad ready now; it must not retain a UI or Activity. */
    fun practiceReadyToken(): Any? = null
    /**
     * Practice must verify the exact ready token and serialize this predicate with invocation and
     * authorization revocation. It must not replace the token with a later-loaded ad. The predicate
     * is process-owned and must not be retained after this method returns. A gateway unable to prove
     * the serialization must not invoke; the default does not invoke.
     */
    fun invokePracticeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, readyToken: Any,
        current: () -> Boolean, terminal: () -> Unit): LearnInvocation = LearnInvocation.NEVER_INVOKED
}

/** The platform must durably allocate and verify sequence identity. Abandonment is true only after
 * permanent non-invocation has been established and the policy authority can verify that fact. */
interface LearnInterstitialSequenceProducer {
    suspend fun allocate(lessonId: String): InterstitialPolicySequence?
    /** An implementation must durably associate the original Practice attempt and presentation. */
    suspend fun allocatePractice(attemptId: String): InterstitialPolicySequence? = null
    suspend fun abandon(sequence: InterstitialPolicySequence): Boolean
}

/** Durable producer records exact invocation facts before V5 settlement, then acknowledges only
 * after the policy has durably resolved the corresponding original sequence. */
interface DurableInterstitialSequenceProducer : LearnInterstitialSequenceProducer {
    suspend fun prepareInvocation(sequence: InterstitialPolicySequence): Boolean
    suspend fun recordNeverInvoked(sequence: InterstitialPolicySequence): Boolean
    suspend fun recordTerminal(sequence: InterstitialPolicySequence): Boolean
    suspend fun acknowledge(sequence: InterstitialPolicySequence): Boolean
}

enum class LearnInterstitialResult { SKIPPED, BUSY, TERMINATED }

/** Process-owned; holds only a policy handle, lease and IDs while an operation is outstanding. */
class LearnInterstitialProcess(
    private val scope: CoroutineScope,
    private val access: LessonAccessService,
    private val completion: LearnCompletionBridge,
    private val policy: InterstitialPolicy,
    private val gateway: LearnInterstitialGateway,
    private val producer: LearnInterstitialSequenceProducer,
    private val practiceDiagnostic: ((String) -> Unit)? = null
) {
    fun recordPracticeDecision(reason: String) { try { practiceDiagnostic?.invoke(reason) } catch (_: Exception) { } }
    private val operation = Mutex()
    private val livePresentation = MutableStateFlow(false)
    // Terminal settlement must survive cancellation of the opportunity job in a live process.
    private val settlementScope = CoroutineScope(scope.coroutineContext.minusKey(Job) + SupervisorJob())

    fun continueFrom(lessonId: String, nextLessonId: String?, lease: LearnRouteLease): Deferred<LearnInterstitialResult> {
        return startOpportunity(lessonId, TransitionKind.LESSON_CONTINUE, lease,
            current = { current(lessonId, lease) }, destinationAllowed = { destinationAllowed(nextLessonId) })
    }

    /** Uses the same operation, permit, gate and terminal owner as Learn. */
    fun continueFromPractice(attemptId: String, lease: LearnRouteLease,
        completion: PracticeCompletionBridge): Deferred<LearnInterstitialResult> =
        startOpportunity(attemptId, TransitionKind.PRACTICE_RESULTS_BACK, lease,
            current = {
                when {
                    !lease.isCurrent -> { recordPracticeDecision("Results navigation is no longer current"); false }
                    !completion.sharesPolicy(policy) -> { recordPracticeDecision("Practice accounting uses a different policy"); false }
                    !completion.isLatestCounted(attemptId) -> { recordPracticeDecision("Practice completion not eligible; accounting result: ${completion.lastDeliveryResult ?: "not available"}"); false }
                    !completion.isAuthorizationCurrent(attemptId) -> { recordPracticeDecision("Practice authorization is no longer current"); false }
                    else -> true
                }
            },
            destinationAllowed = { completion.isCurrentlyAuthorized(attemptId) }, practiceCompletion = completion)

    private fun startOpportunity(activityId: String, kind: TransitionKind, lease: LearnRouteLease,
        current: () -> Boolean, destinationAllowed: suspend () -> Boolean,
        practiceCompletion: PracticeCompletionBridge? = null): Deferred<LearnInterstitialResult> {
        fun note(reason: String) { if (kind == TransitionKind.PRACTICE_RESULTS_BACK) recordPracticeDecision(reason) }
        if (livePresentation.value) { note("Fullscreen presentation active"); return CompletableDeferred(LearnInterstitialResult.BUSY) }
        if (!scope.isActive) return settlementScope.async {
            note("Interstitial process is not active")
            if (policy.fullscreenAvailable()) LearnInterstitialResult.SKIPPED else LearnInterstitialResult.BUSY
        }
        if (!operation.tryLock()) { note("Another transition is active"); return CompletableDeferred(LearnInterstitialResult.BUSY) }
        var unavailableReason = "Practice authorization or completion is not current"
        val readyToken = try {
            if (!current()) { if (kind == TransitionKind.PRACTICE_RESULTS_BACK) unavailableReason = ""; null }
            else if (!gateway.ready()) { unavailableReason = "Interstitial ad is not ready"; null }
            else if (kind == TransitionKind.PRACTICE_RESULTS_BACK) {
                if (gateway.supportsPractice() && (!gateway.requiresAtomicPracticeAuthorization() ||
                        practiceCompletion?.hasAtomicAuthorization() == true)) {
                    unavailableReason = "Practice ad token unavailable"
                    gateway.practiceReadyToken()
                } else { unavailableReason = "Practice gateway or atomic authorization unavailable"; null }
            } else gateway.learnReadyToken()
        } catch (_: Exception) { unavailableReason = "Preflight check failed"; null }
        if (readyToken == null) {
            if (unavailableReason.isNotEmpty()) note(unavailableReason)
            operation.unlock()
            return CompletableDeferred(LearnInterstitialResult.SKIPPED)
        }
        val result = CompletableDeferred<LearnInterstitialResult>()
        val task = scope.launch(start = CoroutineStart.LAZY) {
            try { result.complete(runOpportunity(activityId, kind, lease, current, destinationAllowed, readyToken, practiceCompletion)) }
            catch (e: CancellationException) { result.cancel(e); throw e }
            catch (e: Exception) { result.completeExceptionally(e) }
        }
        task.invokeOnCompletion { cause ->
            if (!result.isCompleted) result.completeExceptionally(cause ?: IllegalStateException("Opportunity stopped"))
            operation.unlock()
        }
        task.start()
        return result
    }

    /** Navigation must not proceed through this or another live fullscreen owner. */
    suspend fun canContinueNavigation(): Boolean = !livePresentation.value && policy.fullscreenAvailable()
    fun hasPendingOpportunity(): Boolean = operation.isLocked || livePresentation.value
    internal fun sharesFullscreenGate(candidate: FullscreenGate): Boolean = policy.sharesFullscreenGate(candidate)

    /** Runs the immediate route mutation atomically against acquisition of the shared gate. */
    suspend fun continueNavigationIfIdle(action: () -> Unit): Boolean {
        var invoked = false
        policy.runIfFullscreenAvailable {
            if (!livePresentation.value) { action(); invoked = true }
        }
        return invoked
    }

    private suspend fun destinationAllowed(next: String?): Boolean {
        if (next == null) return true
        val candidate = access.authorize(next) ?: return false
        return candidate.lesson.id == next && candidate.access != LessonAccess.LOCKED
    }

    private fun current(lessonId: String, lease: LearnRouteLease): Boolean =
        lease.isCurrent && completion.isLatestAccounted(lessonId) && access.activeSessionFor(lessonId) != null

    private suspend fun abandon(sequence: InterstitialPolicySequence) {
        if (producer.abandon(sequence)) {
            val result = policy.abandonInterstitialSequence(sequence)
            if ((result == PolicyRecordResult.COUNTED || result == PolicyRecordResult.DUPLICATE) &&
                producer is DurableInterstitialSequenceProducer) producer.acknowledge(sequence)
        }
    }

    private suspend fun runOpportunity(activityId: String, kind: TransitionKind, lease: LearnRouteLease,
        current: () -> Boolean, destinationAllowed: suspend () -> Boolean, readyToken: Any,
        practiceCompletion: PracticeCompletionBridge?): LearnInterstitialResult {
        fun note(reason: String) { if (kind == TransitionKind.PRACTICE_RESULTS_BACK) recordPracticeDecision(reason) }
        var handle: InterstitialTransitionHandle? = null
        var sequence: InterstitialPolicySequence? = null
        var permit: InterstitialPermit? = null
        var invocationAttempted = false
        var fullscreenStarted = false
        var terminalSignal: CompletableDeferred<Unit>? = null
        var commitAttempted = false
        var sequenceResolved = false
        try {
            val journal = producer as? DurableInterstitialSequences
            if (journal?.pending() != null) {
                val recovered = journal.recoverRecorded(policy)
                if (recovered != PolicyRecordResult.COUNTED && recovered != PolicyRecordResult.DUPLICATE)
                    { note("Prior interstitial accounting unresolved: $recovered"); return LearnInterstitialResult.SKIPPED }
            }
            if (kind == TransitionKind.PRACTICE_RESULTS_BACK && !gateway.supportsPractice()) { note("Practice gateway unavailable"); return LearnInterstitialResult.SKIPPED }
            if (!current()) return LearnInterstitialResult.SKIPPED
            if (!gateway.ready()) { note("Interstitial ad is no longer ready"); return LearnInterstitialResult.SKIPPED }
            if (!destinationAllowed()) { note("Practice question access could not be verified"); return LearnInterstitialResult.SKIPPED }
            if (!current()) return LearnInterstitialResult.SKIPPED
            handle = policy.openTransition(InterstitialTransition(activityId, kind, activityId))
                ?: run { note("No fresh valid Practice completion transition"); return LearnInterstitialResult.SKIPPED }
            val evaluation = policy.evaluateSequenced(handle)
            if (evaluation is PolicyDecision.Blocked) note("Policy blocked: ${evaluation.reason}")
            if (evaluation is PolicyDecision.Blocked && evaluation.reason == PolicyBlock.FULLSCREEN_BUSY)
                return LearnInterstitialResult.BUSY
            if (evaluation != PolicyDecision.Eligible) return LearnInterstitialResult.SKIPPED
            if (!current()) return LearnInterstitialResult.SKIPPED
            if (!gateway.ready()) { note("Interstitial ad is no longer ready"); return LearnInterstitialResult.SKIPPED }
            val allocated = when (kind) {
                TransitionKind.LESSON_CONTINUE -> producer.allocate(activityId)
                TransitionKind.PRACTICE_RESULTS_BACK -> producer.allocatePractice(activityId)
            } ?: run { note("Interstitial identity allocation unavailable"); return LearnInterstitialResult.SKIPPED }
            sequence = allocated
            if (!current()) { abandon(allocated); sequenceResolved = true; return LearnInterstitialResult.SKIPPED }
            commitAttempted = true
            when (val result = policy.commit(handle, allocated)) {
                is InterstitialCommitResult.Committed -> { permit = result.permit; sequenceResolved = true }
                is InterstitialCommitResult.Blocked -> {
                    note("Commit blocked: ${result.reason}")
                    if (result.reason != PolicyBlock.STORAGE_UNAVAILABLE) { abandon(allocated); sequenceResolved = true }
                    return if (result.reason == PolicyBlock.FULLSCREEN_BUSY) LearnInterstitialResult.BUSY else LearnInterstitialResult.SKIPPED
                }
                InterstitialCommitResult.AlreadyCommitted -> { note("Interstitial identity already committed"); sequenceResolved = true; return LearnInterstitialResult.SKIPPED }
            }
            val committed = permit ?: return LearnInterstitialResult.SKIPPED
            if (!current()) return LearnInterstitialResult.SKIPPED
            if (!destinationAllowed()) { note("Practice question access could not be verified"); return LearnInterstitialResult.SKIPPED }
            if (!current()) return LearnInterstitialResult.SKIPPED
            if (!gateway.ready()) { note("Interstitial ad is no longer ready"); return LearnInterstitialResult.SKIPPED }
            val revalidation = policy.revalidateBeforeInvocation(committed)
            if (revalidation != PolicyDecision.Eligible) { note("Final policy check: $revalidation"); return LearnInterstitialResult.SKIPPED }
            if (!current()) return LearnInterstitialResult.SKIPPED
            if (producer is DurableInterstitialSequenceProducer && !producer.prepareInvocation(allocated))
                { note("Interstitial invocation journal unavailable"); return LearnInterstitialResult.SKIPPED }
            fullscreenStarted = true
            val fullscreenResult = policy.fullscreenChanged(allocated.presentationId, true)
            if (fullscreenResult != PolicyDecision.Eligible) {
                note("Fullscreen policy rejected presentation: $fullscreenResult")
                return LearnInterstitialResult.SKIPPED
            }
            if (!current()) return LearnInterstitialResult.SKIPPED
            val terminal = CompletableDeferred<Unit>()
            terminalSignal = terminal
            val terminalClaim = CompletableDeferred<Unit>()
            invocationAttempted = true
            livePresentation.value = true
            val onTerminal: () -> Unit = {
                if (terminalClaim.complete(Unit)) settlementScope.launch {
                    try {
                        withContext(NonCancellable) {
                            try { policy.fullscreenChanged(allocated.presentationId, false) }
                            finally {
                                val recorded = try {
                                    producer !is DurableInterstitialSequenceProducer || producer.recordTerminal(allocated)
                                } catch (_: Exception) { false }
                                val result = policy.presentationTerminated(committed)
                                if (recorded && result == PolicyDecision.Eligible) {
                                    if (producer is DurableInterstitialSequenceProducer) producer.acknowledge(allocated)
                                    gateway.presentationResolved()
                                }
                            }
                        }
                    } finally { livePresentation.value = false; terminal.complete(Unit) }
                }
            }
            val invocationWindow = MutableStateFlow(true)
            val finalPracticeCheck: () -> Boolean = { invocationWindow.value && current() && invocationWindow.value }
            val invocation = try {
                var outcome = LearnInvocation.NEVER_INVOKED
                policy.tryInvokePermit(committed) {
                    lease.invokeWhileCurrent {
                        outcome = when (kind) {
                            TransitionKind.LESSON_CONTINUE -> {
                                var result = LearnInvocation.NEVER_INVOKED
                                completion.runIfLatestAccounted(activityId) {
                                    access.runIfActive(activityId) {
                                        result = gateway.invokeLearnIfCurrent(
                                            committed, lease, readyToken, finalPracticeCheck, onTerminal)
                                    }
                                }
                                result
                            }
                            TransitionKind.PRACTICE_RESULTS_BACK -> {
                                var result = LearnInvocation.NEVER_INVOKED
                                practiceCompletion?.runIfCurrent(activityId) {
                                    result = gateway.invokePracticeIfCurrent(
                                        committed, lease, readyToken, finalPracticeCheck, onTerminal)
                                }
                                result
                            }
                        }
                    }
                }
                outcome
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { LearnInvocation.AMBIGUOUS }
            finally { invocationWindow.value = false }
            if (invocation == LearnInvocation.NEVER_INVOKED) {
                note("Final SDK authorization refused before invocation")
                livePresentation.value = false
                invocationAttempted = false
                return LearnInterstitialResult.SKIPPED
            }
            // A missing callback remains unresolved; no timeout fabricates a terminal fact.
            terminal.await()
            note("Presentation terminated")
            fullscreenStarted = false
            permit = null
            return LearnInterstitialResult.TERMINATED
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            note("Interstitial operation failed; accounting may require recovery")
            if (invocationAttempted) {
                // An exception after entering the gateway is ambiguous until its real callback.
                terminalSignal?.await() ?: throw IllegalStateException("Missing terminal owner")
                permit = null
                fullscreenStarted = false
                return LearnInterstitialResult.TERMINATED
            }
            return LearnInterstitialResult.SKIPPED
        }
        finally {
            val pendingSequence = sequence
            val live = permit
            val transition = handle
            withContext(NonCancellable) {
                try {
                    if (!invocationAttempted) {
                        try { if (fullscreenStarted && pendingSequence != null) policy.fullscreenChanged(pendingSequence.presentationId, false) }
                        finally {
                            if (live != null) {
                                val recorded = try {
                                    pendingSequence != null && (producer !is DurableInterstitialSequenceProducer || producer.recordNeverInvoked(pendingSequence))
                                } catch (_: Exception) { false }
                                val result = policy.abortNeverInvoked(live)
                                if (recorded && result == PolicyDecision.Eligible && pendingSequence != null &&
                                    producer is DurableInterstitialSequenceProducer) producer.acknowledge(pendingSequence)
                            }
                            else if (pendingSequence != null && !sequenceResolved) {
                                try {
                                    // A readable record with no pending commitment is required after a cancelled
                                    // commit call; an unreadable or ambiguous record remains producer-owned.
                                    val snapshot = if (commitAttempted) policy.snapshot() else null
                                    val definitelyUncommitted = !commitAttempted || (snapshot != null && snapshot.unresolvedPresentation == null)
                                    if (definitelyUncommitted) abandon(pendingSequence)
                                } catch (_: Exception) { /* Producer retains recovery ownership. */ }
                            }
                        }
                    }
                } finally { if (transition != null) policy.closeTransition(transition) }
            }
        }
    }
}
