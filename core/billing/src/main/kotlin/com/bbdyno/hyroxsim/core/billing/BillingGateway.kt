package com.bbdyno.hyroxsim.core.billing

import android.app.Activity
import kotlinx.coroutines.flow.Flow

/** Play Console 에 만들어야 하는 상품. README 의 "구독 상품" 절과 같은 값이다. */
object SubscriptionProducts {
    /** 구독 상품 ID. */
    const val PRODUCT_ID = "hyroxsim_pro"
    /** 기본 요금제 ID. */
    const val BASE_PLAN_MONTHLY = "monthly"
    const val BASE_PLAN_YEARLY = "yearly"
}

/** 사용자가 가진 구매 한 건. */
data class OwnedPurchase(
    val productIds: List<String>,
    val purchaseToken: String,
    val state: State,
    val isAcknowledged: Boolean,
) {
    enum class State { Purchased, Pending, Unspecified }
}

/** 스토어가 돌려준 요금제. 가격은 항상 스토어 값을 그대로 쓴다 — 앱에 적어 두지 않는다. */
data class SubscriptionPlan(
    val basePlanId: String,
    /** 결제 흐름을 시작할 때 넘기는 값. */
    val offerToken: String,
    /** 스토어가 사용자 통화·지역에 맞춰 만든 표시용 가격 (예: `₩29,000`). */
    val formattedPrice: String,
    val priceMicros: Long,
    val currencyCode: String,
    /** ISO 8601 기간 (`P1M`, `P1Y`). */
    val billingPeriod: String,
) {
    val isYearly: Boolean get() = basePlanId == SubscriptionProducts.BASE_PLAN_YEARLY
}

/** 스토어 호출 결과. 실패는 예외가 아니라 값으로 돌려준다 — 오프라인은 흔한 일이다. */
sealed interface BillingOutcome<out T> {
    data class Success<T>(val value: T) : BillingOutcome<T>
    data class Failure(val reason: String) : BillingOutcome<Nothing>
}

/** 결제 화면을 띄운 결과 (구매 완료가 아니다 — 완료는 [BillingGateway.purchaseUpdates] 로 온다). */
enum class PurchaseLaunch { Launched, Failed }

/**
 * Play 결제 클라이언트를 가린 인터페이스. 등급 판단([SubscriptionRepository])을 스토어 없이
 * 테스트할 수 있게 한다.
 */
interface BillingGateway {
    /** 구매 상태가 바뀔 때마다 한 번씩. 값은 "다시 조회하라" 는 신호일 뿐이다. */
    val purchaseUpdates: Flow<PurchaseUpdate>

    suspend fun queryPurchases(): BillingOutcome<List<OwnedPurchase>>
    suspend fun queryPlans(): BillingOutcome<List<SubscriptionPlan>>
    suspend fun acknowledge(purchaseToken: String): Boolean
    suspend fun launchPurchase(activity: Activity, plan: SubscriptionPlan): PurchaseLaunch
}

enum class PurchaseUpdate {
    /** 구매가 들어왔다 (완료 또는 대기). */
    Changed,
    /** 사용자가 결제 화면을 닫았다. */
    Cancelled,
    /** 결제가 실패했다. 청구되지 않았다. */
    Failed,
}
