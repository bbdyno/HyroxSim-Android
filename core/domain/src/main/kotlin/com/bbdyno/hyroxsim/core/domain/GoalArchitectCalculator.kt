package com.bbdyno.hyroxsim.core.domain

import com.bbdyno.hyroxsim.core.domain.pace.PaceDataset
import kotlin.math.roundToInt

data class VenueQuickMatch(
    val id: String,
    val flagEmoji: String,
    val label: String,
    val roxZoneTransitMeters: Int,
    val totalRunMeters: Int,
)

data class GoalTierPreset(
    val id: String,
    val label: String,
    val isSeoulS9: Boolean,
    val targetSeconds: Int,
)

data class SmartTimeBudget(
    val runSeconds: Int,
    val roxZoneSeconds: Int,
    val stationSeconds: Int,
    val runPaceSecondsPerKm: Int,
    val totalRunMeters: Int,
    val roxTransitMeters: Int,
) {
    val totalSeconds: Int get() = (runSeconds + roxZoneSeconds + stationSeconds).coerceAtLeast(1)
}

object GoalArchitectCalculator {

    val defaultVenueQuickMatches: List<VenueQuickMatch> = listOf(
        VenueQuickMatch("seoul-kintex", "🇰🇷", "Seoul (KINTEX)", 115, 8010),
        VenueQuickMatch("incheon-convensia", "🇰🇷", "Incheon", 95, 8000),
        VenueQuickMatch("utrecht-jaarbeurs", "🇳🇱", "Utrecht", 98, 8000),
        VenueQuickMatch("yokohama-pacifico", "🇯🇵", "Yokohama", 85, 8000),
        VenueQuickMatch("singapore-expo", "🇸🇬", "Singapore", 90, 8000),
        VenueQuickMatch("chicago-navy-pier", "🇺🇸", "Chicago", 105, 8000),
    )

    private const val SEOUL_S9_MEN_OPEN_SECONDS = 5094 // 1:24:54
    private const val SEOUL_S9_EQUIVALENT_PERCENTILE = 46.0

    fun tierPresets(
        division: HyroxDivision,
        dataset: PaceDataset?,
        planner: PacePlanner,
        seoulS9Label: String,
    ): List<GoalTierPreset> {
        val range = planner.goalRange(division) ?: PaceGoalRange(30 * 60, 150 * 60)

        fun clampStep15(sec: Int): Int {
            val rounded = ((sec + 7) / 15) * 15
            return rounded.coerceIn(range.minTotalS, range.maxTotalS)
        }

        fun atPercentile(p: Double): Int {
            val fromDataset = dataset?.goalSecondsAtPercentile(p)
            if (fromDataset != null && fromDataset > 0) return clampStep15(fromDataset)
            val med = planner.medianGoalSeconds(division) ?: PaceReference.referenceTotalSeconds(division)
            val ratio = when {
                p <= 5.0 -> 0.72
                p <= 10.0 -> 0.78
                p <= 25.0 -> 0.88
                else -> 1.0
            }
            return clampStep15((med * ratio).roundToInt())
        }

        val seoulSec = if (division == HyroxDivision.MenOpenSingle) {
            SEOUL_S9_MEN_OPEN_SECONDS.coerceIn(range.minTotalS, range.maxTotalS)
        } else {
            atPercentile(SEOUL_S9_EQUIVALENT_PERCENTILE)
        }

        return listOf(
            GoalTierPreset("top5", "TOP 5% ELITE", false, atPercentile(5.0)),
            GoalTierPreset("top10", "TOP 10%", false, atPercentile(10.0)),
            GoalTierPreset("top25", "TOP 25%", false, atPercentile(25.0)),
            GoalTierPreset("median50", "MEDIAN 50%", false, atPercentile(50.0)),
            GoalTierPreset("seoul_s9", seoulS9Label, true, seoulSec),
        )
    }

    fun computeBudget(
        template: WorkoutTemplate,
        perSegmentSeconds: List<Int>,
        venue: VenueQuickMatch,
    ): SmartTimeBudget {
        var runSec = 0
        var roxSec = 0
        var stnSec = 0
        template.segments.forEachIndexed { index, seg ->
            val sec = perSegmentSeconds.getOrElse(index) {
                (seg.goalDurationSeconds ?: WorkoutSegment.defaultGoal(seg.type, seg.distanceMeters)).roundToInt()
            }
            when (seg.type) {
                SegmentType.Run -> runSec += sec
                SegmentType.RoxZone -> roxSec += sec
                SegmentType.Station -> stnSec += sec
            }
        }
        val runMeters = if (template.isStandardHyroxCourse) {
            venue.totalRunMeters.coerceAtLeast(1000)
        } else {
            template.totalRunDistanceMeters.roundToInt().coerceAtLeast(1000)
        }
        val paceSecPerKm = ((runSec.toDouble() / (runMeters / 1000.0))).roundToInt().coerceAtLeast(60)
        return SmartTimeBudget(
            runSeconds = runSec,
            roxZoneSeconds = roxSec,
            stationSeconds = stnSec,
            runPaceSecondsPerKm = paceSecPerKm,
            totalRunMeters = runMeters,
            roxTransitMeters = venue.roxZoneTransitMeters,
        )
    }
}
