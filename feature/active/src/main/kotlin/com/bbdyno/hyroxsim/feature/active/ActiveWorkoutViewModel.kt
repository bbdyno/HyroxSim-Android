package com.bbdyno.hyroxsim.feature.active

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.domain.EngineError
import com.bbdyno.hyroxsim.core.domain.EngineState
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.PaceReference
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.WorkoutEngine
import com.bbdyno.hyroxsim.core.domain.WorkoutSegment
import com.bbdyno.hyroxsim.core.domain.WorkoutSource
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.persistence.WorkoutCheckpointStore
import com.bbdyno.hyroxsim.core.persistence.repository.GoalRepository
import com.bbdyno.hyroxsim.core.persistence.repository.TemplateRepository
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import com.bbdyno.hyroxsim.core.sensors.HeartRateSource
import com.bbdyno.hyroxsim.core.sensors.LocationSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

data class ActiveWorkoutUiState(
    val engineStateLabel: String = "idle",
    val currentSegmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val segmentLabel: String = "",
    val nextLabel: String? = null,
    val segmentElapsedMs: Long = 0,
    val totalElapsedMs: Long = 0,
    val segmentTargetMs: Long = 0,
    val totalTargetMs: Long = 0,
    val segmentDeltaMs: Long = 0,
    val totalDeltaMs: Long = 0,
    val currentHr: Int? = null,
    val currentDistanceMeters: Double = 0.0,
    val currentPaceSecondsPerKm: Double? = null,
    val finished: Boolean = false,
    val savedWorkoutId: String? = null,
)

@HiltViewModel
class ActiveWorkoutViewModel @Inject constructor(
    application: Application,
    private val repository: WorkoutRepository,
    private val templates: TemplateRepository,
    private val goals: GoalRepository,
    private val checkpoints: WorkoutCheckpointStore,
) : AndroidViewModel(application) {

    private var engine: WorkoutEngine? = null
    private var perSegmentTargetsMs: List<Long> = emptyList()
    private var totalTargetMs: Long = 0
    private var locationJob: Job? = null
    private var hrJob: Job? = null
    private var checkpointJob: Job? = null

    /** The route's start effect re-runs on rotation; only the first call may start a workout. */
    private var startRequested = false
    /** Fixed for the whole session so checkpoint, recovery and final save all upsert one row. */
    private val workoutId = UUID.randomUUID().toString()
    private var persistJob: Job? = null
    private var lastHrTimestampMs = Long.MIN_VALUE

    private val locationSource by lazy { LocationSource(getApplication()) }
    private val hrSource by lazy { HeartRateSource(getApplication()) }

    private val _ui = MutableStateFlow(ActiveWorkoutUiState())
    val ui: StateFlow<ActiveWorkoutUiState> = _ui.asStateFlow()

    fun startForDivision(divisionRaw: String) {
        if (startRequested) return
        startRequested = true
        val division = HyroxDivision.fromRaw(divisionRaw) ?: return
        val template = WorkoutTemplate.hyroxPreset(division)
        resolveGoalAndStart(template)
    }

    fun startForTemplate(templateId: String) {
        if (startRequested) return
        startRequested = true
        viewModelScope.launch {
            val template = templates.findById(templateId) ?: return@launch
            resolveGoalAndStart(template)
        }
    }

    private fun resolveGoalAndStart(template: WorkoutTemplate) {
        viewModelScope.launch {
            val goal = goals.find(template.id)
            val targetsSec = goal?.targetSegmentsMs?.map { (it / 1000).toInt() }
                ?: PaceReference.defaultTargetSegmentsSeconds(template)
            perSegmentTargetsMs = targetsSec.map { it.toLong() * 1000 }
            totalTargetMs = goal?.targetTotalMs ?: perSegmentTargetsMs.sum()
            val eng = WorkoutEngine(template)
            try {
                eng.start(nowMs())
            } catch (e: EngineError) {
                // e.g. a saved template with no segments — nothing to run.
                _ui.value = _ui.value.copy(finished = true)
                return@launch
            }
            engine = eng
            WorkoutForegroundService.start(getApplication())
            startSensorCollection()
            startCheckpointing()
            viewModelScope.launch { tickLoop() }
        }
    }

    private fun startSensorCollection() {
        val eng = engine ?: return
        // Location — continuous flow, engine filters by segment type.
        if (locationSource.hasPermission()) {
            locationJob = viewModelScope.launch {
                locationSource.samples().collect { sample ->
                    eng.ingestLocation(sample)
                }
            }
        }
        // Heart rate — Health Connect has no live stream, poll every 3s.
        hrJob = viewModelScope.launch {
            while (!eng.isFinished) {
                runCatching { hrSource.latestSample(windowSeconds = 10) }
                    .getOrNull()
                    ?.takeIf { it.timestampEpochMs > lastHrTimestampMs }
                    ?.let { sample ->
                        // Polling re-reads the same latest record until a new one lands.
                        lastHrTimestampMs = sample.timestampEpochMs
                        eng.ingestHeartRate(sample.timestampEpochMs, sample.bpm)
                    }
                delay(3_000)
            }
        }
    }

    private suspend fun tickLoop() {
        while (engine?.isFinished != true) {
            refresh()
            delay(500)
        }
        refresh()
    }

    private fun refresh() {
        val eng = engine ?: return
        val now = nowMs()
        val idx = eng.currentSegmentIndex ?: -1
        val segElapsed = eng.segmentElapsedMs(now)
        val totElapsed = eng.totalElapsedMs(now)
        val segTarget = perSegmentTargetsMs.getOrNull(idx.coerceAtLeast(0)) ?: 0
        val cumulativeTarget = if (idx >= 0) {
            perSegmentTargetsMs.take(idx + 1).sum()
        } else {
            totalTargetMs
        }
        val measurements = eng.liveMeasurementsSnapshot
        val currentHr = measurements.heartRateSamples.lastOrNull()?.bpm
        val currentDist = measurements.distanceMeters
        val currentPace = measurements.averagePaceSecondsPerKm(segElapsed / 1000.0)
        _ui.value = ActiveWorkoutUiState(
            engineStateLabel = eng.state.label,
            currentSegmentIndex = idx,
            totalSegments = eng.template.segments.size,
            segmentLabel = eng.currentSegment?.let(::labelFor) ?: "",
            nextLabel = eng.nextSegment?.let(::labelFor),
            segmentElapsedMs = segElapsed,
            totalElapsedMs = totElapsed,
            segmentTargetMs = segTarget,
            totalTargetMs = totalTargetMs,
            segmentDeltaMs = segElapsed - segTarget,
            totalDeltaMs = totElapsed - cumulativeTarget,
            currentHr = currentHr,
            currentDistanceMeters = currentDist,
            currentPaceSecondsPerKm = currentPace,
            finished = eng.isFinished,
            savedWorkoutId = _ui.value.savedWorkoutId,
        )
    }

    private fun startCheckpointing() {
        checkpointJob = viewModelScope.launch {
            while (engine?.isFinished == false) {
                delay(CHECKPOINT_INTERVAL_MS)
                saveCheckpoint()
            }
        }
    }

    private fun saveCheckpoint() {
        val eng = engine ?: return
        val snapshot = eng.snapshotInProgress(nowMs(), WorkoutSource.Manual) ?: return
        val withId = snapshot.copy(id = workoutId)
        viewModelScope.launch(Dispatchers.IO) { checkpoints.save(withId) }
    }

    // Every control re-checks engine state first: a double tap, or a tap
    // landing after the workout already ended, must be a no-op rather than
    // an InvalidTransition thrown on the main thread.

    fun onAdvance() {
        val eng = engine ?: return
        if (eng.state !is EngineState.Running) return
        eng.advance(nowMs())
        if (eng.isFinished) persist(onPersisted = null) else saveCheckpoint()
        refresh()
    }

    fun onPause() {
        val eng = engine ?: return
        if (eng.state !is EngineState.Running) return
        eng.pause(nowMs())
        refresh()
    }

    fun onResume() {
        val eng = engine ?: return
        if (eng.state !is EngineState.Paused) return
        eng.resume(nowMs())
        refresh()
    }

    fun onEnd(onPersisted: (String) -> Unit) {
        val eng = engine ?: return
        if (eng.state is EngineState.Running || eng.state is EngineState.Paused) {
            eng.finish(nowMs())
        }
        if (!eng.isFinished) return
        persist(onPersisted)
    }

    /** Saves the finished workout exactly once; later callers just get the id. */
    private fun persist(onPersisted: ((String) -> Unit)?) {
        val eng = engine ?: return
        stopCollection()
        val running = persistJob
        if (running != null) {
            viewModelScope.launch {
                running.join()
                onPersisted?.invoke(workoutId)
            }
            return
        }
        persistJob = viewModelScope.launch {
            val completed = eng.makeCompletedWorkout(source = WorkoutSource.Manual).copy(id = workoutId)
            val saved = runCatching { repository.save(completed) }.isSuccess
            // If the save failed, leave the checkpoint so the next launch retries it.
            if (saved) withContext(Dispatchers.IO) { checkpoints.clear() }
            else withContext(Dispatchers.IO) { checkpoints.save(completed) }
            refresh()
            _ui.value = _ui.value.copy(savedWorkoutId = completed.id)
            onPersisted?.invoke(completed.id)
        }
    }

    private fun stopCollection() {
        locationJob?.cancel()
        hrJob?.cancel()
        checkpointJob?.cancel()
        WorkoutForegroundService.stop(getApplication())
    }

    override fun onCleared() {
        super.onCleared()
        // Leaving mid-workout (process still alive): keep what was recorded.
        if (engine?.isFinished == false) {
            engine?.snapshotInProgress(nowMs(), WorkoutSource.Manual)
                ?.let { checkpoints.save(it.copy(id = workoutId)) }
        }
        stopCollection()
    }

    private fun labelFor(segment: WorkoutSegment): String = when (segment.type) {
        SegmentType.Run -> "Run"
        SegmentType.RoxZone -> "ROX Zone"
        SegmentType.Station -> segment.stationKind?.displayName ?: "Station"
    }

    private fun nowMs(): Long = Instant.now().toEpochMilli()

    private companion object {
        const val CHECKPOINT_INTERVAL_MS = 30_000L
    }
}
