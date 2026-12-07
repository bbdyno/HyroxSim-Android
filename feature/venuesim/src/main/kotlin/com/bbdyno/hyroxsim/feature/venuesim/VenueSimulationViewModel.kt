package com.bbdyno.hyroxsim.feature.venuesim

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.venue.HyroxVenue
import com.bbdyno.hyroxsim.core.domain.venue.Vec2
import com.bbdyno.hyroxsim.core.domain.venue.VenuePathSimulator
import com.bbdyno.hyroxsim.core.domain.venue.VenueSimSegment
import com.bbdyno.hyroxsim.core.domain.venue.VenueSimulationTimeline
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class VenueSpeed(val multiplier: Int, val label: String) {
    X1(1, "1×"),
    X10(10, "10×"),
    X30(30, "30×"),
    X60(60, "60×"),
}

data class VenueSimUiState(
    val venues: List<HyroxVenue> = emptyList(),
    val selectedVenue: HyroxVenue? = null,
    val timeline: VenueSimulationTimeline? = null,
    val is3D: Boolean = true,
    val isPlaying: Boolean = false,
    val speed: VenueSpeed = VenueSpeed.X30,
    val elapsedSeconds: Double = 0.0,
    val activeSegment: VenueSimSegment? = null,
    val athletePosition: Vec2 = Vec2(0.1f, 0.9f),
    val officialOnlyFilter: Boolean = false,
    val searchQuery: String = "",
    val replayWorkout: CompletedWorkout? = null,
) {
    val totalDurationSeconds: Double get() = timeline?.totalDurationSeconds ?: 1.0
    val progressFraction: Float
        get() = (elapsedSeconds / totalDurationSeconds.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    val officialCount: Int get() = venues.count { it.isOfficialMap }
    val filteredVenues: List<HyroxVenue>
        get() {
            val base = if (officialOnlyFilter) venues.filter { it.isOfficialMap } else venues
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return base
            return base.filter { v ->
                v.defaultName.lowercase().contains(q) ||
                    v.venueHallName.lowercase().contains(q) ||
                    v.code.lowercase().contains(q) ||
                    v.countryCode.lowercase().contains(q) ||
                    v.cityKeywords.any { it.lowercase().contains(q) }
            }
        }
}

@HiltViewModel
class VenueSimulationViewModel @Inject constructor(
    private val repository: VenueRepository,
    private val workouts: WorkoutRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(VenueSimUiState())
    val ui: StateFlow<VenueSimUiState> = _ui.asStateFlow()

    private var playJob: Job? = null

    val quickVenueIds = listOf(
        "seoul-kintex",
        "incheon-convensia",
        "utrecht-jaarbeurs",
        "beijing-official",
        "boston-bce",
        "london-excel",
        "yokohama-pacifico",
        "singapore-expo",
    )

    init {
        val all = repository.allVenues()
        val initial = repository.findById("seoul-kintex")
        val timeline = VenuePathSimulator.buildTimeline(initial)
        val (seg, _) = timeline.segmentAtTime(0.0)
        _ui.value = VenueSimUiState(
            venues = all,
            selectedVenue = initial,
            timeline = timeline,
            activeSegment = seg,
            athletePosition = timeline.athletePosition(0.0),
        )
    }

    fun loadContext(venueId: String?, workoutId: String?) {
        viewModelScope.launch {
            val workout = workoutId?.let { workouts.findById(it) }
            val venue = if (venueId != null) repository.findById(venueId) else _ui.value.selectedVenue ?: repository.findById("seoul-kintex")
            applyVenueAndWorkout(venue, workout, autoPlay = workout != null)
        }
    }

    fun selectVenue(venueId: String) {
        val venue = repository.findById(venueId)
        applyVenueAndWorkout(venue, _ui.value.replayWorkout, autoPlay = _ui.value.isPlaying)
    }

    private fun applyVenueAndWorkout(venue: HyroxVenue, workout: CompletedWorkout?, autoPlay: Boolean) {
        val timeline = VenuePathSimulator.buildTimeline(venue, workout)
        val (seg, _) = timeline.segmentAtTime(0.0)
        _ui.update {
            it.copy(
                selectedVenue = venue,
                timeline = timeline,
                replayWorkout = workout,
                elapsedSeconds = 0.0,
                activeSegment = seg,
                athletePosition = timeline.athletePosition(0.0),
            )
        }
        if (autoPlay && !_ui.value.isPlaying) {
            togglePlay()
        }
    }

    fun toggle2D3D() {
        _ui.update { it.copy(is3D = !it.is3D) }
    }

    fun set3D(enabled: Boolean) {
        _ui.update { it.copy(is3D = enabled) }
    }

    fun cycleSpeed() {
        val entries = VenueSpeed.entries
        val next = entries[(entries.indexOf(_ui.value.speed) + 1) % entries.size]
        _ui.update { it.copy(speed = next) }
    }

    fun toggleOfficialFilter() {
        _ui.update { it.copy(officialOnlyFilter = !it.officialOnlyFilter) }
    }

    fun setOfficialFilter(officialOnly: Boolean) {
        _ui.update { it.copy(officialOnlyFilter = officialOnly) }
    }

    fun onSearchQueryChanged(query: String) {
        _ui.update { it.copy(searchQuery = query) }
    }

    fun scrubToFraction(fraction: Float) {
        val timeline = _ui.value.timeline ?: return
        val targetSec = (fraction.coerceIn(0f, 1f) * timeline.totalDurationSeconds)
        updateTime(targetSec)
    }

    fun jumpToSegment(segmentIndex: Int) {
        val timeline = _ui.value.timeline ?: return
        val seg = timeline.segments.getOrNull(segmentIndex) ?: return
        updateTime(seg.startSecond + 0.05)
    }

    fun jumpToRun(runOrdinal: Int) {
        val timeline = _ui.value.timeline ?: return
        val seg = timeline.segments.firstOrNull { it.type == SegmentType.Run && it.ordinal == runOrdinal } ?: return
        updateTime(seg.startSecond + 0.05)
    }

    fun jumpToStation(stationNumber: Int) {
        val timeline = _ui.value.timeline ?: return
        val seg = timeline.segments.firstOrNull { it.type == SegmentType.Station && it.stationNumber == stationNumber } ?: return
        updateTime(seg.startSecond + 0.05)
    }

    fun togglePlay() {
        if (_ui.value.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    private fun play() {
        playJob?.cancel()
        val timeline = _ui.value.timeline ?: return
        if (_ui.value.elapsedSeconds >= timeline.totalDurationSeconds - 0.5) {
            updateTime(0.0)
        }
        _ui.update { it.copy(isPlaying = true) }
        playJob = viewModelScope.launch {
            var lastNs = System.nanoTime()
            while (_ui.value.isPlaying) {
                delay(16L) // ~60fps
                val nowNs = System.nanoTime()
                val dtSec = ((nowNs - lastNs) / 1_000_000_000.0).coerceIn(0.0, 0.1)
                lastNs = nowNs
                val currentTimeline = _ui.value.timeline ?: break
                val nextSec = _ui.value.elapsedSeconds + dtSec * _ui.value.speed.multiplier
                if (nextSec >= currentTimeline.totalDurationSeconds) {
                    updateTime(currentTimeline.totalDurationSeconds)
                    _ui.update { it.copy(isPlaying = false) }
                    break
                } else {
                    updateTime(nextSec)
                }
            }
        }
    }

    private fun pause() {
        playJob?.cancel()
        _ui.update { it.copy(isPlaying = false) }
    }

    private fun updateTime(seconds: Double) {
        val timeline = _ui.value.timeline ?: return
        val clamped = seconds.coerceIn(0.0, timeline.totalDurationSeconds)
        val (seg, _) = timeline.segmentAtTime(clamped)
        val pos = timeline.athletePosition(clamped)
        _ui.update {
            it.copy(
                elapsedSeconds = clamped,
                activeSegment = seg,
                athletePosition = pos,
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        playJob?.cancel()
    }
}
