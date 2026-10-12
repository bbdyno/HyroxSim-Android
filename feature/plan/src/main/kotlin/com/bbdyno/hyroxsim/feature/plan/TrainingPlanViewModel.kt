package com.bbdyno.hyroxsim.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingPlan
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingPlanBuilder
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessDiagnoser
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessItem
import com.bbdyno.hyroxsim.core.domain.analysis.isStandardHyroxCourse
import com.bbdyno.hyroxsim.core.pacedata.PaceDataRepository
import com.bbdyno.hyroxsim.core.persistence.ProfileStore
import com.bbdyno.hyroxsim.core.persistence.RacePlan
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

data class TrainingPlanUiState(
    val raceDate: LocalDate? = null,
    val goalSeconds: Int? = null,
    /** 대회가 지났으면 null. */
    val plan: TrainingPlan? = null,
    val daysToRace: Long? = null,
    /** 세션을 열 때 쓸 디비전 (무게·횟수가 디비전마다 다르다). */
    val division: HyroxDivision = HyroxDivision.MenOpenSingle,
    /** 약점 진단이 계획에 반영됐는지. */
    val usesWeakness: Boolean = false,
)

/**
 * 대회 날짜에서 거꾸로 센 주간 계획. 최근 공식 코스 기록에 약점이 있으면 그 주의 스테이션
 * 훈련을 약점에 맞춘다.
 */
@HiltViewModel
class TrainingPlanViewModel @Inject constructor(
    private val profile: ProfileStore,
    private val workouts: WorkoutRepository,
    private val paceData: PaceDataRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(TrainingPlanUiState(division = profile.lastDivision ?: HyroxDivision.MenOpenSingle))
    val ui: StateFlow<TrainingPlanUiState> = _ui.asStateFlow()

    private var weaknesses: List<WeaknessItem.Kind> = emptyList()

    init {
        rebuild()
        viewModelScope.launch {
            // 최근 공식 코스 기록의 약점. 손실이 큰 순.
            weaknesses = withContext(Dispatchers.IO) {
                val latest = runCatching { workouts.findAll() }.getOrDefault(emptyList())
                    .firstOrNull { it.isStandardHyroxCourse && it.division != null }
                val dataset = latest?.division?.let(paceData::dataset)
                if (latest == null || dataset == null) emptyList()
                else WeaknessDiagnoser.diagnose(latest, dataset)?.weaknesses.orEmpty().map { it.kind }
            }
            rebuild()
        }
    }

    fun setRaceDate(date: LocalDate) {
        profile.setRacePlan(RacePlan(date.toEpochDay(), profile.racePlan.value?.goalSeconds))
        rebuild()
    }

    fun setGoalSeconds(seconds: Int?) {
        val current = profile.racePlan.value ?: return
        profile.setRacePlan(current.copy(goalSeconds = seconds))
        rebuild()
    }

    fun clearRace() {
        profile.setRacePlan(null)
        rebuild()
    }

    private fun rebuild() {
        val race = profile.racePlan.value
        val today = LocalDate.now()
        val raceDate = race?.let { LocalDate.ofEpochDay(it.raceEpochDay) }
        val firstDay: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        _ui.value = _ui.value.copy(
            raceDate = raceDate,
            goalSeconds = race?.goalSeconds,
            plan = raceDate?.let { TrainingPlanBuilder.build(it, today, weaknesses, firstDay) },
            daysToRace = raceDate?.let { ChronoUnit.DAYS.between(today, it) },
            usesWeakness = weaknesses.isNotEmpty(),
        )
    }
}
