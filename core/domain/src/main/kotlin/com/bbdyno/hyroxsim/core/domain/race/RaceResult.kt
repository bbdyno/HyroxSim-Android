package com.bbdyno.hyroxsim.core.domain.race

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.SegmentRecord
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.dataKey
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.roundToLong

/**
 * 실제 대회에서 받은 공식 기록 한 건.
 *
 * 앱에서 잰 운동 기록(`CompletedWorkout`)과 따로 둔다. 대회 기록은 사용자가 결과 화면을 보고
 * 옮긴 값이라 구간이 빠져 있을 수 있고(공유 카드에는 러닝 랩이 없다), 심박·위치도 없다.
 */
@Serializable
data class RaceResult(
    val id: String = UUID.randomUUID().toString(),
    val eventName: String,
    /** 대회 날짜 (epoch ms). */
    val dateEpochMs: Long,
    val division: HyroxDivision,
    /** 공식 완주 시간(초). */
    val totalSeconds: Int,
    /** 스테이션 기록(초). 키는 `StationKind.dataKey`. 모르는 스테이션은 빠져 있다. */
    val stationSeconds: Map<String, Int> = emptyMap(),
    /** 러닝 8회 합계(초). */
    val runTotalSeconds: Int? = null,
    /** 러닝 랩 기록(초), 순서대로. 랩을 모르면 비어 있다. */
    val runLapSeconds: List<Int> = emptyList(),
    /** 록스존 합계(초). */
    val roxzoneSeconds: Int? = null,
    val source: Source = Source.Manual,
    val note: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
) {
    @Serializable
    enum class Source {
        Manual,
        /** 결과 화면 사진에서 읽은 값 (사용자가 확인하고 저장). */
        Scan,
    }

    fun seconds(station: StationKind): Int? = station.dataKey?.let { stationSeconds[it] }

    /** 공식 8개 스테이션 기록이 전부 있는가. 있어야 구간별 약점을 볼 수 있다. */
    val hasAllStations: Boolean get() = StationKind.standardOrder.all { seconds(it) != null }

    /**
     * 러닝 + 록스존 합계(초). 러닝 합계와 록스존을 둘 다 알면 더한다. 아니면 완주 시간에서
     * 스테이션을 뺀다 — 대회 기록은 구간이 빈틈없이 이어지므로 나머지가 곧 러닝 + 록스존이다.
     */
    val runningAndRoxzoneSeconds: Int?
        get() {
            if (runTotalSeconds != null && roxzoneSeconds != null) return runTotalSeconds + roxzoneSeconds
            if (!hasAllStations) return null
            val stations = StationKind.standardOrder.sumOf { seconds(it) ?: 0 }
            val rest = totalSeconds - stations
            return if (rest > 0) rest else null
        }

    /**
     * 수준 판정·약점 진단에 넣을 수 있게 공식 코스 기록 모양으로 바꾼다.
     *
     * 스테이션이 하나라도 빠졌으면 null. 러닝은 랩을 알면 랩대로, 모르면 8등분한다
     * (진단은 러닝을 합계로만 본다). 록스존은 러닝에 합쳐 넣는다.
     */
    fun asCompletedWorkout(): CompletedWorkout? {
        val running = runningAndRoxzoneSeconds ?: return null
        if (!hasAllStations) return null
        val laps: List<Double> =
            if (runLapSeconds.size == 8 && roxzoneSeconds != null) {
                runLapSeconds.map { it + roxzoneSeconds / 8.0 }
            } else {
                List(8) { running / 8.0 }
            }

        val segments = mutableListOf<SegmentRecord>()
        // 누적을 초 단위 실수로 들고 밀리초로 반올림한다 — 구간마다 반올림하면 합이 어긋난다.
        var cursor = 0.0
        fun ms(seconds: Double): Long = dateEpochMs + (seconds * 1000).roundToLong()
        StationKind.standardOrder.forEachIndexed { index, kind ->
            segments += SegmentRecord(
                segmentId = UUID.randomUUID().toString(), index = segments.size, type = SegmentType.Run,
                startedAtEpochMs = ms(cursor), endedAtEpochMs = ms(cursor + laps[index]),
                plannedDistanceMeters = 1000.0,
            )
            cursor += laps[index]
            val station = (seconds(kind) ?: 0).toDouble()
            segments += SegmentRecord(
                segmentId = UUID.randomUUID().toString(), index = segments.size, type = SegmentType.Station,
                startedAtEpochMs = ms(cursor), endedAtEpochMs = ms(cursor + station),
                stationDisplayName = kind.displayName,
            )
            cursor += station
        }
        return CompletedWorkout(
            id = id, templateName = eventName, division = division,
            startedAtEpochMs = dateEpochMs, finishedAtEpochMs = ms(cursor), segments = segments,
        )
    }
}
