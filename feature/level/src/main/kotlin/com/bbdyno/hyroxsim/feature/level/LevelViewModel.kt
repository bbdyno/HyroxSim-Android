package com.bbdyno.hyroxsim.feature.level

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.analysis.FinishPrediction
import com.bbdyno.hyroxsim.core.domain.analysis.FinishPredictor
import com.bbdyno.hyroxsim.core.domain.analysis.LevelAssessment
import com.bbdyno.hyroxsim.core.domain.analysis.LevelAssessor
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessDiagnoser
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessDiagnosis
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessItem
import com.bbdyno.hyroxsim.core.domain.analysis.isPlausibleFinish
import com.bbdyno.hyroxsim.core.domain.analysis.isStandardHyroxCourse
import com.bbdyno.hyroxsim.core.domain.analysis.totalActiveSeconds
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataset
import com.bbdyno.hyroxsim.core.pacedata.PaceDataRepository
import com.bbdyno.hyroxsim.core.persistence.ProfileStore
import com.bbdyno.hyroxsim.core.persistence.RaceResultStore
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 수준 판정 화면에 그릴 값. 계산은 `LevelAssessor` / `WeaknessDiagnoser` 가 한다. */
data class LevelUiState(
    val loading: Boolean = true,
    /** 비교할 기록이 없으면 null — "공식 코스를 한 번 완주하면…" 을 보여 준다. */
    val content: LevelContent? = null,
)

data class LevelContent(
    val division: HyroxDivision,
    val finishSeconds: Double,
    val assessment: LevelAssessment,
    val diagnosis: WeaknessDiagnosis?,
    val prediction: FinishPrediction?,
    val ageGroupOptions: List<String>,
    val ageGroup: String?,
    val datasetVersion: String,
) {
    /** 분포 막대에서 내 위치. 0 = 가장 빠름, 1 = 가장 느림. */
    val markerPosition: Float get() = (assessment.overallTopPercent / 100).coerceIn(0.0, 1.0).toFloat()

    /** 약점에 근력 스테이션이 있으면 근력 보강(FitBoost)을 권한다. */
    val suggestsStrengthWork: Boolean
        get() = diagnosis?.weaknesses.orEmpty().any { item ->
            (item.kind as? WeaknessItem.Kind.Station)?.kind in strengthStations
        }

    private companion object {
        val strengthStations = setOf(
            StationKind.SledPush, StationKind.SledPull, StationKind.FarmersCarry,
            StationKind.SandbagLunges, StationKind.WallBalls,
        )
    }
}

@HiltViewModel
class LevelViewModel @Inject constructor(
    private val workouts: WorkoutRepository,
    private val races: RaceResultStore,
    private val paceData: PaceDataRepository,
    private val profile: ProfileStore,
) : ViewModel() {

    private val _ui = MutableStateFlow(LevelUiState())
    val ui: StateFlow<LevelUiState> = _ui.asStateFlow()

    private var source: CompletedWorkout? = null
    private var dataset: PaceDataset? = null
    private var prediction: FinishPrediction? = null
    private var loaded = false

    /**
     * @param workoutId 이 운동 기록의 수준. 없으면
     * @param raceId 이 대회 기록의 수준. 둘 다 없으면 가장 최근의 공식 코스 완주 기록.
     */
    fun load(workoutId: String?, raceId: String?) {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            val all = withContext(Dispatchers.IO) { runCatching { workouts.findAll() }.getOrDefault(emptyList()) }
            val workout = when {
                workoutId != null -> all.firstOrNull { it.id == workoutId }
                raceId != null -> races.find(raceId)?.asCompletedWorkout()
                // 화면만 넘겨 본 기록은 건너뛰고 실제로 달린 가장 최근 기록을 쓴다.
                else -> all.firstOrNull {
                    it.isStandardHyroxCourse && it.division != null && isPlausibleFinish(it.totalActiveSeconds)
                }
            }
            val division = workout?.division
            val data = division?.let(paceData::dataset)
            if (workout == null || division == null || data == null || !workout.isStandardHyroxCourse) {
                _ui.value = LevelUiState(loading = false, content = null)
                return@launch
            }
            source = workout
            dataset = data
            prediction = FinishPredictor.predict(
                workouts = all,
                division = division,
                dataset = data,
                goalSeconds = profile.racePlan.value?.goalSeconds?.toDouble(),
                nowEpochMs = System.currentTimeMillis(),
            )
            publish(profile.ageGroup)
        }
    }

    /** 연령대를 고른다 (null 이면 지운다). 다음에도 기억한다. */
    fun selectAgeGroup(label: String?) {
        profile.ageGroup = label
        publish(label)
    }

    private fun publish(requestedAgeGroup: String?) {
        val workout = source ?: return
        val data = dataset ?: return
        val options = LevelAssessor.ageGroups(data)
        val ageGroup = requestedAgeGroup?.takeIf { it in options }
        // 순위와 구간 진단이 같은 기준이 되도록 일시정지를 뺀 시간을 쓴다.
        val assessment = LevelAssessor.assess(workout.totalActiveSeconds, data, ageGroup)
        val division = workout.division
        if (assessment == null || division == null) {
            _ui.value = LevelUiState(loading = false, content = null)
            return
        }
        _ui.value = LevelUiState(
            loading = false,
            content = LevelContent(
                division = division,
                finishSeconds = workout.totalActiveSeconds,
                assessment = assessment,
                diagnosis = WeaknessDiagnoser.diagnose(workout, data),
                prediction = prediction,
                ageGroupOptions = options,
                ageGroup = ageGroup,
                datasetVersion = data.datasetVersion,
            ),
        )
    }
}
