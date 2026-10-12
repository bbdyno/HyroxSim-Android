package com.bbdyno.hyroxsim.core.domain

import com.bbdyno.hyroxsim.core.domain.analysis.TrainingSessionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInTemplatesTest {

    /** 프리셋 ID 가 매번 달라지면 저장해 둔 목표를 다시 찾지 못한다. */
    @Test
    fun presetIdsAreStable() {
        val a = WorkoutTemplate.hyroxPreset(HyroxDivision.WomenProSingle)
        val b = WorkoutTemplate.hyroxPreset(HyroxDivision.WomenProSingle)
        assertEquals("builtin:womenProSingle", a.id)
        assertEquals(a, b)
        assertEquals(31, a.segments.size)
        assertEquals(31, a.segments.map { it.id }.toSet().size)
        assertEquals(a, BuiltInTemplates.resolve(a.id))
    }

    @Test
    fun planBlocksAlternateRunAndStation() {
        val blocks = WorkoutTemplate.hyroxPreset(HyroxDivision.MenOpenSingle).planBlocks
        assertEquals(16, blocks.size)
        assertEquals(listOf("R1", "01", "R2", "02"), blocks.take(4).map { it.tag })
        assertEquals("R8", blocks[14].tag)
        assertEquals(StationKind.WallBalls, blocks[15].stationKind)
        // 런 블록은 런과 앞뒤 록스존을 합친다: 첫 블록은 런 + 록스존 1개.
        assertEquals(listOf(0, 1), blocks[0].segmentIndices)
        assertEquals(listOf(3, 4, 5), blocks[2].segmentIndices)
        assertEquals(31, blocks.sumOf { it.segmentIndices.size })
    }

    @Test
    fun targetsFlowIntoPlanBlocks() {
        val template = WorkoutTemplate.hyroxPreset(HyroxDivision.MenOpenSingle)
        val targets = template.segments.map {
            when (it.type) {
                SegmentType.Run -> 300
                SegmentType.RoxZone -> 20
                SegmentType.Station -> 200
            }
        }
        val blocks = template.withTargets(targets).planBlocks
        assertEquals(320.0, blocks[0].goalSeconds, 0.0)
        assertEquals(200.0, blocks[1].goalSeconds, 0.0)
        assertEquals(340.0, blocks[2].goalSeconds, 0.0)
        assertEquals(targets.sum().toDouble(), blocks.sumOf { it.goalSeconds }, 0.0)
        // 길이가 안 맞는 목표는 무시한다.
        assertEquals(template, template.withTargets(listOf(1, 2, 3)))
    }

    @Test
    fun resultBlocksCarryActualAndGoal() {
        val template = WorkoutTemplate.hyroxPreset(HyroxDivision.MenOpenSingle)
        val engine = WorkoutEngine(template)
        var now = 1_000_000L
        engine.start(now)
        repeat(4) {
            now += 100_000
            engine.advance(now)
        }
        engine.finish(now + 5_000)
        val blocks = engine.makeCompletedWorkout(WorkoutSource.Manual).resultBlocks
        // 런+록스 / 스키 / (록스 + 런 일부) 까지 달렸다.
        assertEquals(listOf("R1", "01", "R2"), blocks.map { it.tag })
        assertEquals(200.0, blocks[0].actualSeconds, 0.0)
        assertEquals(100.0, blocks[1].actualSeconds, 0.0)
        assertEquals("SkiErg", blocks[1].stationName)
        assertEquals(StationKind.SkiErg, blocks[1].stationKind)
        assertEquals(105.0, blocks[2].actualSeconds, 0.0)
        assertNotNull(blocks[0].deltaSeconds)
    }

    @Test
    fun trainingSessionsResolveFromTheirKey() {
        val division = HyroxDivision.WomenOpenSingle
        for (kind in TrainingSessions.startable) {
            val key = TrainingSessions.templateId(kind, division)
            val template = BuiltInTemplates.resolve(key) { "name-${it.raw}" }
            assertNotNull("$kind", template)
            assertEquals(key, template!!.id)
            assertEquals("name-${kind.raw}", template.name)
            assertTrue(template.isBuiltIn)
            assertNull("sessions never count as an official race", template.division)
            assertFalse(template.segments.isEmpty())
            assertEquals(template.segments.size, template.segments.map { it.id }.toSet().size)
        }
        assertNull(BuiltInTemplates.resolve("session:pftBenchmark:menOpenSingle"))
        assertNull(BuiltInTemplates.resolve("session:nope:menOpenSingle"))
        assertNull(BuiltInTemplates.resolve("some-uuid"))
    }

    /** 여자 오픈 월볼 75회 → 23·19·15·11·7, 합 75. */
    @Test
    fun wallBallLadderAddsUpToRaceVolume() {
        val template = TrainingSessions.template(TrainingSessionKind.WallBallLadder, HyroxDivision.WomenOpenSingle, "x")!!
        val reps = template.segments.map { (it.stationTarget as StationTarget.Reps).count }
        assertEquals(5, reps.size)
        assertEquals(75, reps.sum())
        assertEquals(reps.sortedDescending(), reps)
    }

    @Test
    fun sessionShapes() {
        val men = HyroxDivision.MenOpenSingle
        val half = TrainingSessions.template(TrainingSessionKind.HalfSimulation, men, "x")!!
        assertEquals(4, half.stationCount)
        assertEquals(4000.0, half.totalRunDistanceMeters, 0.0)
        assertEquals(15, half.segments.size) // 4 × (런 + 록스 + 스테이션) + 사이 록스 3

        val drill = TrainingSessions.template(TrainingSessionKind.RoxZoneDrill, men, "x")!!
        assertEquals(1600.0, drill.totalRunDistanceMeters, 0.0)
        assertEquals(StationTarget.Distance(250), drill.segments.first { it.stationKind == StationKind.SkiErg }.stationTarget)

        val intervals = TrainingSessions.template(TrainingSessionKind.StationIntervals, men, "x")!!
        assertEquals(9, intervals.segments.size)
        assertFalse(intervals.usesRoxZone)
        assertEquals(StationTarget.Reps(50), intervals.segments.first().stationTarget)
    }
}
