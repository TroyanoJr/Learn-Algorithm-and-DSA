package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.RewardedPresentationIntent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class RewardedPresentationIntentConcurrencyTest {
    @Test fun cancellationRacingInvocationCannotAuthorizeAnotherPresentation() {
        val intent = RewardedPresentationIntent()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val cancelStarted = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val invocation = executor.submit<Boolean> {
                intent.runIfActive {
                    entered.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val cancellation = executor.submit {
                cancelStarted.countDown()
                intent.cancel()
            }
            assertTrue(cancelStarted.await(5, TimeUnit.SECONDS))
            release.countDown()
            assertTrue(invocation.get(5, TimeUnit.SECONDS))
            cancellation.get(5, TimeUnit.SECONDS)
            var secondInvocation = false
            assertFalse(intent.runIfActive { secondInvocation = true })
            assertFalse(secondInvocation)
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }
}
