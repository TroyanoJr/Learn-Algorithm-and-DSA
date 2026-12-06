# Rewarded coordinator contract

This is provider-neutral infrastructure, not an enabled commercial ad integration. One
`RewardedProcessOwner` must be created by the application process and shared by all screens and
Activities. Its supervisor scope owns callback delivery; state observation does not initialize,
load, show or grant anything. The app currently constructs no commercial owner. The existing
Debug test-ad controls are separate and cannot serve as this gateway.
The existing disabled `AdvertisingGateway` does not expose loading, host, or earned/terminal
callbacks; the new provider-neutral presentation boundary supplies those without implementing
another gate or an SDK adapter. The owner rejects a gate different from the one used by the
advertising coordinator. The gateway supplies callback provenance; the current C1 repository
accepts Google Rewarded SDK evidence and rejects Google's official test-ad provenance. Supporting
another provider's evidence would require a separately reviewed repository contract change.

An explicit acquisition first reconciles existing evidence, checks for unresolved reservations,
checks advertising and Lesson Pass eligibility, and loads an ad. The caller must already have
selected the canonical pending target without discarding conflicts. Before presentation it reserves
the session and binds stable presentation and event IDs in the repository, acquires the existing
fullscreen gate, and rechecks advertising eligibility, the host, target and ad validity. The
coordinator is the sole gate owner: adapters must not acquire the gate again. Before SDK invocation,
an abort releases the exact token and cancels only the known never-presented session. A failed or
ambiguous reservation write stays in recovery. Once invocation begins, an exception does not prove
that presentation ended; only a terminal callback releases that token. Dismissal or show failure
does not establish that no earned callback can arrive and never cancels the session by itself.
The exact saved binding is re-read before invocation. Advertising, repository, host and SDK state
are separate point-in-time observations, not one atomic transaction; platform integration must
serialize its own mutable host and SDK state and invoke `acquire` on the SDK-required presentation
dispatcher. The ID source must provide globally unique stable values, and the callback clock must
provide a nonnegative wall-clock timestamp without throwing.

The state exposes presentation activity, unresolved settlement, evidence acknowledgement and exact
settlement confirmation separately. Its phases cover checking, loading, authorization, presentation,
waiting, persistence, reconciliation, completion, blocking and recovery. Repeated requests are
serialized. A callback captures the original IDs and timestamp once; duplicate callbacks cannot
change the evidence or release another presentation's token. Earned callbacks are retained by the
process-owned coordinator independently of the repository's single unconfirmed slot (C1-O1).
Recovery retries the exact evidence on an explicit trigger. A persisted acknowledgement is not an
applied reward: the coordinator confirms the exact historical event after reconciliation and reads
actual repository progress. It does not recheck consent or new-ad eligibility during settlement.
If exact settlement is confirmed but progress cannot be read, `progressPending` remains true while
acknowledgement and confirmation remain true. A terminal callback releases its token independently;
completion requires both terminal handling and an available progress result. Explicit recovery then
retrieves the result without retrying a reward grant, retaining previously obtained progress across
state transitions and never carrying it into a new operation.

When no locally owned operation exists, a noncommercial or official test-ad gateway cannot invoke
repository reconciliation through recovery. A previously authorized local commercial operation can
still settle its captured evidence after gateway properties, consent, entitlement or SDK readiness
change. If another reservation appears during loading, `IN_FLIGHT` is reported as unresolved recovery
without adopting its identity, cancelling it, or releasing its fullscreen ownership.

Constructing a repository or coordinator does not prove process death. Existing pending evidence is
reconciled before another acquisition; a stored orphan without evidence remains blocked. The only
automatic cancellation here is an operation this owner knows never invoked the SDK. Recovery of a
previous-process orphan requires a future integration to establish that no legitimate callback can
still arrive; neither Activity recreation, dismissal, caller cancellation nor a timeout proves this.
There is no automatic orphan clearing or persistent second journal. If storage becomes unavailable,
retained evidence and ambiguous identities stay in process memory for explicit retry. Process death
before durable acknowledgement can permanently lose evidence; platform commit acknowledgement is
not an absolute power-loss guarantee.

E1 must supply a process-owned host binding, unique IDs, verified non-premium entitlement, SDK
initialization and a commercial gateway with real earned callbacks, while preserving this gate and
not wiring official test ads to monetization. E1 must handle blocked/recovery outcomes without
granting from UI state. F must validate actual SDK callbacks, Activity replacement and platform
storage. The Next-Gen [single-load guide](https://developers.google.com/admob/android/next-gen/rewarded/single-load)
describes separate earned and fullscreen callbacks; it does not establish a definitive no-future-
reward guarantee following dismissal. Fake tests do not establish device callback ordering.
