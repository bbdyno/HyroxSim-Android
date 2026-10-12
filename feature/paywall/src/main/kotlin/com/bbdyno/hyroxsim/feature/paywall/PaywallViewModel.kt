package com.bbdyno.hyroxsim.feature.paywall

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.billing.BillingOutcome
import com.bbdyno.hyroxsim.core.billing.PurchaseLaunch
import com.bbdyno.hyroxsim.core.billing.PurchaseUpdate
import com.bbdyno.hyroxsim.core.billing.RestoreResult
import com.bbdyno.hyroxsim.core.billing.SubscriptionPlan
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PaywallStatus { None, ProductsUnavailable, PurchaseFailed, RestoreNothing, RestoreFailed }

data class PaywallUiState(
    val loading: Boolean = true,
    val yearly: SubscriptionPlan? = null,
    val monthly: SubscriptionPlan? = null,
    val selectedYearly: Boolean = true,
    val status: PaywallStatus = PaywallStatus.None,
    val busy: Boolean = false,
    /** 가격이 스토어 값이 아니라 디버그 예시인지. */
    val samplePrices: Boolean = false,
) {
    val selectedPlan: SubscriptionPlan? get() = if (selectedYearly) yearly ?: monthly else monthly ?: yearly
    val hasPlans: Boolean get() = yearly != null || monthly != null
}

@HiltViewModel
class PaywallViewModel @Inject constructor(
    private val subscription: SubscriptionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(PaywallUiState())
    val ui: StateFlow<PaywallUiState> = _ui.asStateFlow()

    val tier: StateFlow<AccessTier> = subscription.tier

    init {
        loadPlans()
        viewModelScope.launch {
            subscription.purchaseEvents.collect { update ->
                _ui.update {
                    it.copy(
                        busy = false,
                        status = if (update == PurchaseUpdate.Failed) PaywallStatus.PurchaseFailed else PaywallStatus.None,
                    )
                }
            }
        }
    }

    fun loadPlans() {
        _ui.update { it.copy(loading = true, status = PaywallStatus.None) }
        viewModelScope.launch {
            when (val outcome = subscription.loadPlans()) {
                is BillingOutcome.Success -> _ui.update { state ->
                    val yearly = outcome.value.firstOrNull { it.isYearly }
                    val monthly = outcome.value.firstOrNull { !it.isYearly }
                    state.copy(
                        loading = false, yearly = yearly, monthly = monthly,
                        selectedYearly = yearly != null, samplePrices = subscription.lastPlansWereSamples,
                    )
                }
                is BillingOutcome.Failure -> _ui.update {
                    it.copy(loading = false, status = PaywallStatus.ProductsUnavailable)
                }
            }
        }
    }

    fun select(yearly: Boolean) = _ui.update { it.copy(selectedYearly = yearly) }

    fun subscribe(activity: Activity) {
        val plan = _ui.value.selectedPlan ?: return
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, status = PaywallStatus.None) }
        viewModelScope.launch {
            if (subscription.purchase(activity, plan) == PurchaseLaunch.Failed) {
                _ui.update { it.copy(busy = false, status = PaywallStatus.PurchaseFailed) }
            }
            // 결제 화면이 떴으면 결과는 purchaseEvents 로 온다.
        }
    }

    fun restore() {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, status = PaywallStatus.None) }
        viewModelScope.launch {
            val status = when (subscription.restore()) {
                RestoreResult.Restored -> PaywallStatus.None
                RestoreResult.NothingToRestore -> PaywallStatus.RestoreNothing
                RestoreResult.Failed -> PaywallStatus.RestoreFailed
            }
            _ui.update { it.copy(busy = false, status = status) }
        }
    }
}
