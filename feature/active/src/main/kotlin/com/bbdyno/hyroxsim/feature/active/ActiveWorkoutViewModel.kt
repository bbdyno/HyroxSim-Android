package com.bbdyno.hyroxsim.feature.active

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.domain.BuiltInTemplates
import com.bbdyno.hyroxsim.core.domain.EngineError
import com.bbdyno.hyroxsim.core.domain.EngineState
import com.bbdyno.hyroxsim.core.domain.PaceReference
import com.bbdyno.hyroxsim.core.domain.PlanBlock
import com.bbdyno.hyroxsim.core.domain.SegmentRecord
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.WorkoutEngine
import com.bbdyno.hyroxsim.core.domain.WorkoutSegment
import com.bbdyno.hyroxsim.core.domain.WorkoutSource
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.domain.planBlocks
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

/** 띠의 한 칸. 화면이 색으로 바꾼다. */
enum class BlockProgress { Ahead, Behind, Current, Upcoming, Neutral }

data class ActiveWorkoutUiState(
    val engineStateLabel: String = "idle",
    val currentSegmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val segmentType: SegmentType = SegmentType.Run,
    /** 같은 종류 안에서 몇 번째인지 (런 3, 스테이션 5). 록스존은 0. */
    val segmentOrdinal: Int = 0,
    val stationKind: StationKind? = null,
    /** 런이면 거리, 스테이션이면 목표·무게. */
    val segmentDetail: String? = null,
    val nextType: SegmentType? = null,
    val nextStationKind: StationKind? = null,
    val nextTargetMs: Long? = null,
    val segmentElapsedMs: Long = 0,
    val totalElapsedMs: Long = 0,
    /** 지금 칸(런 블록 또는 스테이션)의 목표와, 그 칸에서 지금까지 쓴 시간 − 목표. */
    val blockTargetMs: Long = 0,
    val blockDeltaMs: Long = 0,
    val totalTargetMs: Long = 0,
    val totalDeltaMs: Long = 0,
    val currentHr: Int? = null,
    val strip: List<BlockProgress> = emptyList(),
    val finished: Boolean = false,
    val savedWorkoutId: String? = null,
) {
    val isPaused: Boolean get() = engineStateLabel == "paused"
    val isRunning: Boolean get() = engineStateLabel == "running"
}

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
    private var blocks: List<PlanBlock> = emptyList()
    private var lastKnownBpm: Int? = null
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

    /**
     * @param templateKey 저장된 템플릿 ID, 또는 빌트인 키 (`builtin:<division>` / `session:<kind>:<division>`).
     */
    fun start(templateKey: String) {
        if (startRequested) return
        startRequested = true
        viewModelScope.launch {
            val template = templates.findById(templateKey)
                ?: BuiltInTemplates.resolve(templateKey) { HyroxLabels.sessionName(getApplication(), it) }
            if (template == null) {
                _ui.value = _ui.value.copy(finished = true)
                return@launch
            }
            resolveGoalAndStart(template)
        }
    }

    private suspend fun resolveGoalAndStart(base: WorkoutTemplate) {
        val goal = goals.find(base.id)
        val targetsSec = goal?.targetSegmentsMs?.map { (it / 1000).toInt() }?.takeIf { it.size == base.segments.size }
            ?: if (base.id.startsWith(WorkoutTemplate.BUILTIN_PREFIX)) PaceReference.defaultTargetSegmentsSeconds(base)
            else base.segments.map {
                (it.goalDurationSeconds ?: WorkoutSegment.defaultGoal(it.type, it.distanceMeters)).toInt()
            }
        // 목표를 템플릿에 입혀 둔다 — 그래야 기록에도 같은 목표가 남아 요약 화면의 차이와 맞는다.
        val template = base.withTargets(targetsSec)
        perSegmentTargetsMs = targetsSec.map { it.toLong() * 1000 }
        totalTargetMs = perSegmentTargetsMs.sum()
        blocks = template.planBlocks
        val eng = WorkoutEngine(template)
        try {
            eng.start(nowMs())
        } catch (e: EngineError) {
            // 세그먼트가 없는 템플릿 — 돌릴 것이 없다.
            _ui.value = _ui.value.copy(finished = true)
            return
        }
        engine = eng
        WorkoutForegroundService.start(getApplication())
        startSensorCollection()
        startCheckpointing()
        viewModelScope.launch { tickLoop() }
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
        val cumulativeTarget = if (idx >= 0) perSegmentTargetsMs.take(idx + 1).sum() else totalTargetMs
        // 심박은 세그먼트가 바뀌어도 마지막 값을 유지한다.
        eng.liveMeasurementsSnapshot.heartRateSamples.lastOrNull()?.bpm?.let { lastKnownBpm = it }

        val segments = eng.template.segments
        val current = eng.currentSegment
        val records = eng.records
        val block = blocks.firstOrNull { idx in it.segmentIndices }
        // 지금 칸에서 이미 끝낸 세그먼트 + 진행 중인 세그먼트.
        val blockActual = (block?.segmentIndices.orEmpty().filter { it < idx }
            .sumOf { records.getOrNull(it)?.activeDurationMs ?: 0L }) + segElapsed
        val blockTarget = block?.segmentIndices.orEmpty().sumOf { perSegmentTargetsMs.getOrNull(it) ?: 0L }
        val next = eng.nextSegment

        _ui.value = ActiveWorkoutUiState(
            engineStateLabel = eng.state.label,
            currentSegmentIndex = idx,
            totalSegments = segments.size,
            segmentType = current?.type ?: SegmentType.Run,
            segmentOrdinal = if (current == null || current.type == SegmentType.RoxZone) 0
            else segments.take(idx + 1).count { it.type == current.type },
            stationKind = current?.stationKind,
            segmentDetail = current?.let(::detailFor),
            nextType = next?.type,
            nextStationKind = next?.stationKind,
            nextTargetMs = if (next != null) perSegmentTargetsMs.getOrNull(idx + 1) else null,
            segmentElapsedMs = segElapsed,
            totalElapsedMs = totElapsed,
            blockTargetMs = blockTarget,
            blockDeltaMs = blockActual - blockTarget,
            totalTargetMs = totalTargetMs,
            totalDeltaMs = totElapsed - cumulativeTarget,
            currentHr = lastKnownBpm,
            strip = stripFor(idx, records),
            finished = eng.isFinished,
            savedWorkoutId = _ui.value.savedWorkoutId,
        )
    }

    /** 끝낸 칸은 목표 대비 앞섬/뒤짐, 지금 칸은 흰색, 남은 칸은 어둡게. */
    private fun stripFor(currentIndex: Int, records: List<SegmentRecord>): List<BlockProgress> = blocks.map { block ->
        val indices = block.segmentIndices
        when {
            currentIndex in indices -> BlockProgress.Current
            currentIndex < 0 || indices.last() < currentIndex -> {
                val done = indices.mapNotNull { records.getOrNull(it) }
                if (done.isEmpty()) BlockProgress.Upcoming
                else {
                    val actual = done.sumOf { it.activeDurationMs }
                    val goal = indices.sumOf { perSegmentTargetsMs.getOrNull(it) ?: 0L }
                    if (goal <= 0) BlockProgress.Neutral
                    else if (actual > goal) BlockProgress.Behind else BlockProgress.Ahead
                }
            }
            else -> BlockProgress.Upcoming
        }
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

    private fun detailFor(segment: WorkoutSegment): String? = when (segment.type) {
        SegmentType.Run -> segment.distanceMeters?.let(HyroxLabels::distance)
        SegmentType.RoxZone -> null
        SegmentType.Station -> listOfNotNull(
            segment.stationTarget?.formatted?.takeIf { it != "—" },
            segment.weightKg?.let { kg -> (if (kg % 1.0 == 0.0) kg.toInt().toString() else kg.toString()) + " kg" },
        ).joinToString("  ·  ").ifEmpty { null }
    }

    private fun nowMs(): Long = Instant.now().toEpochMilli()

    private companion object {
        const val CHECKPOINT_INTERVAL_MS = 30_000L
    }
}
