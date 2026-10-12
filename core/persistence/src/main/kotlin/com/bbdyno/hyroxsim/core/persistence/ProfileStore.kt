package com.bbdyno.hyroxsim.core.persistence

import android.content.Context
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 다가오는 대회. 훈련 계획과 예상 기록의 목표 대비에 쓴다. */
data class RacePlan(
    /** 대회 날짜 (`LocalDate.toEpochDay`). */
    val raceEpochDay: Long,
    /** 목표 완주 시간(초). 정하지 않았으면 null. */
    val goalSeconds: Int?,
)

/** 사용자가 한 번 고르면 기억해 두는 값들 (연령대, 대회 날짜, 마지막으로 본 디비전). */
class ProfileStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("profile", Context.MODE_PRIVATE)

    private val _racePlan = MutableStateFlow(readRacePlan())
    val racePlan: StateFlow<RacePlan?> = _racePlan.asStateFlow()

    /** 수준 판정에서 고른 연령대 표기 (예: `30-34`). */
    var ageGroup: String?
        get() = prefs.getString(KEY_AGE_GROUP, null)
        set(value) = prefs.edit().apply { if (value == null) remove(KEY_AGE_GROUP) else putString(KEY_AGE_GROUP, value) }.apply()

    /** 홈에서 마지막으로 보고 있던 디비전. */
    var lastDivision: HyroxDivision?
        get() = HyroxDivision.fromRaw(prefs.getString(KEY_DIVISION, null) ?: "")
        set(value) = prefs.edit().putString(KEY_DIVISION, value?.raw).apply()

    fun setRacePlan(plan: RacePlan?) {
        prefs.edit().apply {
            if (plan == null) {
                remove(KEY_RACE_DAY)
                remove(KEY_RACE_GOAL)
            } else {
                putLong(KEY_RACE_DAY, plan.raceEpochDay)
                if (plan.goalSeconds == null) remove(KEY_RACE_GOAL) else putInt(KEY_RACE_GOAL, plan.goalSeconds)
            }
        }.apply()
        _racePlan.value = plan
    }

    private fun readRacePlan(): RacePlan? {
        if (!prefs.contains(KEY_RACE_DAY)) return null
        return RacePlan(
            raceEpochDay = prefs.getLong(KEY_RACE_DAY, 0),
            goalSeconds = if (prefs.contains(KEY_RACE_GOAL)) prefs.getInt(KEY_RACE_GOAL, 0) else null,
        )
    }

    private companion object {
        const val KEY_AGE_GROUP = "ageGroup"
        const val KEY_DIVISION = "lastDivision"
        const val KEY_RACE_DAY = "raceEpochDay"
        const val KEY_RACE_GOAL = "raceGoalSeconds"
    }
}
