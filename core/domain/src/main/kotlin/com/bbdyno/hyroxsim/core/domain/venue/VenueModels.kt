package com.bbdyno.hyroxsim.core.domain.venue

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Serializable
data class VenueDataset(
    val schemaVersion: Int = 2,
    val datasetVersion: String = "",
    val officialMapCount: Int = 0,
    val venueCount: Int = 0,
    val venues: List<HyroxVenue> = emptyList(),
)

@Serializable
data class HyroxVenue(
    val id: String,
    val code: String = "",
    val defaultName: String,
    val venueHallName: String = "",
    val countryCode: String = "",
    val region: String = "",
    val topology: String = "columnedSteppedHall",
    val isOfficialMap: Boolean = false,
    val trackDirection: String = "counterClockwise",
    val trackWidthRatio: Double = 0.068,
    val hallWidthMeters: Int = 180,
    val hallDepthMeters: Int = 100,
    val trackLengthMeters: Int = 460,
    val runDistancesMeters: List<Int> = List(8) { 1000 },
    val inArchSightings: List<Int> = List(8) { 2 },
    val roxZoneTransitMeters: Int = 90,
    val zoneLabels: List<String> = emptyList(),
    val cityKeywords: List<String> = emptyList(),
    val citySlug: String? = null,
    val exactLayout: VenueExactLayout? = null,
) {
    val flagEmoji: String get() = countryFlagEmoji(countryCode)
    val isClockwise: Boolean get() = trackDirection == "clockwise"
}

@Serializable
data class VenueExactLayout(
    val hallFootprintPolygon: List<List<Double>> = emptyList(),
    val outerTrackWaypoints: List<List<Double>> = emptyList(),
    val roxZonePolygons: List<List<List<Double>>> = emptyList(),
    val startTunnelPoint: List<Double> = listOf(0.08, 0.88),
    val inArchPoint: List<Double> = listOf(0.22, 0.86),
    val outArchPoint: List<Double> = listOf(0.88, 0.86),
    val wallBallInArchPoint: List<Double>? = null,
    val finishArchPoint: List<Double> = listOf(0.88, 0.46),
    val hydrationPoints: List<List<Double>> = emptyList(),
    val medicPoints: List<List<Double>> = emptyList(),
    val ancillaryZones: List<VenueAncillaryZone> = emptyList(),
    val stationBays: List<VenueStationBay> = emptyList(),
)

@Serializable
data class VenueAncillaryZone(
    val kind: String,
    val label: String = "",
    val polygon: List<List<Double>> = emptyList(),
)

@Serializable
data class VenueStationBay(
    val stationNumber: Int,
    val kind: String,
    val motionStyle: String = "ergRow",
    val rect: List<Double> = emptyList(),
    val polygon: List<List<Double>> = emptyList(),
    val headingDegrees: Double = 0.0,
    val entryPoint: List<Double> = emptyList(),
    val exitPoint: List<Double> = emptyList(),
    val pathIn: List<List<Double>> = emptyList(),
    val pathOut: List<List<Double>> = emptyList(),
)

data class Vec2(val x: Float, val y: Float)

fun List<Double>.toVec2(fallbackX: Float = 0.5f, fallbackY: Float = 0.5f): Vec2 =
    if (size >= 2) Vec2(this[0].toFloat(), this[1].toFloat()) else Vec2(fallbackX, fallbackY)

fun countryFlagEmoji(countryCode: String): String {
    val upper = countryCode.uppercase().trim()
    if (upper.length != 2 || !upper.all { it in 'A'..'Z' }) return "🏟️"
    val first = Character.codePointAt(upper, 0) - 'A'.code + 0x1F1E6
    val second = Character.codePointAt(upper, 1) - 'A'.code + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}

object VenueCatalogParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun decodeDataset(rawJson: String): VenueDataset =
        json.decodeFromString(VenueDataset.serializer(), rawJson)

    fun decodeVenues(rawJson: String): List<HyroxVenue> = decodeDataset(rawJson).venues

    /**
     * Returns explicit official/blueprint layout if present, or generates a deterministic
     * topology-aware procedural layout so every one of the 89 global venues renders cleanly.
     */
    fun resolveLayout(venue: HyroxVenue): VenueExactLayout {
        val explicit = venue.exactLayout
        if (explicit != null && explicit.outerTrackWaypoints.isNotEmpty() && explicit.stationBays.size >= 8) {
            return explicit
        }
        return synthesizeProceduralLayout(venue)
    }

    private fun synthesizeProceduralLayout(venue: HyroxVenue): VenueExactLayout {
        val cw = venue.isClockwise
        val hallPoly = when (venue.topology) {
            "ovalStadium", "domeAnnexHybrid" -> (0 until 16).map { i ->
                val a = (i.toDouble() / 16.0) * 2.0 * PI
                listOf(0.5 + 0.47 * cos(a), 0.5 + 0.45 * sin(a))
            }
            "narrowPier" -> listOf(
                listOf(0.02, 0.14), listOf(0.98, 0.14), listOf(0.98, 0.86), listOf(0.02, 0.86),
            )
            "cruciformNave" -> listOf(
                listOf(0.18, 0.04), listOf(0.82, 0.04), listOf(0.82, 0.22), listOf(0.97, 0.22),
                listOf(0.97, 0.78), listOf(0.82, 0.78), listOf(0.82, 0.96), listOf(0.18, 0.96),
                listOf(0.18, 0.78), listOf(0.03, 0.78), listOf(0.03, 0.22), listOf(0.18, 0.22),
            )
            else -> listOf(
                listOf(0.02, 0.04), listOf(0.98, 0.04), listOf(0.98, 0.96), listOf(0.02, 0.96),
            )
        }

        val ccwWaypoints = when (venue.topology) {
            "ovalStadium", "domeAnnexHybrid" -> (0 until 14).map { i ->
                val a = (1.0 - i.toDouble() / 14.0) * 2.0 * PI + PI * 0.25
                listOf(0.5 + 0.41 * cos(a), 0.5 + 0.39 * sin(a))
            }
            "chicaneMultiHall" -> listOf(
                listOf(0.90, 0.88), listOf(0.94, 0.88), listOf(0.94, 0.14),
                listOf(0.62, 0.14), listOf(0.56, 0.22), listOf(0.42, 0.22),
                listOf(0.36, 0.14), listOf(0.10, 0.14), listOf(0.10, 0.88),
                listOf(0.24, 0.88), listOf(0.86, 0.88),
            )
            "narrowPier" -> listOf(
                listOf(0.88, 0.80), listOf(0.94, 0.80), listOf(0.94, 0.20),
                listOf(0.10, 0.20), listOf(0.10, 0.80), listOf(0.24, 0.80), listOf(0.84, 0.80),
            )
            else -> listOf(
                listOf(0.88, 0.89), listOf(0.94, 0.89), listOf(0.94, 0.13),
                listOf(0.11, 0.13), listOf(0.11, 0.89), listOf(0.23, 0.89), listOf(0.85, 0.89),
            )
        }
        val trackWaypoints = if (cw) ccwWaypoints.reversed() else ccwWaypoints

        val roxPoly = listOf(
            listOf(0.17, 0.74), listOf(0.87, 0.74), listOf(0.87, 0.83), listOf(0.17, 0.83),
        )

        val inArch = listOf(0.23, 0.85)
        val outArch = listOf(0.85, 0.85)
        val startPt = listOf(0.06, 0.89)
        val finishPt = listOf(0.87, 0.48)

        val stationSpecs = listOf(
            Triple(1, "skiErg", "ergRow"),
            Triple(2, "sledPush", "shuttleLane"),
            Triple(3, "sledPull", "shuttleLane"),
            Triple(4, "burpeeBroadJumps", "shuttleLane"),
            Triple(5, "rowing", "ergRow"),
            Triple(6, "farmersCarry", "carryLoop"),
            Triple(7, "sandbagLunges", "shuttleLane"),
            Triple(8, "wallBalls", "targetRig"),
        )

        val bays = stationSpecs.mapIndexed { idx, (num, kind, motion) ->
            // Stations arranged cleanly in 2 rows inside the arena core
            val col = idx % 4
            val row = idx / 4
            val x0 = 0.19 + col * 0.175
            val x1 = x0 + 0.135
            val y0 = if (row == 0) 0.25 else 0.49
            val y1 = y0 + 0.19
            val entry = listOf((x0 + x1) * 0.5 - 0.02, y1)
            val exit = listOf((x0 + x1) * 0.5 + 0.02, y1)
            val corridorY = 0.78
            VenueStationBay(
                stationNumber = num,
                kind = kind,
                motionStyle = motion,
                rect = listOf(x0, y0, x1 - x0, y1 - y0),
                polygon = listOf(listOf(x0, y0), listOf(x1, y0), listOf(x1, y1), listOf(x0, y1)),
                headingDegrees = if (row == 0) -90.0 else 90.0,
                entryPoint = entry,
                exitPoint = exit,
                pathIn = listOf(inArch, listOf(inArch[0], corridorY), listOf(entry[0], corridorY), entry),
                pathOut = listOf(exit, listOf(exit[0], corridorY), listOf(outArch[0], corridorY), outArch),
            )
        }

        val ancillary = buildList {
            add(
                VenueAncillaryZone(
                    kind = "warmupZone",
                    label = venue.zoneLabels.firstOrNull() ?: "WARM-UP / RELAY",
                    polygon = listOf(listOf(0.025, 0.16), listOf(0.09, 0.16), listOf(0.09, 0.80), listOf(0.025, 0.80)),
                ),
            )
            add(
                VenueAncillaryZone(
                    kind = "startTunnel",
                    label = "START",
                    polygon = listOf(listOf(0.025, 0.83), listOf(0.095, 0.83), listOf(0.095, 0.94), listOf(0.025, 0.94)),
                ),
            )
            add(
                VenueAncillaryZone(
                    kind = "inArch",
                    label = "IN",
                    polygon = listOf(listOf(0.215, 0.81), listOf(0.245, 0.81), listOf(0.245, 0.92), listOf(0.215, 0.92)),
                ),
            )
            add(
                VenueAncillaryZone(
                    kind = "outArch",
                    label = "OUT",
                    polygon = listOf(listOf(0.835, 0.81), listOf(0.865, 0.81), listOf(0.865, 0.92), listOf(0.835, 0.92)),
                ),
            )
            add(
                VenueAncillaryZone(
                    kind = "finishArch",
                    label = "FINISH",
                    polygon = listOf(listOf(0.855, 0.42), listOf(0.905, 0.42), listOf(0.905, 0.54), listOf(0.855, 0.54)),
                ),
            )
            if (venue.topology == "multiHallTruss" || venue.topology == "chicaneMultiHall" || venue.topology == "columnedSteppedHall") {
                add(
                    VenueAncillaryZone(
                        kind = "bridgeCrossing",
                        label = "BRIDGE",
                        polygon = listOf(listOf(0.46, 0.06), listOf(0.56, 0.06), listOf(0.56, 0.21), listOf(0.46, 0.21)),
                    ),
                )
            }
        }

        return VenueExactLayout(
            hallFootprintPolygon = hallPoly,
            outerTrackWaypoints = trackWaypoints,
            roxZonePolygons = listOf(roxPoly),
            startTunnelPoint = startPt,
            inArchPoint = inArch,
            outArchPoint = outArch,
            wallBallInArchPoint = inArch,
            finishArchPoint = finishPt,
            hydrationPoints = listOf(listOf(0.36, 0.80), listOf(0.62, 0.80)),
            medicPoints = listOf(listOf(0.50, 0.72)),
            ancillaryZones = ancillary,
            stationBays = bays,
        )
    }
}
