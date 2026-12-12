package com.example.learndsandalgorithm

import android.os.Build
import android.os.SystemClock
import com.example.learndsandalgorithm.core.advertising.InterstitialClock
import com.example.learndsandalgorithm.core.advertising.PolicyClockRecoveryAuthority
import com.example.learndsandalgorithm.core.advertising.PolicyTime

/** Android's independent network clock is not tamper-proof and may be unavailable or
 * inaccurate. Refuse recovery unless two samples agree within the policy's 1s tolerance.
 * recoverClock itself carries counters forward and starts conservative holds. */
internal class AndroidPolicyClockRecoveryAuthority(
    private val clock: InterstitialClock,
    private val networkTime: () -> Long? = {
        if (Build.VERSION.SDK_INT >= 33) SystemClock.currentNetworkTimeClock().millis() else null
    }
) : PolicyClockRecoveryAuthority {
    override fun verifies(previous: PolicyTime, replacement: PolicyTime): Boolean {
        return try {
            val before = clock.sample()
            val first = networkTime() ?: return false
            val second = networkTime() ?: return false
            val after = clock.sample()
            if (replacement.bootId != before.bootId || before.bootId != after.bootId ||
                before.elapsedMillis < replacement.elapsedMillis || after.elapsedMillis < before.elapsedMillis ||
                (previous.bootId == replacement.bootId && replacement.elapsedMillis < previous.elapsedMillis) ||
                first < 0 || second < first || replacement.wallMillis < previous.wallMillis) return false
            val elapsed = after.elapsedMillis - replacement.elapsedMillis
            if (replacement.wallMillis > Long.MAX_VALUE - elapsed) return false
            val expected = replacement.wallMillis + elapsed
            val difference = if (second >= expected) second - expected else expected - second
            val sampleWindow = after.elapsedMillis - before.elapsedMillis
            sampleWindow <= Long.MAX_VALUE - 1_000L && second - first <= sampleWindow + 1_000L && difference <= 1_000L
        } catch (_: Exception) { false }
    }
}
