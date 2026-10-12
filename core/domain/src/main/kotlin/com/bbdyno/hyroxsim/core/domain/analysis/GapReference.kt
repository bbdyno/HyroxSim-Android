package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind

/**
 * 격차 분석이 "무엇을 향해" 비교할지 정하는 목표.
 *
 * 두 형태를 모두 허용하는 이유: 목표 시간을 직접 정한 사용자([FinishTime])와
 * "상위 20% 안에 들고 싶다"는 사용자([Percentile])의 요구가 다르기 때문이다.
 * 어느 쪽이든 [GapReferenceProvider] 가 하나의 구간별 기준 기록으로 환산한다.
 */
sealed interface GapTarget {
    /** 목표 완주 시간(초). */
    data class FinishTime(val seconds: Double) : GapTarget

    /** 목표 퍼센타일. `10` 이면 상위 10%. 유효 범위는 0 초과 100 이하. */
    data class Percentile(val value: Double) : GapTarget
}

/**
 * 목표에 해당하는 구간별 기준 기록.
 *
 * 러닝/록스존/스테이션의 합은 [totalSeconds] 와 같아야 한다. 합이 어긋나면
 * 구간 격차의 총합이 전체 격차와 달라져서 "비중"이 거짓말을 하게 된다.
 */
data class GapReference(
    /** 기준 완주 시간(초). */
    val totalSeconds: Double,
    /** 8회 러닝 합계(록스존 제외). */
    val runSeconds: Double,
    /** 록스존 합계. */
    val roxZoneSeconds: Double,
    /** 공식 8개 스테이션의 기준 기록. */
    val stationSeconds: Map<StationKind, Double>,
    /** 이 기준이 위치한 퍼센타일. 데이터가 알려주지 않으면 null. */
    val percentile: Double? = null,
    /**
     * 참조 데이터가 실제로 덮는 범위를 벗어나 가장자리 버킷으로 고정된 경우 `true`.
     *
     * 이때 구간 배분은 실제 기록이 아니라 외삽이라, 화면에서는 분석을 감추는 편이 낫다.
     */
    val isExtrapolated: Boolean = false,
)

/**
 * 격차 분석이 읽는 참조 기록 데이터 소스.
 *
 * 현재 구현은 `PacePlanner` 기반이지만, 다른 데이터로 바꾸려면 이 인터페이스의 다른
 * 구현으로 갈아끼우면 된다. [GapAnalyzer] 는 데이터 형식을 모른다.
 */
fun interface GapReferenceProvider {
    /**
     * 주어진 디비전에서 목표에 해당하는 구간별 기준 기록.
     * 데이터가 없거나 목표를 해석할 수 없으면 null.
     */
    fun reference(target: GapTarget, division: HyroxDivision): GapReference?
}
