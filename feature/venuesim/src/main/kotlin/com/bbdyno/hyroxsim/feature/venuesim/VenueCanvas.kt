package com.bbdyno.hyroxsim.feature.venuesim

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.venue.HyroxVenue
import com.bbdyno.hyroxsim.core.domain.venue.Vec2
import com.bbdyno.hyroxsim.core.domain.venue.VenueExactLayout
import com.bbdyno.hyroxsim.core.domain.venue.VenueSimSegment
import com.bbdyno.hyroxsim.core.domain.venue.toVec2
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val StationBayShortLabels = listOf(
    "01 SKIERG",
    "02 SLED PUSH",
    "03 SLED PULL",
    "04 BURPEE",
    "05 ROW",
    "06 FARMERS",
    "07 LUNGES",
    "08 WALL BALL",
)

@Composable
fun VenueCanvas(
    venue: HyroxVenue,
    layout: VenueExactLayout,
    athletePos: Vec2,
    activeSegment: VenueSimSegment?,
    is3D: Boolean,
    onStationTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tilt by animateFloatAsState(
        targetValue = if (is3D) 1f else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "venue_tilt",
    )
    val measurer = rememberTextMeasurer()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val activeAccent = when (activeSegment?.type) {
        SegmentType.Run -> HyroxColors.Run
        SegmentType.RoxZone -> HyroxColors.RoxZone
        SegmentType.Station -> HyroxColors.VoltGold
        null -> HyroxColors.Accent
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(layout, tilt, canvasSize) {
                detectTapGestures { tap ->
                    if (canvasSize.width == 0 || canvasSize.height == 0) return@detectTapGestures
                    val projector = VenueProjector(
                        width = canvasSize.width.toFloat(),
                        height = canvasSize.height.toFloat(),
                        hallAspect = (venue.hallWidthMeters.toFloat() / venue.hallDepthMeters.coerceAtLeast(1).toFloat()).coerceIn(0.6f, 2.5f),
                        tilt = tilt,
                    )
                    for (bay in layout.stationBays) {
                        val poly = bay.polygon.map { p -> projector.project(p.toVec2()) }
                        if (pointInPolygon(tap, poly)) {
                            onStationTap(bay.stationNumber)
                            return@detectTapGestures
                        }
                    }
                }
            },
    ) {
        canvasSize = IntSize(size.width.toInt(), size.height.toInt())
        val projector = VenueProjector(
            width = size.width,
            height = size.height,
            hallAspect = (venue.hallWidthMeters.toFloat() / venue.hallDepthMeters.coerceAtLeast(1).toFloat()).coerceIn(0.6f, 2.5f),
            tilt = tilt,
        )

        // 1. Subtle architectural CAD grid
        drawCadGrid(projector)

        // 2. Hall footprint polygon (with 3D base extrusion when tilt > 0)
        val hallPts = layout.hallFootprintPolygon.map { it.toVec2() }
        if (hallPts.size >= 3) {
            if (tilt > 0.05f) {
                drawExtrudedPolygon(
                    points = hallPts,
                    projector = projector,
                    heightZ = 0.035f * tilt,
                    topFill = Color(0xFF10131D),
                    sideFill = Color(0xFF0B0D14),
                    rimColor = Color.White.copy(alpha = 0.14f),
                )
            } else {
                drawFlatPolygon(
                    points = hallPts,
                    projector = projector,
                    fill = Color(0xFF10131D),
                    rim = Color.White.copy(alpha = 0.14f),
                    strokeWidthPx = 1.5.dp.toPx(),
                )
            }
        }

        // 3. Ancillary zones (warmup, viewing, sponsor, bridgeCrossing with 45-deg hatching, finishZone)
        layout.ancillaryZones.forEach { zone ->
            val pts = zone.polygon.map { it.toVec2() }
            if (pts.size < 3) return@forEach
            when (zone.kind) {
                "bridgeCrossing" -> {
                    drawFlatPolygon(
                        points = pts,
                        projector = projector,
                        fill = HyroxColors.VoltGold.copy(alpha = 0.10f),
                        rim = HyroxColors.VoltGold.copy(alpha = 0.45f),
                        strokeWidthPx = 1.2.dp.toPx(),
                    )
                    drawBridgeHatching(pts, projector)
                }
                "startTunnel", "inArch", "outArch", "wallBallArch", "finishArch", "ceremonyStage" -> {
                    val blockColor = when (zone.kind) {
                        "finishArch" -> HyroxColors.Official
                        "outArch" -> HyroxColors.RoxZone
                        else -> HyroxColors.VoltGold
                    }
                    if (tilt > 0.08f) {
                        drawExtrudedPolygon(
                            points = pts,
                            projector = projector,
                            heightZ = 0.025f * tilt,
                            topFill = blockColor.copy(alpha = 0.85f),
                            sideFill = blockColor.copy(alpha = 0.45f),
                            rimColor = blockColor,
                        )
                    } else {
                        drawFlatPolygon(
                            points = pts,
                            projector = projector,
                            fill = blockColor.copy(alpha = 0.82f),
                            rim = blockColor,
                            strokeWidthPx = 1.dp.toPx(),
                        )
                    }
                    drawZoneLabel(
                        text = zone.label.ifBlank { zone.kind.uppercase() },
                        pts = pts,
                        projector = projector,
                        measurer = measurer,
                        color = Color.Black,
                        fontSizeSp = 7.5f,
                    )
                }
                else -> {
                    drawFlatPolygon(
                        points = pts,
                        projector = projector,
                        fill = Color.White.copy(alpha = 0.03f),
                        rim = Color.White.copy(alpha = 0.09f),
                        strokeWidthPx = 0.8.dp.toPx(),
                    )
                    if (zone.label.isNotBlank() && zone.kind == "warmupZone") {
                        drawZoneLabel(
                            text = zone.label,
                            pts = pts,
                            projector = projector,
                            measurer = measurer,
                            color = Color.White.copy(alpha = 0.36f),
                            fontSizeSp = 7f,
                        )
                    }
                }
            }
        }

        // 4. ROXZONE polygons
        layout.roxZonePolygons.forEach { polyRaw ->
            val pts = polyRaw.map { it.toVec2() }
            if (pts.size >= 3) {
                drawFlatPolygon(
                    points = pts,
                    projector = projector,
                    fill = HyroxColors.RoxZone.copy(alpha = if (activeSegment?.type == SegmentType.RoxZone) 0.28f else 0.14f),
                    rim = HyroxColors.RoxZone.copy(alpha = 0.55f),
                    strokeWidthPx = 1.2.dp.toPx(),
                )
                drawZoneLabel(
                    text = "ROXZONE",
                    pts = pts,
                    projector = projector,
                    measurer = measurer,
                    color = HyroxColors.RoxZone.copy(alpha = 0.85f),
                    fontSizeSp = 8f,
                )
            }
        }

        // 5. Outer Run Track Loop + Directional Chevrons
        val trackPts = layout.outerTrackWaypoints.map { it.toVec2() }
        if (trackPts.size >= 2) {
            val isRunActive = activeSegment?.type == SegmentType.Run
            val trackPath = Path().apply {
                val first = projector.project(trackPts.first())
                moveTo(first.x, first.y)
                for (i in 1 until trackPts.size) {
                    val p = projector.project(trackPts[i])
                    lineTo(p.x, p.y)
                }
                close()
            }
            val trackStroke = (size.minDimension * venue.trackWidthRatio.toFloat() * 0.65f).coerceIn(10f, 24f)
            drawPath(
                path = trackPath,
                color = HyroxColors.Run.copy(alpha = if (isRunActive) 0.26f else 0.13f),
                style = Stroke(width = trackStroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = trackPath,
                color = HyroxColors.Run.copy(alpha = if (isRunActive) 0.90f else 0.48f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawTrackChevrons(trackPts, projector, HyroxColors.Run.copy(alpha = 0.85f))
        }

        // 6. Station Bays (01 SKIERG .. 08 WALL BALL)
        layout.stationBays.forEach { bay ->
            val pts = bay.polygon.map { it.toVec2() }
            if (pts.size < 3) return@forEach
            val isSelected = activeSegment?.stationNumber == bay.stationNumber && activeSegment.type == SegmentType.Station
            val isApproaching = activeSegment?.stationNumber == bay.stationNumber && activeSegment.type == SegmentType.RoxZone
            val bayTint = when {
                isSelected -> HyroxColors.VoltGold
                isApproaching -> HyroxColors.RoxZone
                else -> Color(0xFF283148)
            }
            val fillAlpha = when {
                isSelected -> 0.34f
                isApproaching -> 0.22f
                else -> 0.55f
            }
            if (tilt > 0.08f) {
                drawExtrudedPolygon(
                    points = pts,
                    projector = projector,
                    heightZ = (if (isSelected) 0.032f else 0.018f) * tilt,
                    topFill = bayTint.copy(alpha = fillAlpha),
                    sideFill = bayTint.copy(alpha = fillAlpha * 0.5f),
                    rimColor = if (isSelected) HyroxColors.VoltGold else Color.White.copy(alpha = 0.22f),
                )
            } else {
                drawFlatPolygon(
                    points = pts,
                    projector = projector,
                    fill = bayTint.copy(alpha = fillAlpha),
                    rim = if (isSelected) HyroxColors.VoltGold else Color.White.copy(alpha = 0.22f),
                    strokeWidthPx = if (isSelected) 2.dp.toPx() else 1.dp.toPx(),
                )
            }

            // Active pathIn/pathOut dash
            if (isSelected || isApproaching) {
                val guide = (bay.pathIn + bay.pathOut).map { it.toVec2() }
                if (guide.size >= 2) {
                    val gp = Path().apply {
                        val s = projector.project(guide.first())
                        moveTo(s.x, s.y)
                        guide.drop(1).forEach {
                            val p = projector.project(it)
                            lineTo(p.x, p.y)
                        }
                    }
                    drawPath(
                        gp,
                        color = HyroxColors.RoxZone.copy(alpha = 0.7f),
                        style = Stroke(
                            width = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                        ),
                    )
                }
            }

            val label = StationBayShortLabels.getOrNull(bay.stationNumber - 1) ?: "%02d".format(bay.stationNumber)
            drawZoneLabel(
                text = label,
                pts = pts,
                projector = projector,
                measurer = measurer,
                color = if (isSelected) HyroxColors.VoltGold else Color.White.copy(alpha = 0.85f),
                fontSizeSp = 7.2f,
            )
        }

        // 7. Hydration & Medic dots
        layout.hydrationPoints.forEach { pt ->
            val p = projector.project(pt.toVec2())
            drawCircle(HyroxColors.Run, radius = 3.dp.toPx(), center = p)
        }
        layout.medicPoints.forEach { pt ->
            val p = projector.project(pt.toVec2())
            drawCircle(HyroxColors.Destructive, radius = 3.5.dp.toPx(), center = p)
        }

        // 8. 60fps Glowing Athlete Puck
        val puckCenter = projector.project(athletePos, z = 0.03f * tilt)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(activeAccent.copy(alpha = 0.55f), activeAccent.copy(alpha = 0f)),
                center = puckCenter,
                radius = 22.dp.toPx(),
            ),
            radius = 22.dp.toPx(),
            center = puckCenter,
        )
        drawCircle(
            color = Color.Black,
            radius = 8.5.dp.toPx(),
            center = puckCenter,
        )
        drawCircle(
            color = activeAccent,
            radius = 6.dp.toPx(),
            center = puckCenter,
        )
        drawCircle(
            color = Color.White,
            radius = 2.4.dp.toPx(),
            center = puckCenter,
        )
    }
}

private class VenueProjector(
    private val width: Float,
    private val height: Float,
    hallAspect: Float,
    private val tilt: Float,
) {
    private val pad = width.coerceAtMost(height) * 0.06f
    private val availW = (width - pad * 2f).coerceAtLeast(10f)
    private val availH = (height - pad * 2f).coerceAtLeast(10f)

    private val boxW: Float
    private val boxH: Float

    init {
        if (availW / availH > hallAspect) {
            boxH = availH
            boxW = boxH * hallAspect
        } else {
            boxW = availW
            boxH = boxW / hallAspect
        }
    }

    private val cx = width / 2f
    private val cy = height / 2f

    fun project(v: Vec2, z: Float = 0f): Offset {
        val dx = (v.x - 0.5f) * boxW
        val dy = (v.y - 0.5f) * boxH
        // Blend smoothly between 2D CAD and 3D Isometric tilt
        val yaw = 0.42f * tilt
        val cosY = cos(yaw)
        val sinY = sin(yaw)
        val rx = dx * cosY - dy * sinY
        val ry = dx * sinY + dy * cosY
        val squashY = 1f - 0.36f * tilt
        val zOffset = z * boxH * 0.9f
        return Offset(cx + rx * (1f - 0.08f * tilt), cy + ry * squashY - zOffset)
    }
}

private fun DrawScope.drawCadGrid(projector: VenueProjector) {
    val gridColor = Color.White.copy(alpha = 0.035f)
    for (i in 0..10) {
        val t = i / 10f
        val a = projector.project(Vec2(t, 0f))
        val b = projector.project(Vec2(t, 1f))
        drawLine(gridColor, a, b, strokeWidth = 1f)
        val c = projector.project(Vec2(0f, t))
        val d = projector.project(Vec2(1f, t))
        drawLine(gridColor, c, d, strokeWidth = 1f)
    }
}

private fun DrawScope.drawFlatPolygon(
    points: List<Vec2>,
    projector: VenueProjector,
    fill: Color,
    rim: Color,
    strokeWidthPx: Float,
) {
    val path = Path().apply {
        val first = projector.project(points.first())
        moveTo(first.x, first.y)
        points.drop(1).forEach {
            val p = projector.project(it)
            lineTo(p.x, p.y)
        }
        close()
    }
    drawPath(path, color = fill)
    drawPath(path, color = rim, style = Stroke(width = strokeWidthPx, join = StrokeJoin.Round))
}

private fun DrawScope.drawExtrudedPolygon(
    points: List<Vec2>,
    projector: VenueProjector,
    heightZ: Float,
    topFill: Color,
    sideFill: Color,
    rimColor: Color,
) {
    // Draw side walls for each edge
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        val ab = projector.project(a, 0f)
        val bb = projector.project(b, 0f)
        val at = projector.project(a, heightZ)
        val bt = projector.project(b, heightZ)
        val wall = Path().apply {
            moveTo(ab.x, ab.y)
            lineTo(bb.x, bb.y)
            lineTo(bt.x, bt.y)
            lineTo(at.x, at.y)
            close()
        }
        drawPath(wall, color = sideFill)
    }
    // Top cap
    val topPath = Path().apply {
        val first = projector.project(points.first(), heightZ)
        moveTo(first.x, first.y)
        points.drop(1).forEach {
            val p = projector.project(it, heightZ)
            lineTo(p.x, p.y)
        }
        close()
    }
    drawPath(topPath, color = topFill)
    drawPath(topPath, color = rimColor, style = Stroke(width = 1.2.dp.toPx(), join = StrokeJoin.Round))
}

private fun DrawScope.drawBridgeHatching(points: List<Vec2>, projector: VenueProjector) {
    val minX = points.minOf { it.x }
    val maxX = points.maxOf { it.x }
    val minY = points.minOf { it.y }
    val maxY = points.maxOf { it.y }
    val steps = 6
    val w = maxX - minX
    val h = maxY - minY
    for (i in 0..steps) {
        val f = i.toFloat() / steps
        val p1 = projector.project(Vec2(minX + w * f, minY))
        val p2 = projector.project(Vec2(minX, minY + h * f))
        drawLine(HyroxColors.VoltGold.copy(alpha = 0.45f), p1, p2, strokeWidth = 1.dp.toPx())
    }
}

private fun DrawScope.drawTrackChevrons(points: List<Vec2>, projector: VenueProjector, color: Color) {
    val arrowLen = 5.5.dp.toPx()
    for (i in points.indices) {
        val a = projector.project(points[i])
        val b = projector.project(points[(i + 1) % points.size])
        val len = hypot(b.x - a.x, b.y - a.y)
        if (len < 28f) continue
        val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
        val angle = atan2(b.y - a.y, b.x - a.x)
        val left = Offset(
            mid.x - arrowLen * cos(angle - 0.55f),
            mid.y - arrowLen * sin(angle - 0.55f),
        )
        val right = Offset(
            mid.x - arrowLen * cos(angle + 0.55f),
            mid.y - arrowLen * sin(angle + 0.55f),
        )
        drawLine(color, left, mid, strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, right, mid, strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawZoneLabel(
    text: String,
    pts: List<Vec2>,
    projector: VenueProjector,
    measurer: TextMeasurer,
    color: Color,
    fontSizeSp: Float,
) {
    val center = Vec2(pts.map { it.x }.average().toFloat(), pts.map { it.y }.average().toFloat())
    val screenCenter = projector.project(center, z = 0.02f)
    val result = measurer.measure(
        text = text,
        style = TextStyle(
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.4.sp,
        ),
        maxLines = 1,
    )
    drawText(
        textLayoutResult = result,
        color = color,
        topLeft = Offset(
            x = screenCenter.x - result.size.width / 2f,
            y = screenCenter.y - result.size.height / 2f,
        ),
    )
}

private fun pointInPolygon(point: Offset, polygon: List<Offset>): Boolean {
    if (polygon.size < 3) return false
    var inside = false
    var j = polygon.lastIndex
    for (i in polygon.indices) {
        val pi = polygon[i]
        val pj = polygon[j]
        val intersect = ((pi.y > point.y) != (pj.y > point.y)) &&
            (point.x < (pj.x - pi.x) * (point.y - pi.y) / ((pj.y - pi.y).takeIf { it != 0f } ?: 1e-6f) + pi.x)
        if (intersect) inside = !inside
        j = i
    }
    return inside
}
