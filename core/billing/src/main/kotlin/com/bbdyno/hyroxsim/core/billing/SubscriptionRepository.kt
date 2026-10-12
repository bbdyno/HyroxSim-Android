package com.bbdyno.hyroxsim.core.billing

import android.app.Activity
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import com.bbdyno.hyroxsim.core.domain.subscription.FeatureGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 마지막으로 확인한 등급을 기기에 남겨 두는 곳. 오프라인으로 켜도 구독자가 잠기지 않게 한다. */
interface TierCache {
    fun loadTier(): AccessTier?
    fun saveTier(tier: AccessTier)

    /** 디버그 빌드에서 등급을 강제로 정해 둔 값. 없으면 null. */
    fun loadDebugOverride(): AccessTier?
    fun saveDebugOverride(tier: AccessTier?)
}

enum class RestoreResult { Restored, NothingToRestore, Failed }

/**
 * 구독 등급의 단일 출처.
 *
 * - 등급을 [tier] 흐름으로 내보낸다. 처음 값은 캐시에 남은 마지막 등급이다.
 * - 앱 시작과 구매 변경 때 스토어에 다시 묻는다. **조회가 실패하면 캐시 값을 그대로 둔다** —
 *   네트워크가 없다는 이유로 구독자를 무료로 떨어뜨리지 않는다.
 * - 완료된 구매는 승인(acknowledge)한다. 승인하지 않으면 Play 가 3일 뒤 환불한다.
 *
 * 안드로이드 앱은 유료로 나간 적이 없어서 등급은 무료 / 구독 두 가지다.
 */
class SubscriptionRepository(
    private val gateway: BillingGateway,
    private val cache: TierCache,
    private val scope: CoroutineScope,
    /** 디버그 빌드에서만 true. 릴리스에서는 강제 등급을 읽지도 쓰지도 않는다. */
    private val debugOverridesEnabled: Boolean = false,
) {
    private val refreshLock = Mutex()
    private var started = false
    private var debugOverride: AccessTier? = if (debugOverridesEnabled) cache.loadDebugOverride() else null

    private val _tier = MutableStateFlow(debugOverride ?: cache.loadTier() ?: AccessTier.Free)
    val tier: StateFlow<AccessTier> = _tier.asStateFlow()

    private val _purchaseEvents = MutableSharedFlow<PurchaseUpdate>(extraBufferCapacity = 4)
    /** 결제 화면이 닫힌 뒤의 결과. 페이월이 메시지를 띄울 때 쓴다. */
    val purchaseEvents: SharedFlow<PurchaseUpdate> = _purchaseEvents.asSharedFlow()

    val gate: FeatureGate get() = FeatureGate(_tier.value)

    val debugOverrideTier: AccessTier? get() = debugOverride

    /** 앱 시작 때 한 번. 구매 변경을 듣기 시작하고 지금 상태를 확인한다. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            gateway.purchaseUpdates.collect { update ->
                if (update == PurchaseUpdate.Changed) refresh()
                _purchaseEvents.emit(update)
            }
        }
        scope.launch { refresh() }
    }

    /**
     * 스토어에 구매를 물어 등급을 다시 정한다.
     * @return 조회에 성공했으면 true. 실패하면 등급은 바뀌지 않는다.
     */
    suspend fun refresh(): Boolean = refreshLock.withLock {
        when (val outcome = gateway.queryPurchases()) {
            is BillingOutcome.Failure -> false
            is BillingOutcome.Success -> {
                val active = outcome.value.filter {
                    SubscriptionProducts.PRODUCT_ID in it.productIds && it.state == OwnedPurchase.State.Purchased
                }
                for (purchase in active) {
                    if (!purchase.isAcknowledged) gateway.acknowledge(purchase.purchaseToken)
                }
                val resolved = if (active.isNotEmpty()) AccessTier.Subscriber else AccessTier.Free
                cache.saveTier(resolved)
                _tier.value = debugOverride ?: resolved
                true
            }
        }
    }

    /** "구매 복원". Play 는 계정에 묶인 구매를 조회만 하면 되살린다. */
    suspend fun restore(): RestoreResult {
        if (!refresh()) return RestoreResult.Failed
        return if ((cache.loadTier() ?: AccessTier.Free).isUnlocked) RestoreResult.Restored
        else RestoreResult.NothingToRestore
    }

    /** 디버그 빌드에서 켜면, 스토어에서 요금제를 못 받았을 때 예시 요금제를 대신 돌려준다. */
    var debugSamplePlans: Boolean = false
        set(value) {
            field = value && debugOverridesEnabled
        }

    /** 방금 돌려준 요금제가 예시(스토어 값이 아님)인지. 화면이 그렇다고 밝혀야 한다. */
    var lastPlansWereSamples: Boolean = false
        private set

    suspend fun loadPlans(): BillingOutcome<List<SubscriptionPlan>> {
        val outcome = gateway.queryPlans()
        lastPlansWereSamples = false
        if (outcome is BillingOutcome.Failure && debugSamplePlans) {
            lastPlansWereSamples = true
            return BillingOutcome.Success(SAMPLE_PLANS)
        }
        return outcome
    }

    suspend fun purchase(activity: Activity, plan: SubscriptionPlan): PurchaseLaunch =
        gateway.launchPurchase(activity, plan)

    private companion object {
        /** 에뮬레이터에서 페이월 배치를 확인하려는 값. 릴리스 빌드에서는 쓰이지 않는다. */
        val SAMPLE_PLANS = listOf(
            SubscriptionPlan(SubscriptionProducts.BASE_PLAN_YEARLY, "", "₩29,000", 29_000_000_000L, "KRW", "P1Y"),
            SubscriptionPlan(SubscriptionProducts.BASE_PLAN_MONTHLY, "", "₩4,900", 4_900_000_000L, "KRW", "P1M"),
        )
    }

    /**
     * 디버그 빌드에서 등급을 강제로 정한다 (에뮬레이터에서 두 등급을 모두 보려고).
     * null 을 넘기면 강제를 풀고 실제 등급으로 돌아간다. 릴리스 빌드에서는 아무 일도 하지 않는다.
     */
    fun setDebugOverride(tier: AccessTier?) {
        if (!debugOverridesEnabled) return
        debugOverride = tier
        cache.saveDebugOverride(tier)
        _tier.value = tier ?: cache.loadTier() ?: AccessTier.Free
    }
}
