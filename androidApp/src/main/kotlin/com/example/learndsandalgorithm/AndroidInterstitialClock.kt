package com.example.learndsandalgorithm

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.example.learndsandalgorithm.core.advertising.InterstitialClock
import com.example.learndsandalgorithm.core.advertising.PolicyTime

/** Boot identity must be an OS observation, never a newly generated process identifier. */
internal class AndroidInterstitialClock internal constructor(
    private val wall: () -> Long,
    private val elapsed: () -> Long,
    private val bootCount: () -> Int
) : InterstitialClock {
    constructor(context: Context) : this(
        System::currentTimeMillis,
        SystemClock::elapsedRealtime,
        bootReader(context.applicationContext)
    )

    override fun sample(): PolicyTime {
        val boot = bootCount()
        check(boot >= 0) { "Boot identity is unavailable" }
        val monotonic = elapsed()
        val wallTime = wall()
        check(monotonic >= 0 && wallTime >= 0) { "Invalid policy clock" }
        return PolicyTime(wallTime, monotonic, "android-boot-$boot")
    }

    companion object {
        private fun bootReader(application: Context): () -> Int {
            val resolver = application.contentResolver
            return { Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1) }
        }
    }
}
