package com.bbdyno.hyroxsim.feature.goalsetup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.domain.BuiltInTemplates
import com.bbdyno.hyroxsim.core.domain.GoalArchitectCalculator
import com.bbdyno.hyroxsim.core.domain.GoalTierPreset
import com.bbdyno.hyroxsim.core.domain.PacePlan
import com.bbdyno.hyroxsim.core.domain.PacePlanner
import com.bbdyno.hyroxsim.core.domain.PaceReference
import com.bbdyno.hyroxsim.core.domain.RangeStatus
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.SmartTimeBudget
import com.bbdyno.hyroxsim.core.domain.VenueQuickMatch
import com.bbdyno.hyroxsim.core.domain.WearSyncBridge
import com.bbdyno.hyroxsim.core.domain.WorkoutSegment
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.domain.analysis.LevelAssessor
import com.bbdyno.hyroxsim.core.domain.isStandardHyroxCourse
import com.bbdyno.hyroxsim.core.domain.pace.PaceInterpolation
import com.bbdyno.hyroxsim.core.domain.planBlocks
import com.bbdyno.hyroxsim.core.domain.venue.VenueCatalogParser
import com.bbdyno.hyroxsim.core.pacedata.PaceDataRepository
import com.bbdyno.hyroxsim.core.persistence.repository.Goal
import com.bbdyno.hyroxsim.core.persistence.repository.GoalRepository
import com.bbdyno.hyroxsim.core.persistence.repository.TemplateRepository
import com.bbdyno.hyroxsim.sync.garmin.GarminBridge
import com.bbdyno.hyroxsim.sync.garmin.GarminGoalSyncService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GoalSetupUiState(
    val template: WorkoutTemplate? = null,
    val totalSeconds: Int = 75 * 60,
    val plan: PacePlan? = null,
    val tier: String? = null,
    val perSegmentSeconds: List<Int> = emptyList(),
    val isPaired: Boolean = false,
    val saving: Boolean = false,
    val status: GoalSaveStatus? = null,
    val topPercent: Double? = null,
    val athletes: Int? = null,
    val minSeconds: Int = 30 * 60,
    val maxSeconds: Int = 150 * 60,
    val venueMatches: List<VenueQuickMatch> = GoalArchitectCalculator.defaultVenueQuickMatches,
    val selectedVenue: VenueQuickMatch = GoalArchitectCalculator.defaultVenueQuickMatches.first(),
    val tierPresets: List<GoalTierPreset> = emptyList(),
    val budget: SmartTimeBudget? = null,
) {
    val rangeStatus: RangeStatus? get() = plan?.rangeStatus

    val isUnbalanced: Boolean
        get() = plan != null && plan.rangeStatus == RangeStatus.InRange && plan.computedTotal != plan.goalTotalS

    val canSave: Boolean get() = template != null && (plan?.isApplicable ?: true)
}

enum class GoalSaveStatus { SavedAndSynced, SavedNotPaired, SavedSyncFailed, Failed }

@HiltViewModel
class GoalSetupViewModel @Inject constructor(
    private val templates: TemplateRepository,
    private val goals: GoalRepository,
    private val garminSync: GarminGoalSyncService,
    private val bridge: GarminBridge,
    private val wearSync: WearSyncBridge,
    private val planner: PacePlanner,
    private val paceData: PaceDataRepository,
    application: Application,
) : AndroidViewModel(application) {

    private val venueList: List<VenueQuickMatch> by lazy { loadVenueQuickMatches() }

    private val _ui = MutableStateFlow(GoalSetupUiState(isPaired = bridge.isPaired))
    val ui: StateFlow<GoalSetupUiState> = _ui.asStateFlow()

    private var usesRaceData = false
    private var range: IntRange = (30 * 60)..(150 * 60)

    fun load(templateId: String) {
        viewModelScope.launch {
            val template = templates.findById(templateId)
                ?: BuiltInTemplates.resolve(templateId) { HyroxLabels.sessionName(getApplication(), it) }
                ?: return@launch
            val existing = goals.find(template.id)
            val estimate = template.estimatedDurationSeconds.toInt()
            usesRaceData = template.division != null && template.isStandardHyroxCourse
            range = if (usesRaceData) (30 * 60)..(150 * 60)
            else maxOf(60, (estimate * 0.4).toInt())..maxOf(120, (estimate * 2.5).toInt())
            val totalSec = (existing?.targetTotalMs?.div(1000)?.toInt())
                ?: (if (usesRaceData) template.division?.let { planner.medianGoalSeconds(it) ?: PaceReference.referenceTotalSeconds(it) } else null)
                ?: estimate
            val venue = _ui.value.selectedVenue
            _ui.value = recompute(template, totalSec.coerceIn(range), venue)
        }
    }

    fun onTotalChanged(newTotalSec: Int) {
        val template = _ui.value.template ?: return
        _ui.value = recompute(template, newTotalSec.coerceIn(range), _ui.value.selectedVenue)
    }

    fun onNudge(deltaSeconds: Int) = onTotalChanged(_ui.value.totalSeconds + deltaSeconds)

    fun onVenueSelected(venue: VenueQuickMatch) {
        val template = _ui.value.template ?: return
        _ui.value = recompute(template, _ui.value.totalSeconds, venue)
    }

    fun onTierPresetSelected(preset: GoalTierPreset) {
        onTotalChanged(preset.targetSeconds)
    }

    fun refreshPairing() {
        _ui.value = _ui.value.copy(isPaired = bridge.isPaired)
    }

    fun onSave(onDone: () -> Unit) {
        val state = _ui.value
        val template = state.template ?: return
        if (!state.canSave) return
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
                wearSync.pushSyncState()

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

    private fun recompute(template: WorkoutTemplate, totalSec: Int, venue: VenueQuickMatch): GoalSetupUiState {
        val plan = if (usesRaceData) {
            template.division?.let { planner.computePlan(totalSec, it, PacePlanner.RunMode.Adaptive) }
        } else null
        val perSeg = plan?.let { settle(template, resolvePerSegment(template, it, venue), totalSec) }
            ?: proportional(template, totalSec)
        val dataset = template.division?.let(paceData::dataset)
        val standing = if (plan != null) {
            dataset?.let { LevelAssessor.assess(totalSec.toDouble(), it) }
        } else null

        val presets = if (usesRaceData && template.division != null) {
            val seoulLabel = getApplication<Application>().getString(R.string.goal_tier_seoul_s9)
            GoalArchitectCalculator.tierPresets(template.division!!, dataset, planner, seoulLabel)
        } else {
            emptyList()
        }
        val budget = GoalArchitectCalculator.computeBudget(template, perSeg, venue)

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
            venueMatches = venueList,
            selectedVenue = venue,
            tierPresets = presets,
            budget = budget,
        )
    }

    private fun loadVenueQuickMatches(): List<VenueQuickMatch> = runCatching {
        val raw = getApplication<Application>().assets.open("venues_global.json").bufferedReader().use { it.readText() }
        val venues = VenueCatalogParser.decodeVenues(raw)
        val targetIds = listOf(
            "seoul-kintex",
            "incheon-convensia",
            "utrecht-jaarbeurs",
            "yokohama-pacifico",
            "singapore-expo",
            "chicago-navy-pier",
        )
        targetIds.mapNotNull { id ->
            venues.firstOrNull { it.id == id }?.let { v ->
                VenueQuickMatch(
                    id = v.id,
                    flagEmoji = v.flagEmoji,
                    label = v.defaultName.removePrefix("HYROX "),
                    roxZoneTransitMeters = v.roxZoneTransitMeters,
                    totalRunMeters = v.runDistancesMeters.sum().coerceAtLeast(1000),
                )
            }
        }.ifEmpty { GoalArchitectCalculator.defaultVenueQuickMatches }
    }.getOrDefault(GoalArchitectCalculator.defaultVenueQuickMatches)

    private fun proportional(template: WorkoutTemplate, totalSec: Int): List<Int> {
        val base = template.segments.map {
            it.goalDurationSeconds ?: WorkoutSegment.defaultGoal(it.type, it.distanceMeters)
        }
        val sum = base.sum()
        if (sum <= 0) return base.map { 0 }
        return PaceInterpolation.apportion(base.map { it * totalSec / sum }, totalSec)
    }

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

    private fun resolvePerSegment(template: WorkoutTemplate, plan: PacePlan, venue: VenueQuickMatch): List<Int> {
        val segments = template.segments
        val result = IntArray(segments.size)
        var runBlock = 0
        // Venue-calibrated slight adjustment factor around baseline 95m transit (clamped 0.85..1.20)
        val roxScale = (venue.roxZoneTransitMeters / 95.0).coerceIn(0.85, 1.20)

        fun spread(total: Int, indices: List<Int>) {
            if (indices.isEmpty()) return
            val each = total.toDouble() / indices.size
            PaceInterpolation.apportion(indices.map { each }, total)
                .forEachIndexed { offset, seconds -> result[indices[offset]] = seconds }
        }

        for (block in template.planBlocks) {
            if (block.isStation) {
                val index = block.segmentIndices.first()
                val raw = segments[index].stationKind?.raw
                result[index] = plan.stationTimes[raw] ?: (plan.stationTotal / 8)
                continue
            }
            val total = plan.runTimes.getOrNull(runBlock) ?: 0
            val runs = block.segmentIndices.filter { segments[it].type == SegmentType.Run }
            val zones = block.segmentIndices.filter { segments[it].type == SegmentType.RoxZone }
            val rox = when {
                zones.isEmpty() -> 0
                runs.isEmpty() -> total
                else -> (plan.blockRoxSeconds(runBlock) * roxScale).toInt().coerceIn(0, (total * 0.45).toInt())
            }
            spread(rox, zones)
            spread(total - rox, runs)
            runBlock++
        }
        return result.toList()
    }
}
