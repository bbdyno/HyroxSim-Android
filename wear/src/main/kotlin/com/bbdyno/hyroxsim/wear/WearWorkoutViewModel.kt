package com.bbdyno.hyroxsim.wear

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.EngineState
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.PaceReference
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.WearSyncStatePayload
import com.bbdyno.hyroxsim.core.domain.WorkoutEngine
import com.bbdyno.hyroxsim.core.domain.WorkoutSource
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.domain.courseLabel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class WearScreenRoute {
    Home,
    Active,
    Summary,
}

enum class WearCellState {
    Ahead,
    Behind,
    Current,
    Upcoming,
    Neutral,
}

data class WearActiveHud(
    val templateName: String = "",
    val segmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val segmentType: SegmentType = SegmentType.Run,
    val segmentTitle: String = "RUN 1",
    val lapText: String = "01/31",
    val segmentElapsedMs: Long = 0L,
    val totalElapsedMs: Long = 0L,
    val segmentTargetMs: Long = 0L,
    val totalTargetMs: Long = 0L,
    val deltaMs: Long = 0L,
    val isPaused: Boolean = false,
    val stripCells: List<WearCellState> = emptyList(),
)

data class WearSummaryState(
    val workout: CompletedWorkout? = null,
    val totalTargetMs: Long = 0L,
    val syncedToPhone: Boolean = false,
)

data class WearUiState(
    val screen: WearScreenRoute = WearScreenRoute.Home,
    val syncState: WearSyncStatePayload = WearSyncStatePayload(),
    val daysToRace: Long? = null,
    val activeHud: WearActiveHud = WearActiveHud(),
    val summary: WearSummaryState = WearSummaryState(),
    val isRequestingSync: Boolean = false,
)

class WearWorkoutViewModel(application: Application) : AndroidViewModel(application) {

    private val _ui = MutableStateFlow(WearUiState())
    val ui: StateFlow<WearUiState> = _ui.asStateFlow()

    private var engine: WorkoutEngine? = null
    private var tickerJob: Job? = null
    private var cumulativeTargetMsBySegment: List<Long> = emptyList()

    init {
        WearStateStore.ensureLoaded(application)
        viewModelScope.launch {
            WearStateStore.syncState.collect { payload ->
                val days = payload.raceEpochDay?.let { epochDay ->
                    ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.ofEpochDay(epochDay))
                }
                _ui.update { it.copy(syncState = payload, daysToRace = days) }
            }
        }
        refreshPhoneSync()
    }

    fun refreshPhoneSync() {
        viewModelScope.launch {
            _ui.update { it.copy(isRequestingSync = true) }
            WearSyncClient.flushPendingWorkouts(getApplication())
            WearSyncClient.requestPhoneSync(getApplication())
            _ui.update { it.copy(isRequestingSync = false) }
        }
    }

    fun goalSecondsForDivision(division: HyroxDivision): Int {
        val id = WorkoutTemplate.builtInId(division)
        val synced = _ui.value.syncState.goals.firstOrNull { it.templateId == id }
        if (synced != null) return (synced.targetTotalMs / 1000L).toInt()
        return PaceReference.referenceTotalSeconds(division)
    }

    fun startDivision(division: HyroxDivision) {
        val base = WorkoutTemplate.hyroxPreset(division)
        startTemplate(base)
    }

    fun startTemplate(template: WorkoutTemplate) {
        val syncedGoal = _ui.value.syncState.goals.firstOrNull { it.templateId == template.id }
        val resolvedTargetsSec = when {
            syncedGoal != null && syncedGoal.targetSegmentsMs.size == template.segments.size ->
                syncedGoal.targetSegmentsMs.map { (it / 1000L).toInt() }
            template.division != null && template.isBuiltIn ->
                PaceReference.defaultTargetSegmentsSeconds(template)
            else -> template.segments.map {
                (it.goalDurationSeconds ?: com.bbdyno.hyroxsim.core.domain.WorkoutSegment.defaultGoal(it.type, it.distanceMeters)).toInt()
            }
        }
        val resolvedTemplate = template.withTargets(resolvedTargetsSec)
        var acc = 0L
        cumulativeTargetMsBySegment = resolvedTemplate.segments.mapIndexed { idx, seg ->
            val segMs = ((seg.goalDurationSeconds ?: 60.0) * 1000.0).toLong()
            acc += segMs
            acc
        }

        val eng = WorkoutEngine(resolvedTemplate)
        eng.start(System.currentTimeMillis())
        engine = eng
        vibratePulse(60L)
        _ui.update { it.copy(screen = WearScreenRoute.Active) }
        updateHud(System.currentTimeMillis())
        startTicker()
    }

    fun onTogglePause() {
        val eng = engine ?: return
        val now = System.currentTimeMillis()
        when (eng.state) {
            is EngineState.Running -> eng.pause(now)
            is EngineState.Paused -> eng.resume(now)
            else -> return
        }
        vibratePulse(40L)
        updateHud(now)
    }

    fun onAdvanceSegment() {
        val eng = engine ?: return
        val now = System.currentTimeMillis()
        if (eng.state is EngineState.Paused) {
            eng.resume(now)
        }
        if (eng.state !is EngineState.Running) return
        eng.advance(now)
        vibratePulse(90L)
        if (eng.isFinished) {
            completeWorkout(eng)
        } else {
            updateHud(now)
        }
    }

    fun onFinishWorkout() {
        val eng = engine ?: return
        val now = System.currentTimeMillis()
        if (eng.state is EngineState.Running || eng.state is EngineState.Paused) {
            eng.finish(now)
            vibratePulse(140L)
            completeWorkout(eng)
        }
    }

    fun onDoneSummary() {
        engine = null
        _ui.update { it.copy(screen = WearScreenRoute.Home) }
    }

    private fun completeWorkout(eng: WorkoutEngine) {
        tickerJob?.cancel()
        val completed = eng.makeCompletedWorkout(WorkoutSource.Wear)
        val totalTargetMs = cumulativeTargetMsBySegment.lastOrNull() ?: 0L
        _ui.update {
            it.copy(
                screen = WearScreenRoute.Summary,
                summary = WearSummaryState(
                    workout = completed,
                    totalTargetMs = totalTargetMs,
                    syncedToPhone = false,
                ),
            )
        }
        viewModelScope.launch {
            val sent = WearSyncClient.sendCompletedWorkout(getApplication(), completed)
            _ui.update { state ->
                state.copy(summary = state.summary.copy(syncedToPhone = sent))
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (true) {
                delay(200L)
                val eng = engine ?: break
                if (eng.isFinished) break
                updateHud(System.currentTimeMillis())
            }
        }
    }

    private fun updateHud(nowMs: Long) {
        val eng = engine ?: return
        val tpl = eng.template
        val idx = eng.currentSegmentIndex ?: 0
        val seg = eng.currentSegment ?: return
        val isPaused = eng.state is EngineState.Paused

        val segElapsed = eng.segmentElapsedMs(nowMs)
        val totalElapsed = eng.totalElapsedMs(nowMs)
        val segTargetMs = ((seg.goalDurationSeconds ?: 60.0) * 1000.0).toLong()
        val totalTargetMs = cumulativeTargetMsBySegment.lastOrNull() ?: 0L
        val targetUpToCurrent = cumulativeTargetMsBySegment.getOrElse(idx) { segTargetMs }
        val priorTarget = if (idx > 0) cumulativeTargetMsBySegment.getOrElse(idx - 1) { 0L } else 0L
        val expectedElapsedByNow = priorTarget + segElapsed
        val deltaMs = totalElapsed - (priorTarget + segElapsed.coerceAtMost(segTargetMs))

        val runOrdinal = tpl.segments.take(idx + 1).count { it.type == SegmentType.Run }
        val stationOrdinal = tpl.segments.take(idx + 1).count { it.type == SegmentType.Station }
        val title = when (seg.type) {
            SegmentType.Run -> "RUN $runOrdinal"
            SegmentType.RoxZone -> "ROX ZONE"
            SegmentType.Station -> seg.stationKind?.takeIf { it != StationKind.Custom }?.courseLabel
                ?: "STATION $stationOrdinal"
        }

        // Build 16-cell logical strip (Run + Station pairs) for crisp Wear top strip
        val logicalIndices = tpl.segments.indices.filter { tpl.segments[it].type != SegmentType.RoxZone }
        val strip = logicalIndices.take(16).map { segI ->
            val rec = eng.records.firstOrNull { it.index == segI }
            when {
                rec != null -> {
                    val gMs = ((rec.goalDurationSeconds ?: 0.0) * 1000.0).toLong()
                    if (gMs <= 0L) WearCellState.Neutral
                    else if (rec.activeDurationMs <= gMs) WearCellState.Ahead
                    else WearCellState.Behind
                }
                segI == idx -> WearCellState.Current
                segI < idx -> WearCellState.Neutral
                else -> WearCellState.Upcoming
            }
        }

        _ui.update {
            it.copy(
                activeHud = WearActiveHud(
                    templateName = tpl.name,
                    segmentIndex = idx,
                    totalSegments = tpl.segments.size,
                    segmentType = seg.type,
                    segmentTitle = title,
                    lapText = "%02d/%02d".format(idx + 1, tpl.segments.size),
                    segmentElapsedMs = segElapsed,
                    totalElapsedMs = totalElapsed,
                    segmentTargetMs = segTargetMs,
                    totalTargetMs = totalTargetMs,
                    deltaMs = if (segTargetMs > 0) (segElapsed - segTargetMs) else (expectedElapsedByNow - targetUpToCurrent),
                    isPaused = isPaused,
                    stripCells = strip,
                ),
            )
        }
    }

    private fun vibratePulse(durationMs: Long) {
        val ctx = getApplication<Application>()
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    override fun onCleared() {
        super.onCleared()
        tickerJob?.cancel()
    }
}
