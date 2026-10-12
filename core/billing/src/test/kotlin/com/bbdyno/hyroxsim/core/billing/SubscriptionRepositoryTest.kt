package com.bbdyno.hyroxsim.core.billing

import android.app.Activity
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

private class FakeGateway : BillingGateway {
    override val purchaseUpdates = MutableSharedFlow<PurchaseUpdate>(extraBufferCapacity = 8)
    var purchases: BillingOutcome<List<OwnedPurchase>> = BillingOutcome.Success(emptyList())
    var plans: BillingOutcome<List<SubscriptionPlan>> = BillingOutcome.Failure("not set")
    val acknowledged = mutableListOf<String>()
    var queries = 0

    override suspend fun queryPurchases(): BillingOutcome<List<OwnedPurchase>> {
        queries += 1
        return purchases
    }

    override suspend fun queryPlans() = plans

    override suspend fun acknowledge(purchaseToken: String): Boolean {
        acknowledged += purchaseToken
        return true
    }

    override suspend fun launchPurchase(activity: Activity, plan: SubscriptionPlan) = PurchaseLaunch.Launched
}

private class MemoryCache(var tier: AccessTier? = null, var debug: AccessTier? = null) : TierCache {
    override fun loadTier() = tier
    override fun saveTier(tier: AccessTier) { this.tier = tier }
    override fun loadDebugOverride() = debug
    override fun saveDebugOverride(tier: AccessTier?) { debug = tier }
}

private fun subscription(
    token: String = "t1",
    state: OwnedPurchase.State = OwnedPurchase.State.Purchased,
    acknowledged: Boolean = false,
    product: String = SubscriptionProducts.PRODUCT_ID,
) = OwnedPurchase(listOf(product), token, state, acknowledged)

@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionRepositoryTest {

    private fun TestScope.repository(
        gateway: FakeGateway,
        cache: MemoryCache = MemoryCache(),
        debug: Boolean = false,
    ) = SubscriptionRepository(gateway, cache, backgroundScope + UnconfinedTestDispatcher(testScheduler), debug)

    @Test
    fun startsFreeWithNothingCached() = runTest {
        val repo = repository(FakeGateway())
        assertEquals(AccessTier.Free, repo.tier.value)
        assertFalse(repo.gate.canOpenHistory(5))
    }

    @Test
    fun startsFromTheCachedTier_beforeTheStoreAnswers() = runTest {
        val repo = repository(FakeGateway(), MemoryCache(tier = AccessTier.Subscriber))
        assertEquals(AccessTier.Subscriber, repo.tier.value)
    }

    @Test
    fun activePurchaseMakesASubscriber_andIsAcknowledgedOnce() = runTest {
        val gateway = FakeGateway().apply { purchases = BillingOutcome.Success(listOf(subscription())) }
        val cache = MemoryCache()
        val repo = repository(gateway, cache)

        assertTrue(repo.refresh())

        assertEquals(AccessTier.Subscriber, repo.tier.value)
        assertEquals(AccessTier.Subscriber, cache.tier)
        assertEquals(listOf("t1"), gateway.acknowledged)

        // 이미 승인된 구매는 다시 승인하지 않는다.
        gateway.purchases = BillingOutcome.Success(listOf(subscription(acknowledged = true)))
        repo.refresh()
        assertEquals(listOf("t1"), gateway.acknowledged)
    }

    @Test
    fun pendingOrUnrelatedPurchasesDoNotUnlock() = runTest {
        val gateway = FakeGateway().apply {
            purchases = BillingOutcome.Success(
                listOf(
                    subscription(token = "pending", state = OwnedPurchase.State.Pending),
                    subscription(token = "other", product = "something_else"),
                ),
            )
        }
        val repo = repository(gateway)
        repo.refresh()
        assertEquals(AccessTier.Free, repo.tier.value)
        assertTrue("a pending purchase must not be acknowledged", gateway.acknowledged.isEmpty())
    }

    @Test
    fun expiredSubscriptionDropsBackToFree() = runTest {
        val gateway = FakeGateway()
        val cache = MemoryCache(tier = AccessTier.Subscriber)
        val repo = repository(gateway, cache)

        repo.refresh() // 스토어가 "구매 없음" 이라고 확실히 답했다.

        assertEquals(AccessTier.Free, repo.tier.value)
        assertEquals(AccessTier.Free, cache.tier)
    }

    /** 네트워크가 없다는 이유로 구독자를 무료로 떨어뜨리지 않는다. */
    @Test
    fun failedQueryKeepsTheCachedTier() = runTest {
        val gateway = FakeGateway().apply { purchases = BillingOutcome.Failure("offline") }
        val cache = MemoryCache(tier = AccessTier.Subscriber)
        val repo = repository(gateway, cache)

        assertFalse(repo.refresh())

        assertEquals(AccessTier.Subscriber, repo.tier.value)
        assertEquals(AccessTier.Subscriber, cache.tier)
    }

    @Test
    fun startRefreshes_andPurchaseUpdatesRefreshAgain() = runTest {
        val gateway = FakeGateway()
        val repo = repository(gateway)
        val events = mutableListOf<PurchaseUpdate>()
        val job = (backgroundScope + UnconfinedTestDispatcher(testScheduler)).launch {
            repo.purchaseEvents.collect { events += it }
        }

        repo.start()
        assertEquals(1, gateway.queries)
        assertEquals(AccessTier.Free, repo.tier.value)

        gateway.purchases = BillingOutcome.Success(listOf(subscription()))
        gateway.purchaseUpdates.emit(PurchaseUpdate.Changed)

        assertEquals(2, gateway.queries)
        assertEquals(AccessTier.Subscriber, repo.tier.value)

        // 취소는 다시 조회하지 않지만 화면에는 알려 준다.
        gateway.purchaseUpdates.emit(PurchaseUpdate.Cancelled)
        assertEquals(2, gateway.queries)
        assertEquals(listOf(PurchaseUpdate.Changed, PurchaseUpdate.Cancelled), events)

        repo.start() // 두 번 불러도 한 번만 듣는다.
        assertEquals(2, gateway.queries)
        job.cancel()
    }

    @Test
    fun restoreReportsWhatItFound() = runTest {
        val gateway = FakeGateway()
        val repo = repository(gateway)

        assertEquals(RestoreResult.NothingToRestore, repo.restore())

        gateway.purchases = BillingOutcome.Success(listOf(subscription()))
        assertEquals(RestoreResult.Restored, repo.restore())
        assertEquals(AccessTier.Subscriber, repo.tier.value)

        gateway.purchases = BillingOutcome.Failure("offline")
        assertEquals(RestoreResult.Failed, repo.restore())
        assertEquals("still a subscriber after a failed restore", AccessTier.Subscriber, repo.tier.value)
    }

    @Test
    fun debugOverrideWinsOnlyInDebugBuilds() = runTest {
        val gateway = FakeGateway()
        val cache = MemoryCache()
        val debugRepo = repository(gateway, cache, debug = true)

        debugRepo.setDebugOverride(AccessTier.Subscriber)
        assertEquals(AccessTier.Subscriber, debugRepo.tier.value)
        debugRepo.refresh() // 스토어는 "구매 없음" — 그래도 강제 등급이 이긴다.
        assertEquals(AccessTier.Subscriber, debugRepo.tier.value)
        assertEquals("the real tier is still recorded underneath", AccessTier.Free, cache.tier)

        // 다시 켜도 유지된다.
        assertEquals(AccessTier.Subscriber, repository(gateway, cache, debug = true).tier.value)

        debugRepo.setDebugOverride(null)
        assertEquals(AccessTier.Free, debugRepo.tier.value)
        assertNull(cache.debug)

        // 릴리스 빌드: 저장된 강제 등급이 있어도 읽지 않고, 설정도 무시한다.
        val releaseRepo = repository(gateway, MemoryCache(debug = AccessTier.Subscriber), debug = false)
        assertEquals(AccessTier.Free, releaseRepo.tier.value)
        releaseRepo.setDebugOverride(AccessTier.Subscriber)
        assertEquals(AccessTier.Free, releaseRepo.tier.value)
    }
}

class PlanPricingTest {

    private fun plan(basePlan: String, micros: Long, currency: String = "KRW") =
        SubscriptionPlan(basePlan, "token-$basePlan", "", micros, currency, if (basePlan == "yearly") "P1Y" else "P1M")

    /** 29,000원/년, 4,900원/월 → 월 2,417원 · 51% 절약 (iOS 페이월과 같은 숫자). */
    @Test
    fun yearlyNoteUsesStorePrices() {
        val note = PlanPricing.yearlyNote(
            plan("yearly", 29_000_000_000L), plan("monthly", 4_900_000_000L), Locale.KOREA,
        )
        assertEquals("₩2,417", note.perMonthText)
        assertEquals(51, note.savingPercent)
    }

    @Test
    fun otherCurrenciesKeepTheirDecimals() {
        val note = PlanPricing.yearlyNote(
            plan("yearly", 19_990_000L, "USD"), plan("monthly", 3_490_000L, "USD"), Locale.US,
        )
        assertEquals("$1.67", note.perMonthText)
        assertEquals(52, note.savingPercent)
    }

    @Test
    fun noSavingIsNotAdvertised() {
        val yearly = plan("yearly", 60_000_000_000L)
        assertNull(PlanPricing.yearlyNote(yearly, null, Locale.KOREA).savingPercent)
        assertNull(PlanPricing.yearlyNote(yearly, plan("monthly", 4_900_000_000L), Locale.KOREA).savingPercent)
        assertNull(PlanPricing.yearlyNote(yearly, plan("monthly", 5_000_000L, "USD"), Locale.KOREA).savingPercent)
    }
}
