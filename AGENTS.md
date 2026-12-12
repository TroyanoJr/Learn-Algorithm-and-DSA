# Learn DS and Algorithms — agent instructions

## Workflow
- Read `docs/DEVELOPMENT_HANDOFF.md` and the current task. Implement the requested complex source changes and focused regression test code directly in the repository; take routine implementation decisions within scope. Do not stop at diagnosis when safe implementation is possible.
- The user and ChatGPT own architecture, product decisions, routine edits, acceptance and local validation. **Do not run Gradle, compile, build, execute tests, install, launch emulators or perform final Git validation.** Static checks and read-only Git inspection are allowed.
- Preserve pre-existing changes. No commits, reset, stash, destructive operations, signing changes or secret exposure. No unrelated refactoring, dependency changes or new services without approval.
- Prefer the smallest coherent implementation. Inspect relevant files only; avoid repeated audits. Use the normal mode by default; Goal is reserved for explicitly authorized complex work.

## Product guarantees
- Preserve Kotlin Multiplatform contracts, educational functionality and Geometry-First visualizer parity: full initial fit, legibility, no clipping/overlap, pan/zoom and visible Steps/Current Operation. Visual redesign requires approval.
- Preserve existing access, monetization, fullscreen ownership, consent, entitlement and durable recovery contracts. Test ads/simulations remain isolated from production; no fabricated authority, rewards or live ad/purchase activation. Premium and UNKNOWN suppress advertising. UMP permission does not imply personalization consent.
- Lesson Pass: two credits for one lesson, 12 hours, max two activations and one active pass, explicit conflict confirmation and protected complete rewards. Preserve original reward identity and idempotency. No topic passes or XP rewards.
- Interstitials only at authorized post-completion transitions, with immediate navigation if unavailable. First session suppressed; 30-minute background gap; 20–30 minutes active use; at least two qualifying activities; 20-minute Rewarded dismissal cooldown; max three/session and five/UTC day; preserve Practice eligibility/cooldown. No ads inside activities or at ordinary navigation/launch/exit/unlock.
- Fail closed on inconsistent commercial records without deleting legitimate evidence. Missing records or timeouts alone are not proof. Local startup marker is not tamper-proof. Preserve explicit security boundaries; report a concrete decision if one is genuinely required.

## Completion
Implement and write tests, then report exact changed paths, decisions, test coverage, suggested local commands and outstanding limitations. Do not claim unexecuted tests passed, update the validated baseline without user results, or advance to a different batch autonomously.
