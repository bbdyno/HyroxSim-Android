package com.bbdyno.hyroxsim.core.domain.team

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 팀 포맷.
 * - 더블스: 스테이션만 파트너끼리 나누고 런은 둘이 함께 뛴다.
 * - 릴레이: 1인당 2 × (1 km + 스테이션). 런도 자기 구간이다.
 */
@Serializable
enum class TeamFormat(val raw: String, val memberCount: Int) {
    @SerialName("doubles") Doubles("doubles", 2),
    @SerialName("relay") Relay("relay", 4);

    /** 런까지 나눠 뛰는 포맷인지. */
    val splitsRunning: Boolean get() = this == Relay
}

/** 릴레이 디비전. `HyroxDivision` 에 케이스를 더하지 않고 여기서만 표현한다. */
@Serializable
enum class RelayDivision(val raw: String) {
    @SerialName("men") Men("men"),
    @SerialName("women") Women("women"),
    /** 여자 2 + 남자 2. */
    @SerialName("mixed") Mixed("mixed");

    /** 팀원 수 (모든 릴레이 디비전이 4인). */
    val memberCount: Int get() = 4

    val displayName: String
        get() = when (this) {
            Men -> "Men's Relay"
            Women -> "Women's Relay"
            Mixed -> "Mixed Relay"
        }

    /** 슬롯별 무게 기준 디비전. 릴레이 무게는 성별 Open 을 따른다. */
    fun weightDivision(slot: Int): HyroxDivision = when (this) {
        Men -> HyroxDivision.MenOpenSingle
        Women -> HyroxDivision.WomenOpenSingle
        Mixed -> if (slot < 2) HyroxDivision.WomenOpenSingle else HyroxDivision.MenOpenSingle
    }

    companion object {
        fun matching(division: HyroxDivision): RelayDivision = when (division) {
            HyroxDivision.MenOpenSingle, HyroxDivision.MenOpenDouble,
            HyroxDivision.MenProSingle, HyroxDivision.MenProDouble -> Men
            HyroxDivision.WomenOpenSingle, HyroxDivision.WomenOpenDouble,
            HyroxDivision.WomenProSingle, HyroxDivision.WomenProDouble -> Women
            HyroxDivision.MixedDouble -> Mixed
        }
    }
}

/** 팀이 어떤 자격으로 나가는지. 포맷과 디비전을 한 값으로 묶는다. */
@Serializable
sealed interface TeamEntry {
    @Serializable
    @SerialName("doubles")
    data class Doubles(val division: HyroxDivision) : TeamEntry

    @Serializable
    @SerialName("relay")
    data class Relay(val division: RelayDivision) : TeamEntry

    val format: TeamFormat
        get() = when (this) {
            is Doubles -> TeamFormat.Doubles
            is Relay -> TeamFormat.Relay
        }

    val memberCount: Int get() = format.memberCount

    /** 구간 구성을 읽어 올 기록 표의 디비전. 릴레이는 같은 성별 더블스 구성을 비율로만 빌린다. */
    val referenceDivision: HyroxDivision
        get() = when (this) {
            is Doubles -> division
            is Relay -> when (division) {
                RelayDivision.Men -> HyroxDivision.MenOpenDouble
                RelayDivision.Women -> HyroxDivision.WomenOpenDouble
                RelayDivision.Mixed -> HyroxDivision.MixedDouble
            }
        }

    val displayName: String
        get() = when (this) {
            is Doubles -> division.displayName
            is Relay -> division.displayName
        }

    /** 슬롯별 무게 기준 디비전. 더블스는 자기 디비전, 릴레이는 슬롯의 성별 Open. */
    fun weightDivision(slot: Int): HyroxDivision = when (this) {
        is Doubles -> division
        is Relay -> division.weightDivision(slot)
    }

    val defaultMemberNames: List<String> get() = (0 until memberCount).map(::defaultMemberName)

    companion object {
        fun defaultMemberName(slot: Int): String =
            listOf("A", "B", "C", "D").getOrElse(slot) { "${slot + 1}" }
    }
}

/** 2인 1조로 치르는 디비전인지. */
val HyroxDivision.isDoubles: Boolean
    get() = when (this) {
        HyroxDivision.MenOpenDouble, HyroxDivision.MenProDouble, HyroxDivision.WomenOpenDouble,
        HyroxDivision.WomenProDouble, HyroxDivision.MixedDouble -> true
        else -> false
    }

/** 같은 성별·등급의 더블스 디비전. 이미 더블스면 자기 자신. */
val HyroxDivision.doublesCounterpart: HyroxDivision
    get() = when (this) {
        HyroxDivision.MenOpenSingle, HyroxDivision.MenOpenDouble -> HyroxDivision.MenOpenDouble
        HyroxDivision.MenProSingle, HyroxDivision.MenProDouble -> HyroxDivision.MenProDouble
        HyroxDivision.WomenOpenSingle, HyroxDivision.WomenOpenDouble -> HyroxDivision.WomenOpenDouble
        HyroxDivision.WomenProSingle, HyroxDivision.WomenProDouble -> HyroxDivision.WomenProDouble
        HyroxDivision.MixedDouble -> HyroxDivision.MixedDouble
    }
