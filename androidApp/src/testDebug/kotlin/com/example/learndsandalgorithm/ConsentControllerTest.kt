package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ConsentControllerTest {
    @Test fun launchRefreshIsClaimedOnlyOnceForTheProcess(): Unit {
        val launch = ConsentLaunchRefresh()
        assertTrue(launch.claim())
        assertFalse(launch.claim())
        assertFalse(launch.claim())
        assertTrue(ConsentLaunchRefresh().claim())
    }
    @Test fun pendingRequiredFormBlocksUntilSuccessfulRetryAndObservesRevocation() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            val fake = Fake()
            val host = Any()
            fake.current = ConsentSnapshot(AdvertisingConsent.GRANTED, PrivacyRequirement.REQUIRED)
            val controller = ConsentController(graph, fake, { host }, scope)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            controller.update()
            assertEquals(AdvertisingEligibility.PERMITTED, coordinator.eligibility())
            fake.failShow = true
            fake.updateCallback(null)
            assertEquals(AdvertisingConsent.GRANTED, controller.state.value.permission)
            assertEquals(AdvertisingConsent.GRANTED, graph.requestPermission.permission.value)
            assertTrue(controller.state.value.requiredFormPending)
            assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED, coordinator.eligibility())
            fake.failShow = false
            controller.presentRequired()
            fake.formCallback(null)
            assertFalse(controller.state.value.requiredFormPending)
            assertEquals(AdvertisingEligibility.PERMITTED, coordinator.eligibility())
            controller.presentPrivacy()
            fake.current = ConsentSnapshot(AdvertisingConsent.DENIED, PrivacyRequirement.REQUIRED)
            fake.formCallback(null)
            assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED, coordinator.eligibility())
        } finally { scope.cancel() }
    }

    @Test fun staleFormCallbackCannotReleaseNewFormAfterHostReplacement() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            val fake = Fake()
            var host = Any()
            val controller = ConsentController(graph, fake, { host }, scope)
            fake.current = ConsentSnapshot(AdvertisingConsent.GRANTED, PrivacyRequirement.REQUIRED)
            controller.update()
            fake.updateCallback(null)
            val oldCallback = fake.formCallback
            host = Any()
            controller.presentRequired()
            assertEquals(1, fake.required)
            assertFalse(graph.fullscreen.isAvailable())
            oldCallback(null)
            controller.presentPrivacy()
            assertEquals(1, fake.privacy)
            oldCallback(null)
            assertFalse(graph.fullscreen.isAvailable())
            assertTrue(controller.state.value.busy)
            fake.formCallback(null)
            assertTrue(graph.fullscreen.isAvailable())
        } finally { scope.cancel() }
    }

    @Test fun cancellationBeforePresentationReleasesOwnedToken() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val graph = AdvertisingFoundation()
        val fake = Fake()
        val host = Any()
        var hostReads = 0
        val controller = ConsentController(graph, fake, {
            hostReads++
            if (hostReads == 3) job.cancel()
            host
        }, scope)
        controller.update()
        fake.updateCallback(null)
        assertEquals(0, fake.required)
        assertTrue(controller.state.value.requiredFormPending)
        assertFalse(controller.state.value.busy)
        assertTrue(graph.fullscreen.isAvailable())
    }

    @Test fun confirmedCallbackCleansUpAfterControllerScopeCancellation() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val graph = AdvertisingFoundation()
        val fake = Fake()
        val host = Any()
        val controller = ConsentController(graph, fake, { host }, scope)
        controller.update()
        fake.updateCallback(null)
        assertFalse(graph.fullscreen.isAvailable())
        scope.cancel()
        assertFalse(graph.fullscreen.isAvailable())
        fake.formCallback(null)
        assertTrue(graph.fullscreen.isAvailable())
        assertFalse(controller.state.value.busy)
        assertFalse(controller.state.value.requiredFormPending)
    }
    @Test fun privacyEntryIsVisibleOnlyWhenRequired() {
        assertFalse(PrivacyRequirement.UNKNOWN.hasPrivacyOptions())
        assertFalse(PrivacyRequirement.NOT_REQUIRED.hasPrivacyOptions())
        assertTrue(PrivacyRequirement.REQUIRED.hasPrivacyOptions())
    }
    private class Fake : ConsentBackend<Any> {
        var current = ConsentSnapshot(AdvertisingConsent.DENIED, PrivacyRequirement.UNKNOWN)
        var updates = 0
        var required = 0
        var privacy = 0
        var failUpdate = false
        var failShow = false
        var failSnapshot = false
        lateinit var updateCallback: (String?) -> Unit
        lateinit var formCallback: (String?) -> Unit
        override fun snapshot(): ConsentSnapshot { if (failSnapshot) error("snapshot"); return current }
        override fun update(host: Any, callback: (String?) -> Unit) {
            updates++
            if (failUpdate) error("update")
            updateCallback = callback
        }
        override fun showRequired(host: Any, callback: (String?) -> Unit) {
            required++
            if (failShow) error("form")
            formCallback = callback
        }
        override fun showPrivacy(host: Any, callback: (String?) -> Unit) {
            privacy++
            if (failShow) error("form")
            formCallback = callback
        }
    }

    @Test fun updateDeduplicatesAndReadsActualPermissionEvenOnError() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            val fake = Fake()
            val host = Any()
            val controller = ConsentController(graph, fake, { host }, scope)
            assertEquals(AdvertisingConsent.UNKNOWN, controller.state.value.permission)
            fake.current = ConsentSnapshot(AdvertisingConsent.GRANTED, PrivacyRequirement.REQUIRED)
            controller.update()
            controller.update()
            assertEquals(1, fake.updates)
            assertEquals(AdvertisingConsent.GRANTED, graph.requestPermission.permission.value)
            fake.current = ConsentSnapshot(AdvertisingConsent.DENIED, PrivacyRequirement.NOT_REQUIRED)
            fake.updateCallback("network error")
            assertEquals(AdvertisingConsent.DENIED, controller.state.value.permission)
            assertEquals(0, fake.required)
            assertEquals("network error", controller.state.value.error)
            fake.failSnapshot = true
            controller.update()
            fake.updateCallback("failure")
            assertEquals(AdvertisingConsent.UNKNOWN, graph.requestPermission.permission.value)
        } finally { scope.cancel() }
    }

    @Test fun successfulUpdateDoesNotInventPermissionAndBusyGatePreservesRequiredForm() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            val fake = Fake()
            val host = Any()
            val controller = ConsentController(graph, fake, { host }, scope)
            val blocker = requireNotNull(graph.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
            controller.update()
            fake.updateCallback(null)
            assertEquals(AdvertisingConsent.DENIED, controller.state.value.permission)
            assertEquals(0, fake.required)
            assertTrue(controller.state.value.requiredFormPending)
            assertTrue(graph.fullscreen.release(blocker))
            controller.presentRequired()
            assertEquals(1, fake.required)
            assertNull(graph.fullscreen.tryAcquire(FullscreenOperation.INTERSTITIAL))
            val callback = fake.formCallback
            callback(null)
            val newOwner = requireNotNull(graph.fullscreen.tryAcquire(FullscreenOperation.INTERSTITIAL))
            callback(null)
            assertFalse(graph.fullscreen.isAvailable())
            assertTrue(graph.fullscreen.release(newOwner))
        } finally { scope.cancel() }
    }

    @Test fun privacyRequiresStatusAndMaintainsGateUntilCallback() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            val fake = Fake()
            var host: Any? = Any()
            val controller = ConsentController(graph, fake, { host }, scope)
            controller.presentPrivacy()
            assertEquals(0, fake.privacy)
            fake.current = ConsentSnapshot(AdvertisingConsent.DENIED, PrivacyRequirement.REQUIRED)
            controller.update()
            fake.updateCallback("offline")
            host = null
            controller.presentPrivacy()
            assertEquals(0, fake.privacy)
            assertNotNull(controller.state.value.error)
            host = Any()
            val caller = launch(start = CoroutineStart.UNDISPATCHED) { controller.presentPrivacy(); awaitCancellation() }
            assertFalse(graph.fullscreen.isAvailable())
            caller.cancelAndJoin()
            controller.presentPrivacy()
            assertEquals(1, fake.privacy)
            assertNull(graph.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
            fake.current = ConsentSnapshot(AdvertisingConsent.GRANTED, PrivacyRequirement.REQUIRED)
            fake.formCallback(null)
            assertTrue(graph.fullscreen.isAvailable())
            assertEquals(AdvertisingConsent.GRANTED, graph.requestPermission.permission.value)
        } finally { scope.cancel() }
    }

    @Test fun previousSessionPermissionRemainsAvailableAfterUpdateError() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            val fake = Fake()
            val host = Any()
            fake.current = ConsentSnapshot(AdvertisingConsent.GRANTED, PrivacyRequirement.REQUIRED)
            val controller = ConsentController(graph, fake, { host }, scope)
            controller.update()
            assertEquals(AdvertisingConsent.GRANTED, graph.requestPermission.permission.value)
            fake.updateCallback("network failure")
            assertEquals(AdvertisingConsent.GRANTED, graph.requestPermission.permission.value)
            assertEquals(PrivacyRequirement.REQUIRED, controller.state.value.privacy)
            assertEquals(0, fake.required)
        } finally { scope.cancel() }
    }

    @Test fun missingHostAndPrivacyStatusNeverPresentForms() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val fake = Fake()
            var host: Any? = null
            val controller = ConsentController(AdvertisingFoundation(), fake, { host }, scope)
            controller.update()
            assertEquals(0, fake.updates)
            assertEquals(AdvertisingConsent.UNKNOWN, controller.state.value.permission)
            host = Any()
            fake.current = ConsentSnapshot(AdvertisingConsent.DENIED, PrivacyRequirement.NOT_REQUIRED)
            controller.update()
            fake.updateCallback("offline")
            controller.presentPrivacy()
            assertEquals(0, fake.privacy)
        } finally { scope.cancel() }
    }

    @Test fun disappearingHostKeepsRequiredFormPendingForExplicitRetry() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val fake = Fake()
            var host: Any? = Any()
            val graph = AdvertisingFoundation()
            val controller = ConsentController(graph, fake, { host }, scope)
            controller.update()
            host = null
            fake.updateCallback(null)
            assertEquals(0, fake.required)
            assertTrue(controller.state.value.requiredFormPending)
            assertTrue(graph.fullscreen.isAvailable())
            host = Any()
            controller.presentRequired()
            assertEquals(1, fake.required)
            fake.formCallback(null)
            assertFalse(controller.state.value.requiredFormPending)
        } finally { scope.cancel() }
    }

    @Test fun privacyRespectsBusyGateAndRevocationIsObserved() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            val fake = Fake()
            val host = Any()
            val controller = ConsentController(graph, fake, { host }, scope)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            fake.current = ConsentSnapshot(AdvertisingConsent.GRANTED, PrivacyRequirement.REQUIRED)
            controller.update()
            fake.updateCallback("offline")
            assertEquals(AdvertisingEligibility.PERMITTED, coordinator.eligibility())
            val blocker = requireNotNull(graph.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
            controller.presentPrivacy()
            assertEquals(0, fake.privacy)
            assertEquals("Another fullscreen operation is active", controller.state.value.error)
            assertTrue(graph.fullscreen.release(blocker))
            controller.presentPrivacy()
            assertEquals(1, fake.privacy)
            fake.current = ConsentSnapshot(AdvertisingConsent.DENIED, PrivacyRequirement.REQUIRED)
            fake.formCallback(null)
            assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED, coordinator.eligibility())
        } finally { scope.cancel() }
    }

    @Test fun staleUpdateAndSynchronousFailuresCannotCreateFalsePermission() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            val fake = Fake()
            val host = Any()
            val controller = ConsentController(graph, fake, { host }, scope)
            fake.failUpdate = true
            controller.update()
            assertEquals(AdvertisingConsent.DENIED, controller.state.value.permission)
            assertNotNull(controller.state.value.error)
            fake.failUpdate = false
            controller.update()
            val stale = fake.updateCallback
            stale("first failed")
            controller.update()
            fake.current = ConsentSnapshot(AdvertisingConsent.GRANTED, PrivacyRequirement.NOT_REQUIRED)
            stale(null)
            assertTrue(controller.state.value.busy)
            assertEquals(AdvertisingConsent.DENIED, controller.state.value.permission)
            fake.failShow = true
            fake.updateCallback(null)
            assertEquals(1, fake.required)
            assertTrue(graph.fullscreen.isAvailable())
            assertNotNull(controller.state.value.error)
            assertTrue(controller.state.value.requiredFormPending)
            fake.failShow = false
            controller.presentRequired()
            assertEquals(2, fake.required)
            fake.formCallback(null)
            assertFalse(controller.state.value.requiredFormPending)
        } finally { scope.cancel() }
    }
}
