package com.example.learndsandalgorithm.core.billing

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One process-owned instance. Android owns publication invalidation and expiry scheduling on
 * its serialized dispatcher. Consumers must still re-evaluate at authorization boundaries. */
class PurchaseEntitlementCoordinator(
    private val repository: DurablePurchaseRepository,
    private val authority: PurchaseEntitlementAuthority,
    private val clock: PurchaseClock,
    private val source: ReactiveBillingEntitlementSource
) {
    private val lock = Mutex()
    private data class Evaluation(val entitlement: CommercialEntitlement, val expiry: Long? = null)
    private val unknown = Evaluation(CommercialEntitlement.UNKNOWN)
    private var observedClockHighWater = 0L

    /** Called on the publication dispatcher, including by the expiry timer. Observing time
     * cannot extend a signed authorization; a backward clock is unavailable for access. */
    fun observeAuthorizationClock(now: Long): Boolean {
        if (now < observedClockHighWater || now < 0L) return false
        observedClockHighWater = now
        return true
    }

    /** Final synchronous invocation check; only follows a fresh suspending evaluation. */
    fun isObservationCurrent(expected: CommercialEntitlement): Boolean {
        val now = try { clock.nowMillis() } catch (_: Exception) { -1L }
        val deadline = authorizationExpiryMillis
        val clockValid = observeAuthorizationClock(now)
        if (!clockValid || (deadline != null && now >= deadline)) {
            invalidateObservation()
            return false
        }
        return deadline != null && expected != CommercialEntitlement.UNKNOWN && source.state.value == expected
    }

    // Observation only; never an independent authorization. Read on the publication dispatcher.
    var authorizationExpiryMillis: Long? = null
        private set

    /** Invalidate presentation immediately; an in-flight caller must also invalidate its gate. */
    fun invalidateObservation() {
        authorizationExpiryMillis = null
        source.publishFromTrustedBilling(CommercialEntitlement.UNKNOWN)
    }

    suspend fun refresh(allowPublication: () -> Boolean = { true }): CommercialEntitlement = lock.withLock {
        publishSafely(allowPublication) {
            val basis = repository.commercialFetchBasis()
            val proof = try { authority.fetch() } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            if (proof == null) return@publishSafely evaluateStored()
            val decision = authority.verify(proof) ?: return@publishSafely unknown
            if (!allowPublication()) return@publishSafely unknown
            val now = clock.nowMillis()
            if (!observeAuthorizationClock(now)) {
                evaluateStored() // Persist the observed high water, never grant on rollback.
                return@publishSafely unknown
            }
            val previous = repository.commercialAuthorization()
            val stored = repository.commitCommercialAuthorization(previous, proof, decision, now, basis)
            if (stored == null) {
                // A rejected/expired refresh must not forget a time already observed for the
                // previous proof. Do not publish that previous entitlement from this path.
                evaluateStored()
                return@publishSafely unknown
            }
            evaluate(stored)
        }
    }

    suspend fun evaluateOffline(allowPublication: () -> Boolean = { true }): CommercialEntitlement = lock.withLock {
        publishSafely(allowPublication) { evaluateStored() }
    }

    private suspend fun evaluateStored(): Evaluation =
        repository.commercialAuthorization()?.let { evaluate(it) } ?: unknown

    private suspend fun evaluate(stored: StoredCommercialAuthorization): Evaluation {
        val decision = authority.verify(stored.proof) ?: return unknown
        val now = clock.nowMillis()
        if (now < 0L) return unknown
        val clockValid = observeAuthorizationClock(now)
        // Persist the highest time actually observed, including a prior timer observation.
        // Even when the signed proof is valid at that time, a rolled-back clock grants nothing.
        val valid = repository.evaluateCommercialAuthorization(stored, decision, observedClockHighWater)
        return if (clockValid && valid) Evaluation(decision.entitlement, decision.expiresAtMillis) else unknown
    }

    private suspend fun publishSafely(
        allowPublication: () -> Boolean, action: suspend () -> Evaluation
    ): CommercialEntitlement {
        if (!allowPublication()) return CommercialEntitlement.UNKNOWN
        val result = try { action() } catch (cancelled: CancellationException) {
            if (allowPublication()) invalidateObservation()
            throw cancelled
        } catch (_: Exception) { unknown }
        if (!allowPublication()) return CommercialEntitlement.UNKNOWN
        // Time can advance while the durable write is in progress.
        val now = try { clock.nowMillis() } catch (_: Exception) { -1L }
        val clockValid = observeAuthorizationClock(now)
        val current = if (!clockValid || result.expiry?.let { now >= it } == true) unknown else result
        authorizationExpiryMillis = current.expiry
        source.publishFromTrustedBilling(current.entitlement)
        return current.entitlement
    }
}
