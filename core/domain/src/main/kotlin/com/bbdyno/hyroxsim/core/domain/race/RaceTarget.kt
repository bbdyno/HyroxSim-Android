package com.bbdyno.hyroxsim.core.domain.race

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * 사용자가 준비 중인 실제 HYROX 대회 목표.
 *
 * 레이스 준비 허브가 "D-30, 목표 1:25:00" 같은 화면을 그리는 근거이며, 기록(`CompletedWorkout`)
 * 이나 템플릿(`WorkoutTemplate`)과 달리 운동 자체가 아니라 *일정* 을 표현한다.
 *
 * 날짜 계산은 전부 시간대를 주입받는다. 기기 시간대 설정에 따라 D-day 가 하루씩 어긋나는
 * 문제를 테스트로 잡을 수 있어야 하기 때문이다.
 *
 * 저장 키는 iOS `RaceTarget` 의 Codable 키와 같다. 시각은 다른 안드로이드 모델처럼 epoch ms 로 둔다.
 */
@Serializable
data class RaceTarget(
    val id: String = UUID.randomUUID().toString(),
    /** 대회 이름 (예: "HYROX Seoul") */
    val eventName: String,
    /** 개최 도시. 아직 모르면 null. */
    val city: String? = null,
    /** 대회 일시 (epoch ms). 시각까지 알 수 없는 경우가 많아 D-day 계산은 "날짜" 단위로만 한다. */
    @SerialName("date") val dateEpochMs: Long,
    /** 출전 예정 디비전. 미정이면 null. */
    val division: HyroxDivision? = null,
    /** 목표 완주 시간(초). 아직 목표를 정하지 않았으면 null. */
    val goalDurationSeconds: Double? = null,
    /** 자유 메모 (숙소, 동반 출전자, 준비물 등) */
    val note: String? = null,
    @SerialName("createdAt") val createdAtEpochMs: Long = System.currentTimeMillis(),
    /** 마지막 수정 시각. 동기화 충돌 해소의 기준값으로 쓸 수 있도록 별도 보관한다. */
    @SerialName("updatedAt") val updatedAtEpochMs: Long = System.currentTimeMillis(),
) {
    /**
     * 대회까지 남은 일수. 대회 당일이면 `0`, 이미 지난 대회면 음수.
     *
     * 시/분/초는 무시하고 각 날짜의 자정을 기준으로 센다. 그래서 "오늘 아침에 끝난 대회" 도
     * 당일(`0`)로 계산되고, 이 규칙은 [isUpcoming] 과 [upcoming] 도 그대로 따른다.
     *
     * @param nowEpochMs 기준 시각.
     * @param zone 날짜 경계를 정하는 시간대. 테스트에서는 고정 시간대를 주입한다.
     */
    fun daysRemaining(nowEpochMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalDate()
        val raceDay = Instant.ofEpochMilli(dateEpochMs).atZone(zone).toLocalDate()
        return ChronoUnit.DAYS.between(today, raceDay).toInt()
    }

    /** 아직 치르지 않은 대회인지. 대회 당일은 `true`. */
    fun isUpcoming(nowEpochMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean =
        daysRemaining(nowEpochMs, zone) >= 0
}

/**
 * 가장 가까운 다가오는 대회 (iOS `PersistenceController.fetchUpcomingRaceTarget`).
 *
 * 대회 당일도 다가오는 대회다 — 아침에 시작한 대회를 오후에 열어도 다음 대회로 건너뛰지 않는다.
 * 지난 대회뿐이거나 비어 있으면 null.
 */
fun List<RaceTarget>.upcoming(
    nowEpochMs: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): RaceTarget? = filter { it.isUpcoming(nowEpochMs, zone) }.minByOrNull { it.dateEpochMs }
