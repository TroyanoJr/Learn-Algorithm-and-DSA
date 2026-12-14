package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.data.repository.QuestionAccessResolver
import com.example.learndsandalgorithm.domain.model.Question

/** Binds the real Practice candidate to a fresh simulated-access snapshot. */
internal class DebugPracticeEvidenceVerifier<H : Any>(
    private val environment: MonetizationDebugEnvironment,
    private val authority: AndroidAdInvocationAuthority<H>,
    private val resolver: QuestionAccessResolver,
    private val catalog: () -> Map<String, Question>
) : AtomicPracticeEvidenceVerifier {
    private data class Proof(val candidate: PracticeCompletion, val revision: Long, val time: Long)
    private val lock = Any()
    private var proof: Proof? = null
    private fun normalized(candidate: PracticeCompletion) = candidate.copy(confirmed = false,
        questionIds = candidate.questionIds.toList(), answeredIds = candidate.answeredIds.toList())
    private fun canonical(candidate: PracticeCompletion): Boolean = candidate.completed && candidate.questionIds.isNotEmpty() &&
        candidate.questionIds.toSet().size == candidate.questionIds.size && candidate.answeredIds.size == candidate.questionIds.size &&
        candidate.answeredIds.toSet() == candidate.questionIds.toSet() && candidate.activeMillis >= 0L &&
        candidate.questionIds.all { it in catalog() }

    private suspend fun verify(candidate: PracticeCompletion): Boolean {
        synchronized(lock) { proof = null }
        if (!canonical(candidate) || authority.entitlementProvider.entitlement() != CommercialEntitlement.VERIFIED_NON_PREMIUM)
            return false
        val revision = environment.storage.revision()
        val time = environment.clock.time
        val questions = candidate.questionIds.map { catalog()[it] ?: return false }
        val accessible = resolver.filterAccessible(questions)
        if (accessible.map { it.id }.toSet() != candidate.questionIds.toSet() ||
            environment.storage.unavailable || environment.storage.revision() != revision || environment.clock.time != time ||
            environment.premium.enabled || environment.premium.unavailable) return false
        synchronized(lock) { proof = Proof(normalized(candidate), revision, time) }
        return true
    }
    override suspend fun verifiesOriginal(candidate: PracticeCompletion) = verify(candidate)
    override suspend fun stillAuthorized(candidate: PracticeCompletion) = verify(candidate)
    override fun authorizationCurrent(candidate: PracticeCompletion): Boolean = synchronized(lock) {
        val current = proof ?: return@synchronized false
        current.candidate == normalized(candidate) && canonical(candidate) &&
            environment.storage.revision() == current.revision && !environment.storage.unavailable &&
            environment.clock.time == current.time && authority.isVerifiedNonPremium()
    }
    override fun runIfAuthorized(candidate: PracticeCompletion, action: () -> Unit): Boolean = synchronized(lock) {
        val current = proof ?: return@synchronized false
        if (current.candidate != normalized(candidate) || !canonical(candidate)) return@synchronized false
        var invoked = false
        environment.storage.runIfRevision(current.revision) {
            environment.clock.runIfTime(current.time) {
                authority.runPractice({ proof === current && canonical(candidate) }) {
                    action(); invoked = true
                }
            }
        }
        invoked
    }
}
