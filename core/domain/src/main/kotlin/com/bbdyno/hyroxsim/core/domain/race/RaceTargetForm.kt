package com.bbdyno.hyroxsim.core.domain.race

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * 대회 편집 화면의 입력값과 검증 규칙.
 *
 * 화면과 분리해 둔 이유는 검증이 화면 없이도 테스트 가능해야 하고, "빈 이름 거부 / 과거 날짜
 * 허용" 같은 규칙이 한곳에만 있어야 하기 때문이다.
 */
data class RaceTargetForm(
    /** 편집 중인 기존 대회. 새로 만드는 중이면 null. */
    val existing: RaceTarget?,
    val eventName: String = "",
    val city: String = "",
    val dateEpochMs: Long,
    val division: HyroxDivision? = null,
    /** 목표 시간(초). 사용자가 목표를 끄면 null. */
    val goalDurationSeconds: Double? = null,
    val note: String = "",
) {
    enum class ValidationError {
        EmptyEventName,
    }

    /** [makeTarget] 이 검증에 걸렸을 때 던진다. 문구는 화면이 `error` 를 보고 고른다. */
    class ValidationException(val error: ValidationError) : IllegalArgumentException(error.name)

    val isEditingExisting: Boolean get() = existing != null

    /** 지금 입력으로 저장할 수 없는 이유. 저장할 수 있으면 null. */
    val validationError: ValidationError?
        get() = if (eventName.trim().isEmpty()) ValidationError.EmptyEventName else null

    /** 대회 날짜가 이미 지났는지. 지난 대회도 저장은 되지만 홈 카운트다운에서는 빠진다. */
    fun isPastDate(nowEpochMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val raceDay = Instant.ofEpochMilli(dateEpochMs).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalDate()
        return raceDay < today
    }

    /**
     * 검증 후 도메인 모델을 만든다. 기존 대회를 편집 중이면 id · 만든 시각을 유지한다.
     *
     * @throws ValidationException 대회 이름이 비어 있을 때.
     */
    fun makeTarget(nowEpochMs: Long = System.currentTimeMillis()): RaceTarget {
        validationError?.let { throw ValidationException(it) }
        return RaceTarget(
            id = existing?.id ?: UUID.randomUUID().toString(),
            eventName = eventName.trim(),
            city = city.trim().ifEmpty { null },
            dateEpochMs = dateEpochMs,
            division = division,
            goalDurationSeconds = goalDurationSeconds,
            note = note.trim().ifEmpty { null },
            createdAtEpochMs = existing?.createdAtEpochMs ?: nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
        )
    }

    companion object {
        /** 새 대회의 기본 날짜까지 남은 일수. */
        const val DEFAULT_DAYS_AHEAD = 30L

        /**
         * 화면을 열 때의 입력값. 기존 대회가 있으면 그 값으로, 없으면 기본값으로 채운다.
         *
         * 새 대회의 기본 날짜는 "한 달 뒤" — 오늘로 두면 대부분 바로 과거 경고를 보게 된다.
         */
        fun from(
            existing: RaceTarget?,
            defaultDivision: HyroxDivision?,
            nowEpochMs: Long = System.currentTimeMillis(),
            zone: ZoneId = ZoneId.systemDefault(),
        ): RaceTargetForm =
            if (existing != null) {
                RaceTargetForm(
                    existing = existing,
                    eventName = existing.eventName,
                    city = existing.city.orEmpty(),
                    dateEpochMs = existing.dateEpochMs,
                    division = existing.division,
                    goalDurationSeconds = existing.goalDurationSeconds,
                    note = existing.note.orEmpty(),
                )
            } else {
                RaceTargetForm(
                    existing = null,
                    dateEpochMs = Instant.ofEpochMilli(nowEpochMs).atZone(zone)
                        .plusDays(DEFAULT_DAYS_AHEAD).toInstant().toEpochMilli(),
                    division = defaultDivision,
                )
            }
    }
}
