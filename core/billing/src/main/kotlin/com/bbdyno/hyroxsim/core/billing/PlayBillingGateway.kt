package com.bbdyno.hyroxsim.core.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Google Play Billing 구현.
 *
 * 연결은 필요할 때 맺고, 끊기면 다음 호출에서 다시 맺는다. 어떤 호출도 예외를 밖으로 내지
 * 않는다 — Play 스토어가 없는 기기(에뮬레이터 일부)나 오프라인에서도 앱은 무료 범위로 돈다.
 */
class PlayBillingGateway(context: Context) : BillingGateway {

    private val updates = MutableSharedFlow<PurchaseUpdate>(extraBufferCapacity = 8)
    override val purchaseUpdates: Flow<PurchaseUpdate> = updates.asSharedFlow()

    private val listener = PurchasesUpdatedListener { result, _ ->
        val update = when (result.responseCode) {
            BillingClient.BillingResponseCode.OK,
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> PurchaseUpdate.Changed
            BillingClient.BillingResponseCode.USER_CANCELED -> PurchaseUpdate.Cancelled
            else -> PurchaseUpdate.Failed
        }
        updates.tryEmit(update)
    }

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(listener)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    private val connectLock = Mutex()
    /** 마지막으로 조회한 상품 정보. 결제 흐름을 시작할 때 다시 쓴다. */
    @Volatile
    private var productDetails: ProductDetails? = null

    private suspend fun ensureConnected(): Boolean = connectLock.withLock {
        if (client.isReady) return@withLock true
        runCatching {
            suspendCancellableCoroutine { continuation ->
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (continuation.isActive) {
                            continuation.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                        }
                    }

                    override fun onBillingServiceDisconnected() {
                        if (continuation.isActive) continuation.resume(false)
                    }
                })
            }
        }.getOrDefault(false)
    }

    override suspend fun queryPurchases(): BillingOutcome<List<OwnedPurchase>> = guarded("queryPurchases") {
        if (!ensureConnected()) return@guarded BillingOutcome.Failure("billing service unavailable")
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        val (billingResult, purchases) = suspendCancellableCoroutine { continuation ->
            client.queryPurchasesAsync(params) { result, list ->
                if (continuation.isActive) continuation.resume(result to list)
            }
        }
        if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            return@guarded BillingOutcome.Failure(describe(billingResult))
        }
        BillingOutcome.Success(
            purchases.map { purchase ->
                OwnedPurchase(
                    productIds = purchase.products,
                    purchaseToken = purchase.purchaseToken,
                    state = when (purchase.purchaseState) {
                        Purchase.PurchaseState.PURCHASED -> OwnedPurchase.State.Purchased
                        Purchase.PurchaseState.PENDING -> OwnedPurchase.State.Pending
                        else -> OwnedPurchase.State.Unspecified
                    },
                    isAcknowledged = purchase.isAcknowledged,
                )
            },
        )
    }

    override suspend fun queryPlans(): BillingOutcome<List<SubscriptionPlan>> = guarded("queryPlans") {
        if (!ensureConnected()) return@guarded BillingOutcome.Failure("billing service unavailable")
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(SubscriptionProducts.PRODUCT_ID)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
        val (billingResult, found) = suspendCancellableCoroutine { continuation ->
            client.queryProductDetailsAsync(params) { result, response ->
                if (continuation.isActive) continuation.resume(result to response.productDetailsList)
            }
        }
        if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            return@guarded BillingOutcome.Failure(describe(billingResult))
        }
        val details = found.firstOrNull { it.productId == SubscriptionProducts.PRODUCT_ID }
            ?: return@guarded BillingOutcome.Failure("product '${SubscriptionProducts.PRODUCT_ID}' not found")
        productDetails = details

        val wanted = listOf(SubscriptionProducts.BASE_PLAN_YEARLY, SubscriptionProducts.BASE_PLAN_MONTHLY)
        val plans = wanted.mapNotNull { basePlanId ->
            // 같은 기본 요금제에 할인 오퍼가 붙어 있을 수 있다. 오퍼 ID 가 없는 기본 오퍼를 쓴다.
            val offers = details.subscriptionOfferDetails.orEmpty().filter { it.basePlanId == basePlanId }
            val offer = offers.firstOrNull { it.offerId == null } ?: offers.firstOrNull() ?: return@mapNotNull null
            // 마지막 단계가 정가로 반복되는 구간이다.
            val phase = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
            SubscriptionPlan(
                basePlanId = basePlanId,
                offerToken = offer.offerToken,
                formattedPrice = phase.formattedPrice,
                priceMicros = phase.priceAmountMicros,
                currencyCode = phase.priceCurrencyCode,
                billingPeriod = phase.billingPeriod,
            )
        }
        if (plans.isEmpty()) BillingOutcome.Failure("no base plans on '${SubscriptionProducts.PRODUCT_ID}'")
        else BillingOutcome.Success(plans)
    }

    override suspend fun acknowledge(purchaseToken: String): Boolean = runCatching {
        if (!ensureConnected()) return@runCatching false
        val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchaseToken).build()
        suspendCancellableCoroutine { continuation ->
            client.acknowledgePurchase(params) { result ->
                if (continuation.isActive) {
                    continuation.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }
            }
        }
    }.getOrDefault(false)

    override suspend fun launchPurchase(activity: Activity, plan: SubscriptionPlan): PurchaseLaunch = runCatching {
        if (!ensureConnected()) return@runCatching PurchaseLaunch.Failed
        val details = productDetails ?: return@runCatching PurchaseLaunch.Failed
        val product = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(plan.offerToken)
            .build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product)).build()
        val result = withContext(Dispatchers.Main) { client.launchBillingFlow(activity, params) }
        if (result.responseCode == BillingClient.BillingResponseCode.OK) PurchaseLaunch.Launched else PurchaseLaunch.Failed
    }.getOrDefault(PurchaseLaunch.Failed)

    private suspend fun <T> guarded(what: String, block: suspend () -> BillingOutcome<T>): BillingOutcome<T> =
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            BillingOutcome.Failure("$what failed: ${e.message}")
        }

    private fun describe(result: BillingResult): String = "code ${result.responseCode}: ${result.debugMessage}"
}
