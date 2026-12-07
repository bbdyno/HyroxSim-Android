package com.bbdyno.hyroxsim.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WearSyncCodecTest {

    @Test
    fun syncStatePayloadRoundTripsCleanly() {
        val custom = WorkoutTemplate(
            id = "custom-1",
            name = "Seoul Prep",
            division = HyroxDivision.MenOpenSingle,
            segments = listOf(
                WorkoutSegment.run(1000.0),
                WorkoutSegment.roxZone(),
                WorkoutSegment.station(StationKind.SkiErg),
            ),
            usesRoxZone = true,
            createdAtEpochMs = 1_700_000_000_000L,
            isBuiltIn = false,
        )
        val payload = WearSyncStatePayload(
            themeId = "kintexCyan",
            raceEpochDay = 20_500L,
            raceGoalSeconds = 5094,
            selectedDivisionRaw = HyroxDivision.MenOpenSingle.raw,
            goals = listOf(
                WearGoalSummary(
                    templateId = WorkoutTemplate.builtInId(HyroxDivision.MenOpenSingle),
                    divisionRaw = HyroxDivision.MenOpenSingle.raw,
                    targetTotalMs = 5_094_000L,
                    targetSegmentsMs = listOf(240_000L, 30_000L, 235_000L),
                ),
            ),
            customTemplates = listOf(custom),
            syncedAtEpochMs = 1_700_000_123_000L,
        )

        val encoded = WearSyncCodec.encodeSyncState(payload)
        val decoded = WearSyncCodec.decodeSyncState(encoded)
        assertNotNull(decoded)
        assertEquals("kintexCyan", decoded!!.themeId)
        assertEquals(20_500L, decoded.raceEpochDay)
        assertEquals(5094, decoded.raceGoalSeconds)
        assertEquals(1, decoded.goals.size)
        assertEquals(1, decoded.customTemplates.size)
        assertEquals("Seoul Prep", decoded.customTemplates.first().name)
    }

    @Test
    fun completedWorkoutPayloadPreservesWearSource() {
        val template = WorkoutTemplate.hyroxPreset(HyroxDivision.MixedDouble)
        val engine = WorkoutEngine(template)
        var now = 1_700_000_000_000L
        engine.start(now)
        now += 60_000L
        engine.finish(now)
        val completed = engine.makeCompletedWorkout(WorkoutSource.Wear)

        val bytes = WearSyncCodec.encodeCompletedWorkout(WearWorkoutSyncPayload(completed, now))
        val decoded = WearSyncCodec.decodeCompletedWorkout(bytes)
        assertNotNull(decoded)
        assertEquals(WorkoutSource.Wear, decoded!!.workout.source)
        assertEquals(HyroxDivision.MixedDouble, decoded.workout.division)
        assertEquals(60_000L, decoded.workout.totalActiveDurationMs)
        assertTrue(decoded.workout.segments.isNotEmpty())
    }
}
