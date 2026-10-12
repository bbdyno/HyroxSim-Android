package com.bbdyno.hyroxsim.feature.plan

import androidx.lifecycle.ViewModel
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.team.RelayDivision
import com.bbdyno.hyroxsim.core.domain.team.TeamEntry
import com.bbdyno.hyroxsim.core.domain.team.TeamFormat
import com.bbdyno.hyroxsim.core.domain.team.TeamSplitReference
import com.bbdyno.hyroxsim.core.domain.team.TeamStrategy
import com.bbdyno.hyroxsim.core.domain.team.TeamStrategyRecommender
import com.bbdyno.hyroxsim.core.domain.team.doublesCounterpart
import com.bbdyno.hyroxsim.core.pacedata.PaceDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class TeamStrategyUiState(
    val entry: TeamEntry = TeamEntry.Doubles(HyroxDivision.MenOpenDouble),
    val goalSeconds: Int = 4_500,
    /** 공식 스테이션 순서대로, 더 강한 팀원의 순번. 비슷하면 null. */
    val strongerSlot: List<Int?> = List(StationKind.standardOrder.size) { null },
    val reference: TeamSplitReference? = null,
    val strategy: TeamStrategy? = null,
)

/**
 * 더블스·릴레이 분담 추천. 입력은 스테이션마다 "누가 더 강한가" 하나뿐이고, 고를 때마다 바로
 * 추천을 다시 낸다.
 */
@HiltViewModel
class TeamStrategyViewModel @Inject constructor(
    private val paceData: PaceDataRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(TeamStrategyUiState())
    val ui: StateFlow<TeamStrategyUiState> = _ui.asStateFlow()

    private var started = false

    /** @param divisionRaw 홈에서 보고 있던 디비전. 같은 성별·등급의 더블스에서 시작한다. */
    fun start(divisionRaw: String?) {
        if (started) return
        started = true
        val division = HyroxDivision.fromRaw(divisionRaw.orEmpty()) ?: HyroxDivision.MenOpenSingle
        setEntry(TeamEntry.Doubles(division.doublesCounterpart), resetGoal = true)
    }

    fun setFormat(format: TeamFormat) {
        val current = _ui.value.entry
        if (current.format == format) return
        val next = when (current) {
            is TeamEntry.Doubles -> TeamEntry.Relay(RelayDivision.matching(current.division))
            is TeamEntry.Relay -> TeamEntry.Doubles(current.referenceDivision)
        }
        setEntry(next, resetGoal = true)
    }

    fun setDoublesDivision(division: HyroxDivision) = setEntry(TeamEntry.Doubles(division), resetGoal = true)
    fun setRelayDivision(division: RelayDivision) = setEntry(TeamEntry.Relay(division), resetGoal = true)

    fun setGoalSeconds(seconds: Int) {
        _ui.value = _ui.value.copy(goalSeconds = seconds)
        recompute()
    }

    fun setStronger(stationIndex: Int, slot: Int?) {
        val state = _ui.value
        _ui.value = state.copy(strongerSlot = state.strongerSlot.toMutableList().also { it[stationIndex] = slot })
        recompute()
    }

    private fun setEntry(entry: TeamEntry, resetGoal: Boolean) {
        val dataset = paceData.dataset(entry.referenceDivision)
        // 처음 값은 그 디비전의 중앙값 기록 (분 단위로 내림).
        val goal = if (resetGoal && dataset != null) dataset.goalSecondsAtPercentile(50.0) / 60 * 60 else _ui.value.goalSeconds
        _ui.value = TeamStrategyUiState(entry = entry, goalSeconds = goal)
        recompute()
    }

    private fun recompute() {
        val state = _ui.value
        val dataset = paceData.dataset(state.entry.referenceDivision) ?: return
        val reference = TeamSplitReference.make(state.entry, dataset, state.goalSeconds)
        _ui.value = state.copy(
            reference = reference,
            strategy = TeamStrategyRecommender.recommend(state.entry, state.strongerSlot, reference),
        )
    }
}
