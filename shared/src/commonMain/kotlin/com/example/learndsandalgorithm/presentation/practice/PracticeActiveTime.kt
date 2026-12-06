package com.example.learndsandalgorithm.presentation.practice

/**
 * Counts only intervals bracketed by observed lifecycle, attempt and fullscreen boundaries.
 * Callers must report every boundary in order; if a boundary may have been missed, discard the
 * open interval with [invalidateInterval]. A restored tracker never inherits an open interval.
 * This is separate from the educational duration displayed on the results screen.
 */
internal class PracticeActiveTime(restoredMillis: Long = 0L) {
    private var total = restoredMillis.coerceAtLeast(0L)
    private var anchor: Long? = null
    private var frozen = false

    /** The state describes the interval beginning at [nowMillis], not the preceding interval. */
    fun boundary(nowMillis: Long, foreground: Boolean, attempting: Boolean, fullscreen: Boolean) {
        if (frozen) return
        if (nowMillis < 0) { anchor = null; return }
        val previous = anchor
        if (previous != null) {
            if (nowMillis < previous || nowMillis - previous > Long.MAX_VALUE - total) {
                // A discontinuity makes the open interval untrustworthy.
                anchor = null
                return
            }
            total += nowMillis - previous
        }
        anchor = if (foreground && attempting && !fullscreen) nowMillis else null
    }

    fun invalidateInterval() { anchor = null }

    /** Caller first records the completion boundary with attempting=false. */
    fun freeze(): Long {
        anchor = null
        frozen = true
        return total
    }

    /** This excludes any still-open interval, making the saved value conservative. */
    fun savedMillis(): Long = total
}
