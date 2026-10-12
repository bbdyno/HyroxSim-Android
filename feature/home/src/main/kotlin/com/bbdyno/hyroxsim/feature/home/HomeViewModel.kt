package com.bbdyno.hyroxsim.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.PaceReference
import com.bbdyno.hyroxsim.core.domain.PlanBlock
import com.bbdyno.hyroxsim.core.domain.TrainingSessions
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingSessionKind
import com.bbdyno.hyroxsim.core.domain.planBlocks
import com.bbdyno.hyroxsim.core.domain.subscription.FeatureGate
import com.bbdyno.hyroxsim.core.persistence.ProfileStore
import com.bbdyno.hyroxsim.core.persistence.repository.GoalRepository
import com.bbdyno.hyroxsim.core.persistence.repository.TemplateRepository
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 홈 페이저의 한 페이지: 디비전 프리셋에 저장된 목표(없으면 기준 기록)를 입힌 것. */
data class DivisionPage(
    val division: HyroxDivision,
    val template: WorkoutTemplate,
    val goalSeconds: Int,
    val blocks: List<PlanBlock>,
)

data class HomeUiState(
    val pages: List<DivisionPage> = emptyList(),
    val selectedIndex: Int = 0,
    val savedTemplates: List<WorkoutTemplate> = emptyList(),
    val historyCount: Int = 0,
    /** 보고 있는 디비전의 가장 최근 기록. 띠와 "LAST RACE" 에 쓴다. */
    val lastRace: CompletedWorkout? = null,
    val gate: FeatureGate,
) {
    val selected: DivisionPage? get() = pages.getOrNull(selectedIndex)
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val workouts: WorkoutRepository,
    private val templates: TemplateRepository,
    private val goals: GoalRepository,
    private val profile: ProfileStore,
    private val subscription: SubscriptionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(
        HomeUiState(
            selectedIndex = HyroxDivision.entries.indexOf(profile.lastDivision).coerceAtLeast(0),
            gate = subscription.gate,
        ),
    )
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    val sessions: List<TrainingSessionKind> = TrainingSessions.startable

    private var summaries: List<WorkoutSummary> = emptyList()

    init {
        viewModelScope.launch {
            combine(workouts.observeAllSummaries(), templates.observeAll(), subscription.tier) { s, t, tier ->
                Triple(s, t, tier)
            }.collectLatest { (s, t, tier) ->
                summaries = s
                _ui.update { it.copy(savedTemplates = t, historyCount = s.size, gate = FeatureGate(tier)) }
                loadLastRace()
            }
        }
        refreshGoals()
    }

    /** 목표 설정에서 돌아왔을 때 다시 읽는다 (목표 저장소는 흐름을 내지 않는다). */
    fun refreshGoals() {
        viewModelScope.launch {
            val pages = HyroxDivision.entries.map { division ->
                val preset = WorkoutTemplate.hyroxPreset(division)
                val goal = goals.find(preset.id)
                val targets = goal?.targetSegmentsMs?.map { (it / 1000).toInt() }
                    ?.takeIf { it.size == preset.segments.size }
                    ?: PaceReference.defaultTargetSegmentsSeconds(preset)
                val resolved = preset.withTargets(targets)
                DivisionPage(
                    division = division,
                    template = resolved,
                    goalSeconds = goal?.targetTotalMs?.div(1000)?.toInt() ?: targets.sum(),
                    blocks = resolved.planBlocks,
                )
            }
            _ui.update { it.copy(pages = pages) }
        }
    }

    fun onPageSelected(index: Int) {
        if (index == _ui.value.selectedIndex) return
        _ui.update { it.copy(selectedIndex = index, lastRace = null) }
        HyroxDivision.entries.getOrNull(index)?.let { profile.lastDivision = it }
        loadLastRace()
    }

    private fun loadLastRace() {
        val division = HyroxDivision.entries.getOrNull(_ui.value.selectedIndex) ?: return
        val latest = summaries.firstOrNull { it.divisionRaw == division.raw }
        viewModelScope.launch {
            val workout = latest?.let { workouts.findById(it.id) }
            // 그사이 다른 디비전으로 넘겼으면 버린다.
            if (HyroxDivision.entries.getOrNull(_ui.value.selectedIndex) == division) {
                _ui.update { it.copy(lastRace = workout) }
            }
        }
    }
}
