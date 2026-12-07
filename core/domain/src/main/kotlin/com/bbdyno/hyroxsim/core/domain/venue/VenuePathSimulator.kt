package com.bbdyno.hyroxsim.core.domain.venue

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.courseLabel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class VenueSimSegment(
    val index: Int,
    val tag: String,
    val title: String,
    val type: SegmentType,
    val ordinal: Int,
    val stationNumber: Int?,
    val stationKind: StationKind?,
    val distanceMeters: Int?,
    val inArchSightings: Int?,
    val durationSeconds: Double,
    val startSecond: Double,
    val endSecond: Double,
)

data class VenueSimulationTimeline(
    val venue: HyroxVenue,
    val layout: VenueExactLayout,
    val segments: List<VenueSimSegment>,
    val totalDurationSeconds: Double,
) {
    fun segmentAtTime(timeSeconds: Double): Pair<VenueSimSegment, Float> {
        if (segments.isEmpty()) {
            val fallback = VenueSimSegment(0, "R1", "RUN 1", SegmentType.Run, 1, null, null, 1000, 2, 240.0, 0.0, 240.0)
            return fallback to 0f
        }
        val t = timeSeconds.coerceIn(0.0, totalDurationSeconds)
        val seg = segments.firstOrNull { t <= it.endSecond } ?: segments.last()
        val span = (seg.endSecond - seg.startSecond).coerceAtLeast(0.001)
        val local = ((t - seg.startSecond) / span).toFloat().coerceIn(0f, 1f)
        return seg to local
    }

    fun athletePosition(timeSeconds: Double): Vec2 {
        val (seg, local) = segmentAtTime(timeSeconds)
        return VenuePathSimulator.positionFor(layout, seg, local)
    }
}

object VenuePathSimulator {

    /**
     * Builds a 31-segment race timeline from [venue] + optional [workout] splits.
     * When [workout] is null or non-standard, uses realistic HYROX baseline timings scaled
     * by the venue's run distances & roxZoneTransitMeters.
     */
    fun buildTimeline(venue: HyroxVenue, workout: CompletedWorkout? = null): VenueSimulationTimeline {
        val layout = VenueCatalogParser.resolveLayout(venue)
        val defaultRunPaceSecPerM = 0.275 // ~4:35 /km
        val defaultStationSec = listOf(235.0, 175.0, 260.0, 250.0, 255.0, 145.0, 265.0, 285.0)
        val defaultRoxSec = (venue.roxZoneTransitMeters.coerceAtLeast(40) * 0.45).coerceIn(22.0, 85.0)

        val customSegDurations = workout?.segments?.takeIf { it.size == 31 }?.map {
            (it.activeDurationMs / 1000.0).coerceAtLeast(5.0)
        }

        val items = mutableListOf<VenueSimSegment>()
        var cursor = 0.0
        var segIdx = 0
        val stations = StationKind.standardOrder

        for (lap in 0 until 8) {
            val runMeters = venue.runDistancesMeters.getOrElse(lap) { 1000 }
            val sightings = venue.inArchSightings.getOrElse(lap) { 2 }
            val runDur = customSegDurations?.getOrNull(segIdx) ?: (runMeters * defaultRunPaceSecPerM)
            items += VenueSimSegment(
                index = segIdx,
                tag = "R${lap + 1}",
                title = "RUN ${lap + 1}",
                type = SegmentType.Run,
                ordinal = lap + 1,
                stationNumber = null,
                stationKind = null,
                distanceMeters = runMeters,
                inArchSightings = sightings,
                durationSeconds = runDur,
                startSecond = cursor,
                endSecond = cursor + runDur,
            )
            cursor += runDur
            segIdx++

            // RoxZone IN
            val roxInDur = customSegDurations?.getOrNull(segIdx) ?: (defaultRoxSec * 0.5)
            items += VenueSimSegment(
                index = segIdx,
                tag = "RX",
                title = "ROX ZONE IN · ${stations[lap].courseLabel}",
                type = SegmentType.RoxZone,
                ordinal = lap + 1,
                stationNumber = lap + 1,
                stationKind = stations[lap],
                distanceMeters = venue.roxZoneTransitMeters / 2,
                inArchSightings = null,
                durationSeconds = roxInDur,
                startSecond = cursor,
                endSecond = cursor + roxInDur,
            )
            cursor += roxInDur
            segIdx++

            // Station
            val stKind = stations[lap]
            val stDur = customSegDurations?.getOrNull(segIdx) ?: defaultStationSec[lap]
            items += VenueSimSegment(
                index = segIdx,
                tag = "%02d".format(lap + 1),
                title = stKind.courseLabel,
                type = SegmentType.Station,
                ordinal = lap + 1,
                stationNumber = lap + 1,
                stationKind = stKind,
                distanceMeters = null,
                inArchSightings = null,
                durationSeconds = stDur,
                startSecond = cursor,
                endSecond = cursor + stDur,
            )
            cursor += stDur
            segIdx++

            // RoxZone OUT (not after Station 8)
            if (lap < 7) {
                val roxOutDur = customSegDurations?.getOrNull(segIdx) ?: (defaultRoxSec * 0.5)
                items += VenueSimSegment(
                    index = segIdx,
                    tag = "RX",
                    title = "ROX ZONE OUT · RUN ${lap + 2}",
                    type = SegmentType.RoxZone,
                    ordinal = lap + 1,
                    stationNumber = lap + 1,
                    stationKind = stKind,
                    distanceMeters = venue.roxZoneTransitMeters / 2,
                    inArchSightings = null,
                    durationSeconds = roxOutDur,
                    startSecond = cursor,
                    endSecond = cursor + roxOutDur,
                )
                cursor += roxOutDur
                segIdx++
            }
        }

        return VenueSimulationTimeline(
            venue = venue,
            layout = layout,
            segments = items,
            totalDurationSeconds = cursor,
        )
    }

    fun positionFor(layout: VenueExactLayout, seg: VenueSimSegment, t: Float): Vec2 {
        return when (seg.type) {
            SegmentType.Run -> positionOnRun(layout, seg.ordinal, seg.inArchSightings ?: 2, t)
            SegmentType.RoxZone -> positionOnRoxZone(layout, seg, t)
            SegmentType.Station -> positionOnStation(layout, seg.stationNumber ?: 1, t)
        }
    }

    private fun positionOnRun(layout: VenueExactLayout, runIndex: Int, sightings: Int, t: Float): Vec2 {
        val waypoints = layout.outerTrackWaypoints.map { it.toVec2() }
        if (waypoints.size < 2) return layout.inArchPoint.toVec2()

        val startPt = if (runIndex == 1) layout.startTunnelPoint.toVec2() else layout.outArchPoint.toVec2()
        val endPt = if (runIndex == 8) {
            (layout.wallBallInArchPoint ?: layout.inArchPoint).toVec2()
        } else {
            layout.inArchPoint.toVec2()
        }
        val laps = sightings.coerceIn(1, 4)

        val path = buildList {
            add(startPt)
            // Find nearest waypoint to startPt and endPt to join seamlessly
            val startIdx = nearestIndex(waypoints, startPt)
            val endIdx = nearestIndex(waypoints, endPt)
            val loopSize = waypoints.size
            // Traverse laps around the closed outer track
            val extraSteps = if (endIdx >= startIdx) endIdx - startIdx else (loopSize - startIdx) + endIdx
            val totalSteps = (laps - 1) * loopSize + extraSteps + 1
            for (step in 0 until totalSteps) {
                add(waypoints[(startIdx + step) % loopSize])
            }
            add(endPt)
        }
        return samplePolyline(path, t)
    }

    private fun positionOnRoxZone(layout: VenueExactLayout, seg: VenueSimSegment, t: Float): Vec2 {
        val bay = layout.stationBays.firstOrNull { it.stationNumber == seg.stationNumber }
        val isEntry = seg.title.contains("IN")
        val pts = if (isEntry) {
            bay?.pathIn?.map { it.toVec2() }
        } else {
            bay?.pathOut?.map { it.toVec2() }
        }
        if (!pts.isNullOrEmpty() && pts.size >= 2) {
            return samplePolyline(pts, t)
        }
        val from = if (isEntry) layout.inArchPoint.toVec2() else (bay?.exitPoint?.toVec2() ?: layout.inArchPoint.toVec2())
        val to = if (isEntry) (bay?.entryPoint?.toVec2() ?: layout.outArchPoint.toVec2()) else layout.outArchPoint.toVec2()
        return lerp(from, to, t)
    }

    private fun positionOnStation(layout: VenueExactLayout, stationNumber: Int, t: Float): Vec2 {
        val bay = layout.stationBays.firstOrNull { it.stationNumber == stationNumber }
            ?: return layout.inArchPoint.toVec2()
        val poly = bay.polygon.map { it.toVec2() }
        val center = if (poly.isNotEmpty()) {
            Vec2(poly.map { it.x }.average().toFloat(), poly.map { it.y }.average().toFloat())
        } else {
            bay.entryPoint.toVec2()
        }
        val minX = poly.minOfOrNull { it.x } ?: (center.x - 0.02f)
        val maxX = poly.maxOfOrNull { it.x } ?: (center.x + 0.02f)
        val minY = poly.minOfOrNull { it.y } ?: (center.y - 0.04f)
        val maxY = poly.maxOfOrNull { it.y } ?: (center.y + 0.04f)
        val spanX = (maxX - minX).coerceAtLeast(0.01f)
        val spanY = (maxY - minY).coerceAtLeast(0.01f)

        // Station 8 ends by heading to finishArchPoint in the final 15%
        if (stationNumber == 8 && t > 0.85f) {
            val f = (t - 0.85f) / 0.15f
            return lerp(center, layout.finishArchPoint.toVec2(), f)
        }

        return when (bay.motionStyle) {
            "shuttleLane" -> {
                val wave = 0.5f - 0.5f * cos(t * 6f * PI.toFloat())
                if (spanY >= spanX) {
                    Vec2(center.x, minY + spanY * (0.15f + 0.7f * wave))
                } else {
                    Vec2(minX + spanX * (0.15f + 0.7f * wave), center.y)
                }
            }
            "carryLoop" -> {
                val angle = t * 4f * PI.toFloat()
                Vec2(
                    center.x + (spanX * 0.34f) * cos(angle),
                    center.y + (spanY * 0.34f) * sin(angle),
                )
            }
            "ergRow" -> {
                val micro = 0.08f * sin(t * 10f * PI.toFloat())
                Vec2(center.x + spanX * micro, center.y + spanY * micro * 0.5f)
            }
            else -> { // targetRig
                val pulse = 0.10f * sin(t * 8f * PI.toFloat())
                Vec2(center.x, center.y + spanY * pulse)
            }
        }
    }

    private fun nearestIndex(points: List<Vec2>, target: Vec2): Int {
        var best = 0
        var bestDist = Float.MAX_VALUE
        points.forEachIndexed { idx, p ->
            val d = hypot(p.x - target.x, p.y - target.y)
            if (d < bestDist) {
                bestDist = d
                best = idx
            }
        }
        return best
    }

    fun samplePolyline(points: List<Vec2>, fraction: Float): Vec2 {
        if (points.isEmpty()) return Vec2(0.5f, 0.5f)
        if (points.size == 1) return points.first()
        val f = fraction.coerceIn(0f, 1f)
        val lengths = FloatArray(points.size - 1)
        var total = 0f
        for (i in 0 until points.size - 1) {
            val d = hypot(points[i + 1].x - points[i].x, points[i + 1].y - points[i].y)
            lengths[i] = d
            total += d
        }
        if (total <= 1e-6f) return points.first()
        val target = f * total
        var acc = 0f
        for (i in lengths.indices) {
            val segLen = lengths[i]
            if (acc + segLen >= target || i == lengths.lastIndex) {
                val local = if (segLen <= 1e-6f) 0f else ((target - acc) / segLen).coerceIn(0f, 1f)
                return lerp(points[i], points[i + 1], local)
            }
            acc += segLen
        }
        return points.last()
    }

    private fun lerp(a: Vec2, b: Vec2, t: Float): Vec2 =
        Vec2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
}
