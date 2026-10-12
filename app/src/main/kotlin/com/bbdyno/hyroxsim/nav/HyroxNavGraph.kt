package com.bbdyno.hyroxsim.nav

import android.net.Uri

/**
 * 화면 이동 경로. 문자열을 화면마다 따로 적지 않도록 한곳에 둔다.
 * 템플릿 키에는 `builtin:menOpenSingle` 처럼 `:` 가 들어가므로 경로에 넣을 때 인코딩한다.
 */
object Route {
    const val HOME = "home"
    const val BUILDER = "builder"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val TEMPLATE_DETAIL = "template_detail/{templateKey}"
    const val GOAL_SETUP = "goal_setup/{templateKey}"
    const val ACTIVE_WORKOUT = "active/{templateKey}"
    const val SUMMARY = "summary/{workoutId}"
    const val PAYWALL = "paywall?feature={feature}"
    const val LEVEL = "level?workoutId={workoutId}&raceId={raceId}"
    const val RACE_ARCHIVE = "race_archive"
    const val RACE_EDITOR = "race_editor?resultId={resultId}"
    const val TRAINING_PLAN = "training_plan"
    const val TEAM_STRATEGY = "team_strategy?division={division}"

    fun templateDetail(templateKey: String) = "template_detail/${Uri.encode(templateKey)}"
    fun goalSetup(templateKey: String) = "goal_setup/${Uri.encode(templateKey)}"
    fun activeWorkout(templateKey: String) = "active/${Uri.encode(templateKey)}"
    fun summary(workoutId: String) = "summary/$workoutId"
    fun paywall(featureRaw: String?) = if (featureRaw == null) "paywall" else "paywall?feature=$featureRaw"
    fun level(workoutId: String? = null, raceId: String? = null) = when {
        workoutId != null -> "level?workoutId=$workoutId"
        raceId != null -> "level?raceId=$raceId"
        else -> "level"
    }
    fun raceEditor(resultId: String?) = if (resultId == null) "race_editor" else "race_editor?resultId=$resultId"
    fun teamStrategy(divisionRaw: String) = "team_strategy?division=$divisionRaw"
}
