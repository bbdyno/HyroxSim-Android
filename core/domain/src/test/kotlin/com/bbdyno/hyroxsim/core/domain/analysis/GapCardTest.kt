package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GapCardTest {

    private val stub = StubGapReferenceProvider(percentile = 20.0)

    /** 공식 코스 기록. 구간 목표가 있으면 그 합을 목표로 잡는다. */
    private fun workout(
        runSeconds: Double = 320.0,
        roxSeconds: Double = 40.0,
        stationSeconds: Double = 240.0,
        stationOverrides: Map<StationKind, Double> = emptyMap(),
        goalSecondsPerSegment: Double? = 200.0,
    ) = standardCourse(
        runSeconds = runSeconds,
        roxSeconds = roxSeconds,
        stationSeconds = stationSeconds,
        stationOverrides = stationOverrides,
        goalSecondsPerSegment = goalSecondsPerSegment,
    )

    @Test
    fun cardIsHiddenForCustomCourse() {
        val card = GapCardBuilder.build(customCourse(goalSecondsPerSegment = 280.0), referenceProvider = stub)
        assertEquals(GapCard.Status.UnsupportedCourse, card.status)
        assertFalse(card.isVisible)
        assertTrue(card.highlights.isEmpty())
    }

    @Test
    fun cardAsksForAGoalWhenTheWorkoutHasNone() {
        val card = GapCardBuilder.build(workout(goalSecondsPerSegment = null), referenceProvider = stub)
        assertEquals(GapCard.Status.NoGoal, card.status)
        assertTrue(card.isVisible)
        assertTrue(card.rows.isEmpty())
        assertNull(card.targetTotalSeconds)
    }

    @Test
    fun cardIsHiddenWhenTheGoalSitsOutsideTheReferenceData() {
        val card = GapCardBuilder.build(
            workout(),
            referenceProvider = StubGapReferenceProvider(isExtrapolated = true),
        )
        assertEquals(GapCard.Status.NoReference, card.status)
        assertTrue(card.isVisible)
        assertTrue(card.rows.isEmpty())
    }

    @Test
    fun missingReferenceDataReadsAsNoReference() {
        assertEquals(GapCard.Status.NoReference, GapCardBuilder.build(workout(), referenceProvider = null).status)
        assertEquals(
            GapCard.Status.NoReference,
            GapCardBuilder.build(workout(), referenceProvider = StubGapReferenceProvider(hasData = false)).status,
        )
    }

    @Test
    fun cardShowsTopThreeGaps() {
        // 러닝 +160 · 록스존 +150 · 월볼 +180 · 로잉 +60 = 되찾을 수 있는 시간 550초
        val card = GapCardBuilder.build(
            workout(stationOverrides = mapOf(StationKind.WallBalls to 420.0, StationKind.Rowing to 300.0)),
            referenceProvider = stub,
        )

        assertEquals(GapCard.Status.Gaps, card.status)
        assertEquals(3, card.rows.size)
        // 월볼(+180) → 러닝(+160) → 록스존(+150) 순.
        assertEquals(
            listOf(GapItemKind.Station(StationKind.WallBalls), GapItemKind.Run, GapItemKind.RoxZone),
            card.rows.map { it.kind },
        )
        assertEquals(listOf("gap-station-wallBalls", "gap-run", "gap-rox"), card.rows.map { it.id })
        assertEquals("−3:00", card.rows[0].deltaText)
        assertEquals(180.0, card.rows[0].deltaSeconds, 0.001)
        assertEquals(1.0, card.rows[0].barRatio, 0.0001)
        assertEquals(160.0 / 180.0, card.rows[1].barRatio, 0.0001)
        assertEquals(33, card.rows[0].sharePercent)
        // 네 번째 구간(로잉 +60)은 접혀서 한 줄로만 남는다.
        val remainder = card.remainder!!
        assertEquals(1, remainder.count)
        assertEquals(60.0, remainder.seconds, 0.001)
        assertEquals("−1:00", remainder.text)
        // 총 회수 가능 시간 9:10
        assertEquals(550.0, card.headlineSeconds!!, 0.001)
        assertEquals("9:10", card.headlineText)
        // 목표 줄: 기준 완주 시간과 퍼센타일.
        assertEquals(8 * 300.0 + 15 * 30.0 + 8 * 240.0, card.targetTotalSeconds!!, 0.001)
        assertEquals(20.0, card.targetPercentile!!, 0.001)
        assertEquals(card.rows, card.highlights)
    }

    @Test
    fun noRemainderWhenThreeOrFewerSplitsAreBehind() {
        val card = GapCardBuilder.build(
            workout(runSeconds = 300.0, roxSeconds = 30.0, stationOverrides = mapOf(StationKind.Rowing to 300.0)),
            referenceProvider = stub,
        )
        assertEquals(GapCard.Status.Gaps, card.status)
        assertEquals(1, card.rows.size)
        assertEquals(100, card.rows[0].sharePercent)
        assertNull(card.remainder)
        assertEquals("1:00", card.headlineText)
    }

    @Test
    fun cardReportsGoalAlreadyMet() {
        val card = GapCardBuilder.build(
            workout(runSeconds = 280.0, roxSeconds = 25.0, stationSeconds = 220.0),
            referenceProvider = stub,
        )

        assertEquals(GapCard.Status.GoalMet, card.status)
        assertTrue(card.rows.isEmpty())
        assertTrue(card.highlights.isEmpty())
        // 러닝 −160 · 록스존 −75 · 스테이션 −160 = 395초 앞섰다.
        assertEquals(395.0, card.headlineSeconds!!, 0.001)
        assertEquals("6:35", card.headlineText)
        assertEquals(4_770.0, card.targetTotalSeconds!!, 0.001)
    }

    @Test
    fun goalMetOverallHidesTheSlowSplit() {
        // 전체로는 목표보다 빠르지만 월볼만 느렸다 — 카드는 달성으로 본다.
        val card = GapCardBuilder.build(
            workout(
                runSeconds = 280.0, roxSeconds = 25.0, stationSeconds = 220.0,
                stationOverrides = mapOf(StationKind.WallBalls to 260.0),
            ),
            referenceProvider = stub,
        )
        assertEquals(GapCard.Status.GoalMet, card.status)
        assertTrue(card.rows.isEmpty())
    }

    @Test
    fun targetComesFromSegmentGoalsUnlessGivenExplicitly() {
        val withGoals = workout()
        assertEquals(GapTarget.FinishTime(31 * 200.0), GapCardBuilder.resolveTarget(withGoals))
        assertEquals(GapTarget.Percentile(10.0), GapCardBuilder.resolveTarget(withGoals, GapTarget.Percentile(10.0)))
        assertNull(GapCardBuilder.resolveTarget(workout(goalSecondsPerSegment = null)))

        // 구간 목표가 없어도 밖에서 목표를 주면 분석한다.
        val card = GapCardBuilder.build(
            workout(goalSecondsPerSegment = null),
            explicitTarget = GapTarget.FinishTime(5_400.0),
            referenceProvider = stub,
        )
        assertEquals(GapCard.Status.Gaps, card.status)
    }

    @Test
    fun raceTargetNeedsAGoalAndTheSameDivision() {
        val workout = workout()
        val men = HyroxDivision.MenOpenSingle
        assertEquals(GapTarget.FinishTime(5_400.0), GapCardBuilder.raceTarget(5_400, men, workout))
        assertNull(GapCardBuilder.raceTarget(null, men, workout))
        assertNull(GapCardBuilder.raceTarget(0, men, workout))
        assertNull(GapCardBuilder.raceTarget(5_400, HyroxDivision.WomenProSingle, workout))
        assertNull(GapCardBuilder.raceTarget(5_400, null, workout))
    }

    @Test
    fun reclaimTimeTextIsMinutesAndSeconds() {
        assertEquals("−1:36", GapCardBuilder.reclaimTimeText(96.0))
        assertEquals("−1:36", GapCardBuilder.reclaimTimeText(-96.4))
        assertEquals("0:05", GapCardBuilder.reclaimTimeText(4.6, signed = false))
        // 한 시간을 넘어도 분으로 적는다.
        assertEquals("75:00", GapCardBuilder.reclaimTimeText(4_500.0, signed = false))
        assertEquals("0:00", GapCardBuilder.reclaimTimeText(Double.NaN, signed = false))
        assertEquals("0:00", GapCardBuilder.reclaimTimeText(Double.POSITIVE_INFINITY, signed = false))
        // 터무니없이 큰 값은 99시간 59분 59초에서 멈춘다.
        assertEquals("5999:59", GapCardBuilder.reclaimTimeText(1e9, signed = false))
    }
}
