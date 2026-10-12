package com.bbdyno.hyroxsim.feature.racearchive

import androidx.lifecycle.ViewModel
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.dataKey
import com.bbdyno.hyroxsim.core.domain.race.RaceResult
import com.bbdyno.hyroxsim.core.persistence.ProfileStore
import com.bbdyno.hyroxsim.core.persistence.RaceResultStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import javax.inject.Inject

sealed interface EditorError {
    /** 시간 형식이 아닌 입력. */
    data class BadTime(val text: String) : EditorError
    data object MissingTotal : EditorError
    data object MissingName : EditorError
    data object SaveFailed : EditorError
}

data class RaceEditorUiState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    /** 사진에서 읽은 값으로 채운 화면인지. "저장 전에 확인하라" 는 안내를 띄운다. */
    val fromScan: Boolean = false,
    val name: String = "",
    val date: LocalDate = LocalDate.now(),
    val division: HyroxDivision = HyroxDivision.MenOpenSingle,
    val total: String = "",
    val runTotal: String = "",
    val roxzone: String = "",
    val stations: Map<StationKind, String> = emptyMap(),
    val error: EditorError? = null,
) {
    /** 8개 스테이션이 모두 시간으로 읽히는가 — 그래야 수준을 볼 수 있다. */
    val hasAllStations: Boolean
        get() = StationKind.standardOrder.all { HyroxFormat.parseDuration(stations[it].orEmpty()) != null }
}

/**
 * 대회 기록 편집. 직접 입력이든 사진에서 읽은 값이든 이 화면을 거쳐 사용자가 확인해야 저장된다.
 */
@HiltViewModel
class RaceEditorViewModel @Inject constructor(
    private val store: RaceResultStore,
    private val draft: RaceScanDraft,
    private val profile: ProfileStore,
) : ViewModel() {

    private val _ui = MutableStateFlow(RaceEditorUiState())
    val ui: StateFlow<RaceEditorUiState> = _ui.asStateFlow()

    private var existing: RaceResult? = null
    /** 사진에서 읽은 러닝 랩. 화면에는 없지만 저장할 때 같이 넣는다. */
    private var runLaps: List<Int> = emptyList()
    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun load(resultId: String?) {
        if (_ui.value.loaded) return
        val saved = resultId?.let(store::find)
        if (saved != null) {
            existing = saved
            runLaps = saved.runLapSeconds
            _ui.value = RaceEditorUiState(
                loaded = true,
                isNew = false,
                name = saved.eventName,
                date = Instant.ofEpochMilli(saved.dateEpochMs).atZone(zone).toLocalDate(),
                division = saved.division,
                total = HyroxFormat.hms(saved.totalSeconds.toDouble()),
                runTotal = saved.runTotalSeconds?.let { HyroxFormat.hms(it.toDouble()) }.orEmpty(),
                roxzone = saved.roxzoneSeconds?.let { HyroxFormat.ms(it.toDouble()) }.orEmpty(),
                stations = StationKind.standardOrder.associateWith { kind ->
                    saved.seconds(kind)?.let { HyroxFormat.ms(it.toDouble()) }.orEmpty()
                },
            )
            return
        }
        val division = profile.lastDivision ?: HyroxDivision.MenOpenSingle
        val parsed = draft.take()
        if (parsed == null) {
            _ui.value = RaceEditorUiState(loaded = true, division = division)
            return
        }
        runLaps = parsed.runLapSeconds.filterNotNull().takeIf { it.size == 8 }.orEmpty()
        _ui.value = RaceEditorUiState(
            loaded = true,
            fromScan = true,
            name = parsed.eventName.orEmpty(),
            division = division,
            total = parsed.resolvedTotalSeconds?.let { HyroxFormat.hms(it.toDouble()) }.orEmpty(),
            runTotal = parsed.runTotalSeconds?.let { HyroxFormat.hms(it.toDouble()) }.orEmpty(),
            roxzone = parsed.roxzoneSeconds?.let { HyroxFormat.ms(it.toDouble()) }.orEmpty(),
            stations = StationKind.standardOrder.associateWith { kind ->
                parsed.stationSeconds[kind]?.let { HyroxFormat.ms(it.toDouble()) }.orEmpty()
            },
        )
    }

    fun onName(value: String) = _ui.update { it.copy(name = value) }
    fun onDate(value: LocalDate) = _ui.update { it.copy(date = value) }
    fun onDivision(value: HyroxDivision) = _ui.update { it.copy(division = value) }
    fun onTotal(value: String) = _ui.update { it.copy(total = value) }
    fun onRunTotal(value: String) = _ui.update { it.copy(runTotal = value) }
    fun onRoxzone(value: String) = _ui.update { it.copy(roxzone = value) }
    fun onStation(kind: StationKind, value: String) = _ui.update { it.copy(stations = it.stations + (kind to value)) }
    fun clearError() = _ui.update { it.copy(error = null) }

    /** @return 저장한 기록의 ID. 입력이 잘못됐거나 저장에 실패하면 null — 원인은 `ui.error`. */
    fun save(): String? {
        val state = _ui.value
        fun fail(error: EditorError): String? {
            _ui.update { it.copy(error = error) }
            return null
        }

        val name = state.name.trim()
        if (name.isEmpty()) return fail(EditorError.MissingName)

        /** 빈 칸은 null, 잘못된 입력은 예외로 끊는다. */
        class Bad(val text: String) : Exception()
        fun time(text: String): Int? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            return HyroxFormat.parseDuration(trimmed) ?: throw Bad(trimmed)
        }

        try {
            val stationSeconds = StationKind.standardOrder.mapNotNull { kind ->
                val key = kind.dataKey ?: return@mapNotNull null
                time(state.stations[kind].orEmpty())?.let { key to it }
            }.toMap()
            val runTotal = time(state.runTotal)
            val roxzone = time(state.roxzone)
            // 완주 시간을 비워 두면 러닝 합계 + 록스존 + 스테이션 8개로 더한다.
            val total = time(state.total)
                ?: if (runTotal != null && roxzone != null && stationSeconds.size == 8) {
                    runTotal + roxzone + stationSeconds.values.sum()
                } else {
                    return fail(EditorError.MissingTotal)
                }

            val base = existing
            val result = RaceResult(
                id = base?.id ?: java.util.UUID.randomUUID().toString(),
                eventName = name,
                dateEpochMs = state.date.atStartOfDay(zone).toInstant().toEpochMilli(),
                division = state.division,
                totalSeconds = total,
                stationSeconds = stationSeconds,
                runTotalSeconds = runTotal,
                runLapSeconds = runLaps,
                roxzoneSeconds = roxzone,
                source = base?.source ?: if (state.fromScan) RaceResult.Source.Scan else RaceResult.Source.Manual,
                note = base?.note,
                createdAtEpochMs = base?.createdAtEpochMs ?: System.currentTimeMillis(),
            )
            if (!store.upsert(result)) return fail(EditorError.SaveFailed)
            existing = result
            return result.id
        } catch (bad: Bad) {
            return fail(EditorError.BadTime(bad.text))
        }
    }

    fun delete(): Boolean = existing?.let { store.delete(it.id) } ?: true
}
