# Future advertising transition contract

> Historical contract: the owner-confirmed Batch 4.5 simplification supersedes its 20–30 minute
> interval, 20-minute Rewarded cooldown, three-per-session cap and repeated-question-set
> cooldown. The approved replacements are 15 minutes active use, 10 minutes after Rewarded
> dismissal, five per UTC day, and no session cap or repeated-quiz cooldown. The owner removed
> first-session suppression and the two-activity minimum on December 18, 2026. See the 4.6H.2-R1 handoff.

This records the approved future Batch 4.3 policy. Advertising is not implemented here. Production advertising remains disabled until Billing integration and entitlement verification have been validated. AdMob is the initial provider; integration should remain provider-neutral where appropriate, and development must use test advertisements and simulations.

The approved products are a Lesson Pass requiring two rewarded ads for 12 hours of access to its lesson and Lifetime Premium providing permanent access without advertising. There is no Topic Pass. Rewarded advertisements do not award educational XP.

## Entitlement and transitions

Advertising is permitted only for verified non-Premium users. Verified Lifetime Premium suppresses all advertising; unknown or unavailable Premium verification also suppresses it.

An interstitial may be considered only at these transitions:

- After a newly completed lesson, once completion and XP have been persisted, the celebration has finished, and the user chooses Continue.
- After a fully completed eligible Practice attempt reaches its results and correction screen and the user chooses Back to Practice.
- After topic completion through its final newly completed lesson; the topic and final lesson count as one qualifying activity.

Never interrupt educational activities, animations, visualizers, quizzes, celebrations, or answer review. Never show an interstitial during launch, resume, exit, tab changes, Settings navigation, lesson opening, visualizer closing, abandoned attempts, ordinary back navigation, unlock flows, or Premium flows. Preserve the existing completion, navigation, and authorization transition contract.

## Eligibility and frequency

Every applicable condition must be satisfied:

- Verified non-Premium entitlement, required consent and advertising eligibility, a valid foreground Activity, an interstitial ready for immediate presentation, and no other fullscreen advertisement or conflicting presentation.
- The entire first session has ended. A new session begins after at least 30 minutes in the background.
- A variable interval of 20–30 minutes of accumulated active app usage has elapsed. Eligible active usage accumulates across sessions.
- At least two new qualifying educational activities have occurred; repeating a completed lesson does not qualify, and topic completion and its final lesson are not double-counted.
- At least 20 minutes of real elapsed time have passed after dismissal of a rewarded advertisement.
- No more than three interstitials per session and five per UTC day. Use conservative clock handling and UTC daily accounting.
- Repeated identical Practice question sets observe a 30-minute cooldown.

The future Practice model requires exactly eight questions per questionnaire. A qualifying attempt has all eight answered, reaches the completed results and correction flow, and has at least 60 seconds of active attempt time. There is no minimum score. Abandoned or incomplete attempts do not qualify. Practice standardization belongs to a later implementation phase.

If an advertisement is unavailable, fails, lacks consent, or cannot be presented safely, continue navigation immediately. Do not block navigation, wait for loading, or queue an advertisement for an unrelated transition.

Do not introduce banners, native advertisements, App Open ads, rewarded interstitials, offerwalls, subscriptions, additional advertising SDKs, backend services, or analytics without separate approval.
