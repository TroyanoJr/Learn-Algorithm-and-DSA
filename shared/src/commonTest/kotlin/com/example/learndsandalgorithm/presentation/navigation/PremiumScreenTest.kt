package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.*
import androidx.compose.ui.unit.dp

class PremiumScreenTest {
    private class Storage : MonetizationStorage {
        var record: String? = null
        var writes = 0
        override fun read() = record
        override fun write(record: String) { writes++; this.record = record }
    }
    private fun repository(storage: Storage, provider: PremiumEntitlementProvider) =
        MonetizationRepository(ContentRepositoryImpl { error("Content is not needed") }, storage, premium = provider)

    @Test fun heroAdaptsWithinReadableBounds() {
        assertEquals(72.dp, premiumHeroHeight(400.dp))
        assertTrue(premiumHeroHeight(800.dp) in 103.dp..105.dp)
        assertEquals(120.dp, premiumHeroHeight(1200.dp))
    }

    @Test fun statesDistinguishLoadingFreeActiveAndFailure() {
        assertEquals("Checking Premium status", premiumSettingsPresentation(PremiumEntitlementState.LOADING).title)
        assertFalse(showPremiumPurchase(PremiumEntitlementState.LOADING))
        assertEquals("Learn DSA Premium", premiumSettingsPresentation(PremiumEntitlementState.FREE).title)
        assertTrue(premiumSettingsPresentation(PremiumEntitlementState.FREE).showUpgrade)
        assertTrue(showPremiumPurchase(PremiumEntitlementState.FREE))
        assertEquals("Active", premiumSettingsPresentation(PremiumEntitlementState.ACTIVE).detail)
        assertFalse(premiumSettingsPresentation(PremiumEntitlementState.ACTIVE).showUpgrade)
        assertFalse(showPremiumPurchase(PremiumEntitlementState.ACTIVE))
        assertEquals("Premium status unavailable", premiumSettingsPresentation(PremiumEntitlementState.FAILED).title)
        assertFalse(showPremiumPurchase(PremiumEntitlementState.FAILED))
    }

    @Test fun verifiedEntitlementAndProviderFailuresAreNotConflated(): Unit = runBlocking {
        val storage = Storage()
        var premium = false
        val repo = repository(storage, PremiumEntitlementProvider { premium })
        assertEquals(PremiumEntitlementState.FREE, loadPremiumEntitlement(repo))
        premium = true
        assertEquals(PremiumEntitlementState.ACTIVE, loadPremiumEntitlement(repo))
        storage.record = "corrupt temporary pass record"
        assertEquals(PremiumEntitlementState.ACTIVE, loadPremiumEntitlement(repo))
        val failed = repository(Storage(), PremiumEntitlementProvider { error("provider unavailable") })
        assertEquals(PremiumEntitlementState.FAILED, loadPremiumEntitlement(failed))
        val cancelled = repository(Storage(), PremiumEntitlementProvider { throw CancellationException("cancel") })
        assertFailsWith<CancellationException> { loadPremiumEntitlement(cancelled) }
    }

    @Test fun unavailableActionsDoNotChangeEntitlementOrStorage(): Unit = runBlocking {
        val storage = Storage()
        val repository = repository(storage, PremiumEntitlementProvider { false })
        val initial = loadPremiumEntitlement(repository)
        PremiumPlaceholderAction.entries.forEach { action ->
            assertTrue(premiumPlaceholderMessage(action).contains("not available"))
        }
        assertEquals(initial, loadPremiumEntitlement(repository))
        assertEquals(PremiumEntitlementState.FREE, initial)
        assertEquals(0, storage.writes)
        assertNull(storage.record)
    }
}
