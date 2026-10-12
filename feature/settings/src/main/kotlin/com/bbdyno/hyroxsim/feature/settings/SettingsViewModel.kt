package com.bbdyno.hyroxsim.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.billing.RestoreResult
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import com.bbdyno.hyroxsim.sync.garmin.GarminBridge
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val bridge: GarminBridge,
    private val subscription: SubscriptionRepository,
) : ViewModel() {
    val connectedDeviceName: String? get() = bridge.connectedDeviceName
    fun requestDeviceSelection() = bridge.requestDeviceSelection()

    val tier: StateFlow<AccessTier> = subscription.tier

    private val _restoreResult = MutableStateFlow<RestoreResult?>(null)
    val restoreResult: StateFlow<RestoreResult?> = _restoreResult.asStateFlow()

    fun restore() {
        viewModelScope.launch { _restoreResult.value = subscription.restore() }
    }

    fun clearRestoreResult() {
        _restoreResult.value = null
    }

    /** 디버그 빌드 전용. 릴리스에서는 저장소가 무시한다. */
    val debugOverride: AccessTier? get() = subscription.debugOverrideTier
    fun setDebugTier(tier: AccessTier?) = subscription.setDebugOverride(tier)
}
