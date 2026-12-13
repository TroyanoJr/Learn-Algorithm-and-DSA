package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RewardedPresentationIntentTest {
    @Test fun cancellingOneRequestDoesNotReactivateItWhenAnotherRequestStarts() {
        val first = RewardedPresentationIntent()
        assertTrue(first.isActive())
        first.cancel()
        val second = RewardedPresentationIntent()
        assertFalse(first.isActive())
        assertTrue(second.isActive())
        first.cancel()
        assertTrue(second.isActive())
    }
    @Test fun cancellingPendingLoadDoesNotWaitForSdkCompletion() = runBlocking {
        val intent = RewardedPresentationIntent()
        val entered = CompletableDeferred<Unit>()
        val sdk = CompletableDeferred<String>()
        val result = async { intent.loadWhileActive { entered.complete(Unit); sdk.await() } }
        entered.await()
        intent.cancel()
        assertNull(withTimeout(10_000) { result.await() })
        assertFalse(sdk.isCompleted)
    }

    @Test fun cancelledIntentCannotEnterInvocationAndOtherRequestRemainsValid() {
        val first = RewardedPresentationIntent()
        val second = RewardedPresentationIntent()
        var invocations = 0
        first.cancel()
        assertFalse(first.runIfActive { invocations++ })
        assertTrue(second.runIfActive { invocations++ })
        assertFalse(first.runIfActive { invocations++ })
        assertEquals(1, invocations)
    }

}
