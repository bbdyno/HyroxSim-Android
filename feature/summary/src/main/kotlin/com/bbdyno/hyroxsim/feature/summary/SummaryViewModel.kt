package com.bbdyno.hyroxsim.feature.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.analysis.LevelAssessor
import com.bbdyno.hyroxsim.core.domain.analysis.isStandardHyroxCourse
import com.bbdyno.hyroxsim.core.domain.analysis.totalActiveSeconds
import com.bbdyno.hyroxsim.core.domain.subscription.FeatureGate
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature
import com.bbdyno.hyroxsim.core.pacedata.PaceDataRepository
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SummaryUiState(
    val workout: CompletedWorkout? = null,
    val loading: Boolean = true,
    /** 공유 카드에 넣을 전체 상위 %. 구독자의 공식 코스 완주 기록에만 있다. */
    val topPercent: Double? = null,
)

@HiltViewModel
class SummaryViewModel @Inject constructor(
    private val repository: WorkoutRepository,
    private val subscription: SubscriptionRepository,
    private val paceData: PaceDataRepository,
) : ViewModel() {

    /** 공유 레이아웃 잠금을 묻는 곳. 구독 상태가 바뀌면 따라 바뀐다. */
    val gate: StateFlow<FeatureGate> = subscription.tier
        .map(::FeatureGate)
        .stateIn(viewModelScope, SharingStarted.Eagerly, subscription.gate)

    private val _ui = MutableStateFlow(SummaryUiState())
    val ui: StateFlow<SummaryUiState> = _ui.asStateFlow()

    fun load(workoutId: String) {
        viewModelScope.launch {
            val w = repository.findById(workoutId)
            _ui.value = SummaryUiState(workout = w, loading = false, topPercent = w?.let(::topPercent))
        }
    }

    /** 순위는 Pro 기능이다. 공유 카드에도 구독자에게만 넣는다 (iOS `levelTopPercentProvider`). */
    private fun topPercent(workout: CompletedWorkout): Double? {
        if (!subscription.gate.allows(PremiumFeature.LevelAssessment) || !workout.isStandardHyroxCourse) return null
        val dataset = workout.division?.let(paceData::dataset) ?: return null
        return LevelAssessor.assess(workout.totalActiveSeconds, dataset)?.overallTopPercent
    }
}
