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
     * topology-aware procedural layout so every one of the 85 global venues renders cleanly
     * with real HYROX pit-lane physics (same-straight IN/OUT, side-by-side 01..07 + East/North Finish).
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
            "chicaneMultiHall" -> listOf(
                listOf(0.04, 0.08), listOf(0.60, 0.08), listOf(0.62, 0.105), listOf(0.65, 0.105),
                listOf(0.67, 0.08), listOf(0.96, 0.08), listOf(0.96, 0.92), listOf(0.67, 0.92),
                listOf(0.65, 0.895), listOf(0.62, 0.895), listOf(0.60, 0.92), listOf(0.04, 0.92),
            )
            else -> listOf(
                listOf(0.04, 0.08), listOf(0.96, 0.08), listOf(0.96, 0.92), listOf(0.04, 0.92),
            )
        }

        val isTopRox = venue.topology == "skyDomeSplit" || venue.topology == "narrowPier"

        val ccwWaypoints = when (venue.topology) {
            "ovalStadium", "domeAnnexHybrid" -> (0 until 14).map { i ->
                val a = (1.0 - i.toDouble() / 14.0) * 2.0 * PI + PI * 0.25
                listOf(0.5 + 0.41 * cos(a), 0.5 + 0.39 * sin(a))
            }
            "chicaneMultiHall" -> listOf(
                listOf(0.86, 0.87), listOf(0.92, 0.82), listOf(0.92, 0.17),
                listOf(0.86, 0.13), listOf(0.67, 0.13), listOf(0.635, 0.15),
                listOf(0.60, 0.13), listOf(0.14, 0.13), listOf(0.08, 0.17),
                listOf(0.08, 0.82), listOf(0.14, 0.87), listOf(0.60, 0.87),
                listOf(0.635, 0.85), listOf(0.67, 0.87),
            )
            "narrowPier" -> listOf(
                listOf(0.88, 0.19), listOf(0.12, 0.19), listOf(0.08, 0.50),
                listOf(0.12, 0.81), listOf(0.88, 0.81), listOf(0.92, 0.50),
            )
            "skyDomeSplit" -> listOf(
                listOf(0.86, 0.13), listOf(0.14, 0.13), listOf(0.09, 0.18),
                listOf(0.09, 0.82), listOf(0.14, 0.87), listOf(0.86, 0.87),
                listOf(0.91, 0.82), listOf(0.91, 0.18),
            )
            else -> listOf(
                listOf(0.86, 0.87), listOf(0.92, 0.82), listOf(0.92, 0.17),
                listOf(0.86, 0.13), listOf(0.14, 0.13), listOf(0.08, 0.17),
                listOf(0.08, 0.82), listOf(0.14, 0.87),
            )
        }
        val trackWaypoints = if (cw) ccwWaypoints.reversed() else ccwWaypoints

        val roxPoly = if (isTopRox) {
            listOf(listOf(0.16, 0.21), listOf(0.84, 0.21), listOf(0.84, 0.31), listOf(0.16, 0.31))
        } else {
            listOf(listOf(0.16, 0.71), listOf(0.84, 0.71), listOf(0.84, 0.81), listOf(0.16, 0.81))
        }

        val inArch = if (isTopRox) listOf(0.76, 0.19) else listOf(0.22, 0.82)
        val outArch = if (isTopRox) listOf(0.22, 0.19) else listOf(0.80, 0.82)
        val startPt = listOf(0.11, 0.82)
        val finishPt = if (isTopRox) listOf(0.82, 0.65) else listOf(0.82, 0.29)
        val corridorY = if (isTopRox) 0.26 else 0.76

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
            val isWB = num == 8
            val x0 = if (isWB) 0.765 else (0.145 + idx * 0.086)
            val w = if (isWB) 0.105 else 0.074
            val x1 = x0 + w
            val y0 = if (isTopRox) 0.33 else 0.42
            val y1 = if (isTopRox) (if (isWB) 0.56 else 0.62) else 0.69
            val entryY = if (isTopRox) y0 else y1
            val exitY = if (isWB) (if (isTopRox) y1 else y0) else entryY
            val entry = listOf(x0 + w * 0.35, entryY)
            val exit = if (isWB) listOf(x0 + w * 0.50, exitY) else listOf(x0 + w * 0.68, exitY)
            VenueStationBay(
                stationNumber = num,
                kind = kind,
                motionStyle = motion,
                rect = listOf(x0, y0, w, y1 - y0),
                polygon = listOf(listOf(x0, y0), listOf(x1, y0), listOf(x1, y1), listOf(x0, y1)),
                headingDegrees = if (isTopRox) 90.0 else -90.0,
                entryPoint = entry,
                exitPoint = exit,
                pathIn = listOf(inArch, listOf(inArch[0], corridorY), listOf(entry[0], corridorY), entry),
                pathOut = if (isWB) {
                    listOf(exit, finishPt)
                } else {
                    listOf(exit, listOf(exit[0], corridorY), listOf(outArch[0], corridorY), outArch)
                },
            )
        }

        val ancillary = buildList {
            add(
                VenueAncillaryZone(
                    kind = "warmupZone",
                    label = venue.zoneLabels.firstOrNull() ?: "WARM-UP / RELAY",
                    polygon = listOf(listOf(0.045, 0.16), listOf(0.09, 0.16), listOf(0.09, 0.75), listOf(0.045, 0.75)),
                ),
            )
            add(
                VenueAncillaryZone(
                    kind = "startTunnel",
                    label = "START",
                    polygon = listOf(listOf(0.045, 0.77), listOf(0.115, 0.77), listOf(0.115, 0.87), listOf(0.045, 0.87)),
                ),
            )
            add(
                VenueAncillaryZone(
                    kind = "inArch",
                    label = "IN",
                    polygon = listOf(listOf(inArch[0] - 0.016, inArch[1] - 0.025), listOf(inArch[0] + 0.016, inArch[1] - 0.025), listOf(inArch[0] + 0.016, inArch[1] + 0.025), listOf(inArch[0] - 0.016, inArch[1] + 0.025)),
                ),
            )
            add(
                VenueAncillaryZone(
                    kind = "outArch",
                    label = "OUT",
                    polygon = listOf(listOf(outArch[0] - 0.016, outArch[1] - 0.025), listOf(outArch[0] + 0.016, outArch[1] - 0.025), listOf(outArch[0] + 0.016, outArch[1] + 0.025), listOf(outArch[0] - 0.016, outArch[1] + 0.025)),
                ),
            )
            add(
                VenueAncillaryZone(
                    kind = "finishArch",
                    label = "FINISH",
                    polygon = listOf(listOf(finishPt[0] - 0.028, finishPt[1] - 0.022), listOf(finishPt[0] + 0.028, finishPt[1] - 0.022), listOf(finishPt[0] + 0.028, finishPt[1] + 0.022), listOf(finishPt[0] - 0.028, finishPt[1] + 0.022)),
                ),
            )
            if (venue.topology == "multiHallTruss" || venue.topology == "chicaneMultiHall" || venue.topology == "columnedSteppedHall") {
                add(
                    VenueAncillaryZone(
                        kind = "bridgeCrossing",
                        label = "BRIDGE",
                        polygon = listOf(listOf(0.45, 0.10), listOf(0.55, 0.10), listOf(0.55, 0.21), listOf(0.45, 0.21)),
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
            hydrationPoints = listOf(listOf(0.36, corridorY), listOf(0.62, corridorY)),
            medicPoints = listOf(listOf(0.50, corridorY)),
            ancillaryZones = ancillary,
            stationBays = bays,
        )
    }
}
