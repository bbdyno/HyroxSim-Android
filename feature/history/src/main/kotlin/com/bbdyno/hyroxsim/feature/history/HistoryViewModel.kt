package com.bbdyno.hyroxsim.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.domain.subscription.FeatureGate
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HistoryUiState(
    /** 열어 볼 수 있는 기록, 최신순. */
    val visible: List<WorkoutSummary> = emptyList(),
    /** 무료 범위 밖이라 잠긴 기록 수. 기록은 지워지지 않는다 — 구독하면 전부 다시 보인다. */
    val lockedCount: Int = 0,
    val loaded: Boolean = false,
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    repository: WorkoutRepository,
    subscription: SubscriptionRepository,
) : ViewModel() {

    val ui: StateFlow<HistoryUiState> =
        combine(repository.observeAllSummaries(), subscription.tier) { all, tier ->
            val shown = FeatureGate(tier).visibleHistoryCount(all.size)
            HistoryUiState(visible = all.take(shown), lockedCount = all.size - shown, loaded = true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())
}
