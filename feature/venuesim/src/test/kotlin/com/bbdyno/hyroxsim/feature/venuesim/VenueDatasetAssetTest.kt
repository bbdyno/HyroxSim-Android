package com.bbdyno.hyroxsim.feature.venuesim

import com.bbdyno.hyroxsim.core.domain.venue.VenueCatalogParser
import com.bbdyno.hyroxsim.core.domain.venue.VenuePathSimulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VenueDatasetAssetTest {

    @Test
    fun allGlobalVenuesDecodeAndBuild31SegmentSimulation() {
        val candidates = listOf(
            File("src/main/assets/venues_global.json"),
            File("feature/venuesim/src/main/assets/venues_global.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("venues_global.json not found from ${File(".").absolutePath}")

        val venues = VenueCatalogParser.decodeVenues(file.readText())
        assertTrue("Expected at least 86 venues, got ${venues.size}", venues.size >= 86)
        assertEquals(22, venues.count { it.isOfficialMap })

        val seoul = venues.firstOrNull { it.id == "seoul-kintex" }
        assertTrue("Seoul KINTEX missing", seoul != null)

        venues.forEach { venue ->
            val layout = VenueCatalogParser.resolveLayout(venue)
            assertTrue("${venue.id} missing hall footprint", layout.hallFootprintPolygon.size >= 3)
            assertTrue("${venue.id} missing track waypoints", layout.outerTrackWaypoints.size >= 4)
            assertEquals("${venue.id} should have 8 station bays", 8, layout.stationBays.size)

            val timeline = VenuePathSimulator.buildTimeline(venue)
            assertEquals("${venue.id} timeline should have 31 segments", 31, timeline.segments.size)
            val startPos = timeline.athletePosition(0.0)
            val midPos = timeline.athletePosition(timeline.totalDurationSeconds * 0.5)
            val endPos = timeline.athletePosition(timeline.totalDurationSeconds)
            assertTrue(startPos.x in 0f..1f && startPos.y in 0f..1f)
            assertTrue(midPos.x in 0f..1f && midPos.y in 0f..1f)
            assertTrue(endPos.x in 0f..1f && endPos.y in 0f..1f)
        }
    }
}
