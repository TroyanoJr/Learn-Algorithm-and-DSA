package com.example.learndsandalgorithm.core.advertising

/**
 * Optional process-owned observer. UI notifications are not durable proof or policy authority.
 * An implementation must independently verify authorization and exact attempt association,
 * durably own its sequence, and observe every lifecycle and fullscreen boundary before it may
 * make a confirmed completion available through PracticeCompletionProducer.
 * Calls occur on the UI path and must be nonblocking. No method may retain a screen, Activity,
 * or navigation callback.
 */
interface PracticeAttemptEvents {
    fun started(attemptId: String, questionIds: List<String>)
    /** Restoration is only a claim to reconcile against the original producer record. */
    fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?)
    /** Opaque per-composition token; it must not reference an Activity, screen or callback. */
    fun visible(attemptId: String, screenOwner: Any) = Unit
    /** Screen disposal is not proof of abandonment; restoration may resume the same attempt. */
    fun suspended(attemptId: String, screenOwner: Any) = Unit
    fun answered(attemptId: String, questionId: String, screenOwner: Any)
    fun completed(attemptId: String, screenOwner: Any)
    fun abandoned(attemptId: String, screenOwner: Any)
}

/** Optional producer-side admission, evaluated on the ordered consumer before tracker mutation. */
internal interface PracticeAttemptAdmission {
    fun acceptsStart(attemptId: String, questionIds: List<String>): Boolean
    fun acceptsRestore(
        attemptId: String,
        questionIds: List<String>
    ): Boolean = false
}
