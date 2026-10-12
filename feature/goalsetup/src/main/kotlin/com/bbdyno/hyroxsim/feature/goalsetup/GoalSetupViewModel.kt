package com.bbdyno.hyroxsim.feature.goalsetup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.PacePlan
import com.bbdyno.hyroxsim.core.domain.PacePlanner
import com.bbdyno.hyroxsim.core.domain.PaceReference
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.persistence.repository.Goal
import com.bbdyno.hyroxsim.core.persistence.repository.GoalRepository
import com.bbdyno.hyroxsim.core.persistence.repository.TemplateRepository
import com.bbdyno.hyroxsim.sync.garmin.GarminBridge
import com.bbdyno.hyroxsim.sync.garmin.GarminGoalSyncService
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.domain.BuiltInTemplates
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.WorkoutSegment
import com.bbdyno.hyroxsim.core.domain.pace.PaceInterpolation
import com.bbdyno.hyroxsim.core.domain.analysis.LevelAssessor
import com.bbdyno.hyroxsim.core.pacedata.PaceDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Goal setup UI state. `plan` is the data-driven projection (percentile,
 * per-run fatigue curve, per-station averages from race data); when
 * `plan == null` we fall back to the coarse linear split from PaceReference.
 */
data class GoalSetupUiState(
    val template: WorkoutTemplate? = null,
    val totalSeconds: Int = 75 * 60,
    val plan: PacePlan? = null,
    val tier: String? = null,
    val perSegmentSeconds: List<Int> = emptyList(),
    /** True when a watch is currently paired — controls "Save + Sync" vs "Save only" button label. */
    val isPaired: Boolean = false,
    val saving: Boolean = false,
    val status: GoalSaveStatus? = null,
    /** 이 목표가 실제 대회 참가자 중 상위 몇 % 인지 (v4 기록 표 — "내 수준" 과 같은 데이터). */
    val topPercent: Double? = null,
    val athletes: Int? = null,
    /** 고를 수 있는 목표 범위(초). 공식 코스는 30~150분, 짧은 세션은 기본 구성의 0.4~2.5배. */
    val minSeconds: Int = 30 * 60,
    val maxSeconds: Int = 150 * 60,
)

enum class GoalSaveStatus { SavedAndSynced, SavedNotPaired, SavedSyncFailed, Failed }

/**
 * Goal setup.
 *
 * - Total target → [PacePlanner.computePlan] gives percentile, tier,
 *   8-lap adaptive run split, and per-station averages from real race data.
 * - On Save: persists locally; if a watch is paired, also pushes the
 *   goal to Garmin so the delta badge is live from the first tick.
 */
@HiltViewModel
class GoalSetupViewModel @Inject constructor(
    private val templates: TemplateRepository,
    private val goals: GoalRepository,
    private val garminSync: GarminGoalSyncService,
    private val bridge: GarminBridge,
    private val planner: PacePlanner,
    private val paceData: PaceDataRepository,
    application: Application,
) : AndroidViewModel(application) {

    private val _ui = MutableStateFlow(GoalSetupUiState(isPaired = bridge.isPaired))
    val ui: StateFlow<GoalSetupUiState> = _ui.asStateFlow()

    fun load(templateId: String) {
        viewModelScope.launch {
            val template = templates.findById(templateId)
                ?: BuiltInTemplates.resolve(templateId) { HyroxLabels.sessionName(getApplication(), it) }
                ?: return@launch
            val existing = goals.find(template.id)
            val estimate = template.estimatedDurationSeconds.toInt()
            // 공식 코스(8런 + 8스테이션)만 대회 데이터로 계획한다. 나머지는 기본 구성을 비율로 늘린다.
            usesRaceData = template.division != null && template.stationCount == 8 &&
                template.segments.count { it.type == SegmentType.Run } == 8
            range = if (usesRaceData) (30 * 60)..(150 * 60)
            else maxOf(60, (estimate * 0.4).toInt())..maxOf(120, (estimate * 2.5).toInt())
            val totalSec = (existing?.targetTotalMs?.div(1000)?.toInt())
                ?: (if (usesRaceData) template.division?.let(PaceReference::referenceTotalSeconds) else null)
                ?: estimate
            _ui.value = recompute(template, totalSec.coerceIn(range))
        }
    }

    private var usesRaceData = false
    private var range: IntRange = (30 * 60)..(150 * 60)

    fun onTotalChanged(newTotalSec: Int) {
        val template = _ui.value.template ?: return
        _ui.value = recompute(template, newTotalSec.coerceIn(range))
    }

    fun onNudge(deltaSeconds: Int) = onTotalChanged(_ui.value.totalSeconds + deltaSeconds)

    fun refreshPairing() {
        _ui.value = _ui.value.copy(isPaired = bridge.isPaired)
    }

    fun onSave(onDone: () -> Unit) {
        val state = _ui.value
        val template = state.template ?: return
        viewModelScope.launch {
            _ui.value = state.copy(saving = true, status = null)
            runCatching {
                val perSegMs = state.perSegmentSeconds.map { it.toLong() * 1000 }
                goals.save(
                    Goal(
                        templateId = template.id,
                        targetTotalMs = state.totalSeconds.toLong() * 1000,
                        targetSegmentsMs = perSegMs,
                    )
                )

                val syncResult = template.division?.let { division ->
                    garminSync.sendGoal(
                        division = division,
                        templateName = template.name,
                        targetTotalMs = state.totalSeconds.toLong() * 1000,
                        targetSegmentsMs = perSegMs,
                    )
                } ?: GarminGoalSyncService.SyncResult.NotPaired
                syncResult
            }.onSuccess { syncResult ->
                val status = when (syncResult) {
                    GarminGoalSyncService.SyncResult.Sent -> GoalSaveStatus.SavedAndSynced
                    GarminGoalSyncService.SyncResult.NotPaired -> GoalSaveStatus.SavedNotPaired
                    GarminGoalSyncService.SyncResult.Failed -> GoalSaveStatus.SavedSyncFailed
                }
                _ui.value = _ui.value.copy(saving = false, status = status)
                onDone()
            }.onFailure {
                _ui.value = _ui.value.copy(saving = false, status = GoalSaveStatus.Failed)
            }
        }
    }

    // MARK: - Internal

    private fun recompute(template: WorkoutTemplate, totalSec: Int): GoalSetupUiState {
        val plan = if (usesRaceData) {
            template.division?.let { planner.computePlan(totalSec, it, PacePlanner.RunMode.Adaptive) }
        } else null
        val perSeg = plan?.let { settle(template, resolvePerSegment(template, it), totalSec) } ?: proportional(template, totalSec)
        val standing = if (plan != null) {
            template.division?.let(paceData::dataset)?.let { LevelAssessor.assess(totalSec.toDouble(), it) }
        } else null
        return GoalSetupUiState(
            template = template,
            totalSeconds = totalSec,
            plan = plan,
            tier = standing?.let { PacePlanner.tier(it.overallTopPercent) },
            topPercent = standing?.overallTopPercent,
            athletes = standing?.athletes,
            perSegmentSeconds = perSeg,
            isPaired = bridge.isPaired,
            saving = false,
            status = _ui.value.status,
            minSeconds = range.first,
            maxSeconds = range.last,
        )
    }

    /** 대회 데이터가 없는 구성: 기본 구간 목표를 같은 비율로 늘리거나 줄여 합을 목표에 맞춘다. */
    private fun proportional(template: WorkoutTemplate, totalSec: Int): List<Int> {
        val base = template.segments.map {
            it.goalDurationSeconds ?: WorkoutSegment.defaultGoal(it.type, it.distanceMeters)
        }
        val sum = base.sum()
        if (sum <= 0) return base.map { 0 }
        return PaceInterpolation.apportion(base.map { it * totalSec / sum }, totalSec)
    }

    /**
     * 구간 목표의 합을 목표 시간과 정확히 맞춘다. 록스존을 균등하게 나눌 때 버려지는 몇 초를
     * 런 구간에 1초씩 돌려준다 — 그래야 운동 중 "전체 목표" 와 저장한 목표가 같다.
     */
    private fun settle(template: WorkoutTemplate, perSegment: List<Int>, totalSec: Int): List<Int> {
        var residual = totalSec - perSegment.sum()
        if (residual == 0) return perSegment
        val result = perSegment.toMutableList()
        val runs = result.indices.filter { index ->
            template.segments.getOrNull(index)?.type == SegmentType.Run
        }.ifEmpty { result.indices.toList() }
        var guard = 0
        while (residual != 0 && guard < 10_000) {
            val index = runs[guard % runs.size]
            val step = if (residual > 0) 1 else -1
            if (result[index] + step >= 1) {
                result[index] += step
                residual -= step
            }
            guard++
        }
        return result
    }

    /**
     * Map the computed plan onto the template's actual segment list.
     *
     * Plan's `runTimes[i]` = Run + surrounding ROX zone budget (how
     * `targetRun = goalTotalS - stnTotal` resolves). We split each lap's
     * total using `plan.roxFraction` and distribute the rox portion evenly
     * across all ROX zone segments of that lap.
     *
     * Lap boundaries are "Run → next Run (or end of list)", so this works
     * for the canonical 31-segment layout as well as custom templates.
     */
    private fun resolvePerSegment(template: WorkoutTemplate, plan: PacePlan): List<Int> {
        val segments = template.segments
        val result = IntArray(segments.size)

        // Walk segments grouping by lap (Run..next Run exclusive).
        var lap = -1
        var currentLapStart = -1

        fun flushLap(lapEndExclusive: Int) {
            if (currentLapStart < 0) return
            val lapRange = currentLapStart until lapEndExclusive
            val runTotal = plan.runTimes.getOrNull(lap) ?: 0
            val (runPure, roxBudget) = plan.splitRunRox(runTotal)
            val roxCount = lapRange.count {
                segments[it].type == com.bbdyno.hyroxsim.core.domain.SegmentType.RoxZone
            }
            val perRox = if (roxCount > 0) roxBudget / roxCount else 0
            for (idx in lapRange) {
                result[idx] = when (segments[idx].type) {
                    com.bbdyno.hyroxsim.core.domain.SegmentType.Run -> runPure
                    com.bbdyno.hyroxsim.core.domain.SegmentType.RoxZone -> perRox
                    com.bbdyno.hyroxsim.core.domain.SegmentType.Station -> {
                        val raw = segments[idx].stationKind?.raw
                        plan.stationTimes[raw] ?: (plan.stationTotal / 8)
                    }
                }
            }
        }

        for ((i, seg) in segments.withIndex()) {
            if (seg.type == com.bbdyno.hyroxsim.core.domain.SegmentType.Run) {
                flushLap(i)
                lap++
                currentLapStart = i
            }
        }
        flushLap(segments.size)
        return result.toList()
    }
}
