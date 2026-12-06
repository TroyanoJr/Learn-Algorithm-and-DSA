# Reward evidence and recovery boundary

Production advertising remains disabled. This infrastructure does not authorize or start ads,
and the Debug test-ad controller never writes to the monetization repository. Its in-memory
evidence has test-ad provenance and is rejected by the commercial persistence entry point.

The future coordinator must select the canonical lesson, authorize a unique session with
`beginRewardSession`, generate stable unique presentation and event IDs, and commit the binding
with `bindRewardPresentation` before invoking the SDK. Only an actual commercial Rewarded SDK
earned callback for that binding may supply `RewardEvidence`; the callback alone is not proof
of authorization. The coordinator must deliver it to `persistEarnedEvidence` in a process-owned
scope and retry with the same identities. UI disposal or Activity replacement is not process death
and is not proof that a callback cannot arrive. An ad dismissal or failure is not reward evidence.

Evidence is first written as an optional entry in the existing V4 record. Reconciliation validates
the saved binding and canonical lesson, then commits reward history, progress or activation, and
pending-entry removal in one complete-record replacement. Applied evidence remains in history to
recognize an exact retry even when another reward is retained or the original lesson is no longer
available. Such a retry does not change the other evidence; a conflicting event identity is rejected.
Evidence matching the persisted lesson, session, presentation and event binding is persisted even
if the catalog is missing, returns a different lesson, or fails. Reconciliation cannot apply it
until the canonical lesson resolves successfully. Premium verification failure leaves the pending entry untouched. There is
no separate journal cleanup write. The existing direct reward API remains for simulations and is
blocked for sessions with a commercial presentation binding.

A successful authoritative read rejects definitively unauthorized evidence without occupying the
recovery slot or clearing the valid reservation. When a read fails, an incoming callback may be
retained as not yet associated; a later reliable read can reject it if it does not match the binding.
Evidence whose binding was validated before an ambiguous write is protected and cannot be replaced
by an unrelated callback. Persisted inconsistent evidence is never automatically discarded.

A failed or ambiguous first write retains the evidence in process memory and blocks conflicting
operations. Recreating a repository in the same process does not constitute process death and
does not clear this memory. Production adapters refuse further reads and writes after a failed commit until process
restart, because their in-memory preferences may already have changed. After restart reconciliation
can only recover an entry actually present in storage; **process death before confirmed evidence
persistence can permanently lose the callback**. A successful platform commit is an acknowledgement,
not an absolute guarantee against OS or power-loss failure; iOS synchronization requires device
validation. Corrupt or inconsistent data is not reset or discarded.

Reconciliation never initializes the SDK or requests ads. It does not cancel orphaned sessions.
C2 must establish genuine process restart and whether an outstanding callback can still arrive
before explicitly resolving a session without evidence; Activity recreation, cancellation, and
timeouts are not proof. It must also retain and retry unconfirmed callbacks, handle errors and
inconsistent records, and ensure each commercial SDK callback is associated with its original
authorized binding. Live UMP and AdMob validation remains deferred to 4.3F.
