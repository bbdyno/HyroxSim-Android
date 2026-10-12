package com.bbdyno.hyroxsim.core.design

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.PlanBlock
import com.bbdyno.hyroxsim.core.domain.ResultBlock
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingSessionKind
import com.bbdyno.hyroxsim.core.domain.courseLabel
import java.util.Locale

/** 여러 화면이 같이 쓰는 이름 붙이기. 화면마다 따로 만들면 표기가 어긋난다. */
object HyroxLabels {

    fun sessionNameRes(kind: TrainingSessionKind): Int = when (kind) {
        TrainingSessionKind.CompromisedRun -> R.string.training_session_compromised_run_name
        TrainingSessionKind.HalfSimulation -> R.string.training_session_half_simulation_name
        TrainingSessionKind.StationIntervals -> R.string.training_session_station_intervals_name
        TrainingSessionKind.RoxZoneDrill -> R.string.training_session_roxzone_drill_name
        TrainingSessionKind.WallBallLadder -> R.string.training_session_wall_ball_ladder_name
        TrainingSessionKind.PftBenchmark -> R.string.training_session_pft_benchmark_name
    }

    fun sessionSummaryRes(kind: TrainingSessionKind): Int = when (kind) {
        TrainingSessionKind.CompromisedRun -> R.string.training_session_compromised_run_summary
        TrainingSessionKind.HalfSimulation -> R.string.training_session_half_simulation_summary
        TrainingSessionKind.StationIntervals -> R.string.training_session_station_intervals_summary
        TrainingSessionKind.RoxZoneDrill -> R.string.training_session_roxzone_drill_summary
        TrainingSessionKind.WallBallLadder -> R.string.training_session_wall_ball_ladder_summary
        TrainingSessionKind.PftBenchmark -> R.string.training_session_pft_benchmark_summary
    }

    fun sessionName(context: Context, kind: TrainingSessionKind): String = context.getString(sessionNameRes(kind))

    /** `1 KM`, `400 M`. */
    fun distance(meters: Double): String {
        if (meters >= 1000 && meters % 1000.0 == 0.0) return "${(meters / 1000).toInt()} KM"
        if (meters >= 1000) return String.format(Locale.US, "%.1f KM", meters / 1000)
        return "${meters.toInt()} M"
    }

    /** 디비전 이름을 제목(`MEN OPEN`)과 구성(`SINGLES`)으로 나눈다. */
    fun divisionTitle(division: HyroxDivision): Pair<String, String?> {
        val parts = division.displayName.split(" — ")
        val title = parts.first().replace("'s", "").uppercase()
        return title to parts.getOrNull(1)?.uppercase()
    }

    @Composable
    fun block(block: PlanBlock): String = when {
        block.isStation -> block.stationKind?.courseLabel ?: stringResource(R.string.common_station)
        (block.runDistanceMeters ?: 0.0) > 0 ->
            stringResource(R.string.common_run_distance, distance(block.runDistanceMeters ?: 0.0))
        else -> stringResource(R.string.common_run)
    }

    @Composable
    fun block(block: ResultBlock): String = when {
        block.isStation -> block.stationKind?.courseLabel
            ?: block.stationName?.uppercase()
            ?: stringResource(R.string.common_station)
        (block.runDistanceMeters ?: 0.0) > 0 ->
            stringResource(R.string.common_run_distance, distance(block.runDistanceMeters ?: 0.0))
        else -> stringResource(R.string.common_run)
    }
}
