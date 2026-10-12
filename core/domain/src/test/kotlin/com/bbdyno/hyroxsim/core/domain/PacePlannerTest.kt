package com.bbdyno.hyroxsim.core.domain

import com.bbdyno.hyroxsim.core.domain.pace.standardStationDataKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import kotlin.math.abs
import org.junit.Before
import org.junit.Test

/**
 * Mirrors iOS `PacePlannerTests.swift` — same bundled JSON, same assertions,
 * guarantees cross-platform parity.
 */
class PacePlannerDataTest {

    private lateinit var planner: PacePlanner

    @Before
    fun setUp() {
        planner = PacePlanner.loadBundled()
    }

    @Test
    fun loadData() {
        assertEquals(3, planner.data.schemaVersion)
        assertEquals(5, planner.data.bucketSizeMin)
    }

    @Test
    fun allDivisionsPresent() {
        for (division in HyroxDivision.entries) {
            assertNotNull(
                "${division.raw} missing",
                planner.data.divisions[division.raw],
            )
        }
    }

    @Test
    fun bucketsAreSorted() {
        for ((key, div) in planner.data.divisions) {
            for (i in 0 until div.buckets.size - 1) {
                assertTrue(
                    "$key buckets not sorted",
                    div.buckets[i].loMin < div.buckets[i + 1].loMin,
                )
            }
        }
    }

    @Test
    fun bucketsHaveValidPctRange() {
        for ((key, div) in planner.data.divisions) {
            for (b in div.buckets) {
                assertTrue("$key pct_range inverted", b.pctRange[0] <= b.pctRange[1])
                assertTrue("$key negative pct", b.pctRange[0] >= 0)
                assertTrue("$key pct > 100", b.pctRange[1] <= 100.1)
            }
        }
    }

    @Test
    fun runRatioTable() {
        assertEquals(6, planner.data.runRatioTable.size)
        for (row in planner.data.runRatioTable) {
            assertEquals(8, row.r.size)
            assertEquals(1.0, row.r[0], 0.0)
            assertEquals(1.0, row.r[1], 0.0)
            for (i in 2..7) {
                assertTrue("ratio r[$i] < 1.0", row.r[i] >= 1.0)
            }
        }
    }

    // MARK: - Data invariants
    //
    // 선수가 적은 버킷은 원래 흔들린다 (가장 느린 쪽은 몇 명뿐이다). 그래서 통계적으로 촘촘한
    // 부분만 본다. 250 은 실린 데이터가 깨끗한 가장 낮은 기준이다.

    private fun denseBuckets(divisionKey: String): List<TimeBucket> =
        planner.data.divisions[divisionKey]?.buckets.orEmpty().filter { it.count >= 250 }

    /** 더 느린 완주자의 썰매 기록이 더 빠를 수는 없다. */
    @Test
    fun sledTimesIncreaseMonotonicallyInDenseBuckets() {
        for (divisionKey in listOf("menOpenSingle", "womenOpenSingle")) {
            val buckets = denseBuckets(divisionKey)
            assertTrue("$divisionKey has too few dense buckets to check", buckets.size > 10)
            for (station in listOf("sledPush", "sledPull")) {
                val values = buckets.mapNotNull { it.stations[station] }
                assertEquals("$divisionKey.$station missing values", buckets.size, values.size)
                for (i in 0 until values.size - 1) {
                    assertTrue(
                        "$divisionKey.$station drops from ${values[i]}s to ${values[i + 1]}s " +
                            "between the ${buckets[i].loMin}- and ${buckets[i + 1].loMin}-minute buckets",
                        values[i] <= values[i + 1],
                    )
                }
            }
        }
    }

    /** 오픈은 프로보다 가벼운 썰매를 민다. 같은 목표 시간이면 오픈의 썰매 기록이 더 느릴 수 없다. */
    @Test
    fun openSledTimesAreNotSlowerThanProAtTheSameGoal() {
        val open = denseBuckets("menOpenSingle").associateBy { it.loMin }
        val pro = denseBuckets("menProSingle").associateBy { it.loMin }
        val shared = open.keys.intersect(pro.keys).sorted()
        assertTrue(shared.size > 10)
        for (loMin in shared) {
            for (station in listOf("sledPush", "sledPull")) {
                val openValue = open.getValue(loMin).stations.getValue(station)
                val proValue = pro.getValue(loMin).stations.getValue(station)
                assertTrue(
                    "menOpenSingle.$station (${openValue}s) is slower than menProSingle (${proValue}s) at $loMin min",
                    openValue <= proValue,
                )
            }
        }
    }
}

class PacePlannerLogicTest {

    private lateinit var planner: PacePlanner

    @Before
    fun setUp() {
        planner = PacePlanner.loadBundled()
    }

    // MARK: - Interpolation

    @Test
    fun interpolateMenOpenMiddle() {
        val r = planner.interpolate(87.0, HyroxDivision.MenOpenSingle)
        assertNotNull(r)
        assertTrue("pct > 30", r!!.percentile > 30)
        assertTrue("pct < 70", r.percentile < 70)
        assertEquals(8, r.stations.size)
    }

    @Test
    fun interpolateFastTime() {
        val r = planner.interpolate(58.0, HyroxDivision.MenOpenSingle)
        assertNotNull(r)
        assertTrue("pct < 2", r!!.percentile < 2)
    }

    // MARK: - Run Distribution

    @Test
    fun equalModeGivesEqualRuns() {
        val r1 = planner.runTime(0, 300, 5000, PacePlanner.RunMode.Equal)
        val r8 = planner.runTime(7, 300, 5000, PacePlanner.RunMode.Equal)
        assertEquals(r1, r8)
    }

    @Test
    fun adaptiveModeGivesProgressiveRuns() {
        val r1 = planner.runTime(0, 300, 5000, PacePlanner.RunMode.Adaptive)
        val r8 = planner.runTime(7, 300, 5000, PacePlanner.RunMode.Adaptive)
        assertTrue("run1 ($r1) > run8 ($r8)", r1 <= r8)
    }

    @Test
    fun runRatiosRun1EqualsRun2() {
        val ratios = planner.interpolatedRunRatios(5000)
        assertEquals(ratios[0], ratios[1], 0.001)
    }

    // MARK: - Full Plan

    @Test
    fun computePlanMenOpen() {
        val p = planner.computePlan(5040, HyroxDivision.MenOpenSingle, PacePlanner.RunMode.Adaptive)
        assertNotNull(p)
        p!!
        assertEquals(8, p.runTimes.size)
        assertEquals(8, p.stationTimes.size)
        assertEquals(5040, p.computedTotal)
        assertTrue("percentile in range", p.percentile > 0 && p.percentile < 100)
    }

    @Test
    fun computePlanEqualMode() {
        val p = planner.computePlan(5040, HyroxDivision.MenOpenSingle, PacePlanner.RunMode.Equal)
        assertNotNull(p)
        p!!
        assertEquals(5040, p.computedTotal)
        assertEquals(PacePlanner.RunMode.Equal, p.mode)
    }

    @Test
    fun allDivisionsPlannable() {
        for (division in HyroxDivision.entries) {
            assertNotNull(
                division.raw,
                planner.computePlan(5000, division),
            )
        }
    }

    @Test
    fun shorterGoalGivesBetterPercentile() {
        val fast = planner.computePlan(4200, HyroxDivision.MenOpenSingle)!!
        val slow = planner.computePlan(6000, HyroxDivision.MenOpenSingle)!!
        assertTrue("fast (${fast.percentile}) < slow (${slow.percentile})", fast.percentile < slow.percentile)
    }

    // MARK: - Tier

    @Test
    fun tierLabelsBoundary() {
        assertEquals("APEX", PacePlanner.tier(1.0))
        assertEquals("PRO", PacePlanner.tier(3.0))
        assertEquals("EXPERT", PacePlanner.tier(5.0))
        assertEquals("STRONG", PacePlanner.tier(10.0))
        assertEquals("SOLID", PacePlanner.tier(25.0))
        assertEquals("STEADY", PacePlanner.tier(50.0))
        assertEquals("RISING", PacePlanner.tier(75.0))
        assertEquals("STARTER", PacePlanner.tier(75.01))
    }
}

// MARK: - Data Coverage Guardrails
//
// 버킷 표 밖에서는 보간이 멈추고 끝 버킷을 그대로 돌려준다: 스테이션 스플릿이 얼고 남은 차이가
// 전부 러닝으로 간다. 계획은 여전히 나오지만(고정은 의도된 것이다) 이제 그 사실을 알린다.

class PacePlannerRangeTest {

    private val planner = PacePlanner.loadBundled()

    @Test
    fun goalRangeMatchesOuterBucketEdges() {
        for (division in HyroxDivision.entries) {
            val buckets = planner.data.divisions.getValue(division.raw).buckets
            val range = planner.goalRange(division)!!
            assertEquals(division.raw, buckets.first().loMin * 60, range.minTotalS)
            assertEquals(division.raw, buckets.last().hiMin * 60, range.maxTotalS)
            assertTrue(division.raw, range.minTotalS < range.maxTotalS)
        }
    }

    @Test
    fun goalFasterThanTheDataIsFlaggedAndNotApplicable() {
        for (division in HyroxDivision.entries) {
            val range = planner.goalRange(division)!!
            val plan = planner.computePlan(range.minTotalS - 60, division)
            assertEquals(division.raw, RangeStatus.FasterThanData, plan?.rangeStatus)
            assertEquals(division.raw, false, plan?.isApplicable)
        }
    }

    @Test
    fun goalSlowerThanTheDataIsFlaggedAndNotApplicable() {
        for (division in HyroxDivision.entries) {
            val range = planner.goalRange(division)!!
            val plan = planner.computePlan(range.maxTotalS + 60, division)
            assertEquals(division.raw, RangeStatus.SlowerThanData, plan?.rangeStatus)
            assertEquals(division.raw, false, plan?.isApplicable)
        }
    }

    @Test
    fun goalOnTheEdgeOfTheDataIsInRange() {
        for (division in HyroxDivision.entries) {
            val range = planner.goalRange(division)!!
            assertEquals(division.raw, RangeStatus.InRange, planner.computePlan(range.minTotalS, division)?.rangeStatus)
            assertEquals(division.raw, RangeStatus.InRange, planner.computePlan(range.maxTotalS, division)?.rangeStatus)
        }
    }

    @Test
    fun goalInsideTheDataIsApplicable() {
        val plan = planner.computePlan(5040, HyroxDivision.MenOpenSingle)
        assertEquals(RangeStatus.InRange, plan?.rangeStatus)
        assertEquals(5040, plan?.computedTotal)
        assertEquals(true, plan?.isApplicable)
    }

    @Test
    fun zeroGoalIsNeverApplicable() {
        val plan = planner.computePlan(0, HyroxDivision.MenOpenSingle)
        assertEquals(RangeStatus.FasterThanData, plan?.rangeStatus)
        assertEquals(false, plan?.isApplicable)
    }

    // MARK: - Median default

    @Test
    fun medianGoalLandsOnThe50thPercentile() {
        for (division in HyroxDivision.entries) {
            val median = planner.medianGoalSeconds(division)!!
            val bucket = planner.interpolate(median / 60.0, division)!!
            // 1/10 퍼센트로 반올림된 버킷 경계 + 초 단위 반올림만큼의 오차만 허용.
            assertEquals(division.raw, 50.0, bucket.percentile, 1.0)
        }
    }

    @Test
    fun medianGoalIsInsideTheDataRange() {
        for (division in HyroxDivision.entries) {
            val median = planner.medianGoalSeconds(division)!!
            val range = planner.goalRange(division)!!
            assertEquals(division.raw, RangeStatus.InRange, range.status(median))
        }
    }

    /** 프리셋 기본 목표(≈1:27:30)에서 디비전과 무관하게 늘 출발하던 게 원래 문제였다. */
    @Test
    fun medianGoalIsFasterThanThePresetDefaultForMenProDouble() {
        val presetDefaultTotal = WorkoutTemplate.hyroxPreset(HyroxDivision.MenProDouble).estimatedDurationSeconds.toInt()
        val median = planner.medianGoalSeconds(HyroxDivision.MenProDouble)!!
        assertTrue("$median < $presetDefaultTotal", median < presetDefaultTotal)
    }

    /** 디비전과 무관한 하나의 고정 시작값으로 되돌아가면 잡는다. */
    @Test
    fun medianGoalVariesByDivision() {
        val medians = HyroxDivision.entries.mapNotNull { planner.medianGoalSeconds(it) }.toSet()
        assertEquals(HyroxDivision.entries.size, medians.size)
        assertTrue(
            planner.medianGoalSeconds(HyroxDivision.WomenOpenSingle)!! >
                planner.medianGoalSeconds(HyroxDivision.MenProDouble)!!,
        )
    }
}

// MARK: - Bucket Decoding

class PacePlannerDecodingTest {

    @Test
    fun decodingFailsWhenAStationKeyIsMissing() {
        for (missingKey in standardStationDataKeys) {
            val stations = PlannerFixture.standardStations - missingKey
            val text = PlannerFixture.dataJson(listOf(PlannerFixture.bucketJson(stations = stations)))
            assertThrows("decoding should fail without '$missingKey'", IllegalArgumentException::class.java) {
                PacePlannerData.decode(text)
            }
        }
    }

    @Test
    fun decodingDropsNonStandardStations() {
        val stations = PlannerFixture.standardStations + ("assaultBike" to 999)
        val text = PlannerFixture.dataJson(listOf(PlannerFixture.bucketJson(stations = stations)))
        val bucket = PacePlannerData.decode(text).divisions.getValue(HyroxDivision.MenOpenSingle.raw).buckets.first()
        assertEquals(standardStationDataKeys.size, bucket.stations.size)
        assertNull(bucket.stations["assaultBike"])
    }

    @Test
    fun decodingFailsWhenARunRatioRowIsShort() {
        val text = PlannerFixture.dataJson(
            buckets = listOf(PlannerFixture.bucketJson()),
            runRatioRow = """{"t": 3600, "r": [1, 1, 1]}""",
        )
        assertThrows(IllegalArgumentException::class.java) { PacePlannerData.decode(text) }
    }

    /** 두 버킷 사이에서 50퍼센타일을 정확히 보간하는지 — 실제 데이터와 무관하게 고정된 답. */
    @Test
    fun medianInterpolatesBetweenBuckets() {
        val text = PlannerFixture.dataJson(
            listOf(
                PlannerFixture.bucketJson(loMin = 80, hiMin = 90, pctLo = 20.0, pctHi = 30.0),
                PlannerFixture.bucketJson(loMin = 90, hiMin = 100, pctLo = 70.0, pctHi = 80.0),
            ),
        )
        val planner = PacePlanner(PacePlannerData.decode(text))
        // 25퍼센타일(85분)과 75퍼센타일(95분) 사이의 정확히 절반 = 90분.
        assertEquals(90 * 60, planner.medianGoalSeconds(HyroxDivision.MenOpenSingle))
    }
}

private object PlannerFixture {

    val standardStations: Map<String, Int> = mapOf(
        "skiErg" to 260, "sledPush" to 170, "sledPull" to 220, "burpeeBroadJumps" to 260,
        "rowing" to 270, "farmersCarry" to 130, "sandbagLunges" to 240, "wallBalls" to 400,
    )

    fun bucketJson(
        loMin: Int = 80,
        hiMin: Int = 85,
        pctLo: Double = 40.0,
        pctHi: Double = 50.0,
        stations: Map<String, Int> = standardStations,
    ): String {
        val pairs = stations.toSortedMap().entries.joinToString(", ") { "\"${it.key}\": ${it.value}" }
        return """
        {
          "lo_min": $loMin, "hi_min": $hiMin, "count": 500,
          "pct_range": [$pctLo, $pctHi],
          "avg_overall": ${(loMin + hiMin) * 30},
          "avg_run": 2400, "avg_rox": 400, "avg_run_rox": 2800,
          "avg_pace_8_7": 276,
          "avg_station_total": ${stations.values.sum()},
          "stations": {$pairs}
        }
        """
    }

    fun dataJson(
        buckets: List<String>,
        division: HyroxDivision = HyroxDivision.MenOpenSingle,
        runRatioRow: String = """{"t": 3600, "r": [1, 1, 1, 1, 1, 1, 1, 1]}""",
    ): String = """
        {
          "schema_version": 3,
          "updated_at": "2026-09-18",
          "bucket_size_min": 5,
          "run_ratio_table": [$runRatioRow],
          "divisions": {
            "${division.raw}": {
              "total_athletes": 1000,
              "buckets": [${buckets.joinToString(",")}]
            }
          }
        }
    """
}

// MARK: - Standard Course Detection
//
// 페이스 데이터는 1km 런 8개 + 공식 스테이션 8개 경기에서만 뽑은 것이다. 프리셋을 복제해 구조를
// 바꾼 템플릿은 division 을 그대로 물고 다니므로, 구조 자체를 확인하지 않으면 8×8 기준 플랜이
// 엉뚱한 코스에 적용된다.

class StandardHyroxCourseTest {

    private val preset = WorkoutTemplate.hyroxPreset(HyroxDivision.MenProSingle)

    @Test
    fun presetWithRoxZonesIsStandard() {
        for (division in HyroxDivision.entries) {
            val template = WorkoutTemplate.hyroxPreset(division)
            assertEquals(division.raw, 31, template.segments.size)
            assertTrue(division.raw, template.isStandardHyroxCourse)
        }
    }

    @Test
    fun presetWithoutRoxZonesIsStandard() {
        val template = preset.copy(
            segments = WorkoutTemplate.materialize(preset.logicalSegments, usesRoxZone = false),
            usesRoxZone = false,
        )
        assertEquals(16, template.segments.size)
        assertTrue(template.isStandardHyroxCourse)
    }

    @Test
    fun copyOfAPresetIsStandardEvenWhenNotBuiltIn() {
        val copy = WorkoutTemplate(
            name = "My Pro copy",
            division = HyroxDivision.MenProSingle,
            segments = preset.segments,
            usesRoxZone = true,
            isBuiltIn = false,
        )
        assertTrue(copy.isStandardHyroxCourse)
    }

    @Test
    fun halfCourseIsRejected() {
        val half = preset.copy(
            segments = WorkoutTemplate.materialize(preset.logicalSegments.take(8), usesRoxZone = true),
        )
        assertNotEquals(31, half.segments.size)
        assertFalse(half.isStandardHyroxCourse)
    }

    @Test
    fun twoKilometreRunsAreRejected() {
        val template = preset.copy(
            segments = preset.segments.map { if (it.type == SegmentType.Run) it.copy(distanceMeters = 2000.0) else it },
        )
        assertEquals(31, template.segments.size)
        assertFalse(template.isStandardHyroxCourse)
    }

    @Test
    fun customStationIsRejected() {
        val template = preset.copy(
            segments = preset.segments.map {
                if (it.stationKind == StationKind.WallBalls) it.copy(stationKind = StationKind.Custom) else it
            },
        )
        assertFalse(template.isStandardHyroxCourse)
    }

    @Test
    fun reorderedStationsAreRejected() {
        val segments = preset.segments.toMutableList()
        val first = segments.indexOfFirst { it.type == SegmentType.Station }
        val last = segments.indexOfLast { it.type == SegmentType.Station }
        segments[first] = segments[last].also { segments[last] = segments[first] }
        assertFalse(preset.copy(segments = segments).isStandardHyroxCourse)
    }

    @Test
    fun extraRoxZoneIsRejected() {
        val template = preset.copy(segments = preset.segments + WorkoutSegment.roxZone())
        assertEquals(32, template.segments.size)
        assertFalse(template.isStandardHyroxCourse)
    }
}

// MARK: - Race-Shaped Distribution
//
// 1. 블록 목표 = Run i + "그 블록이 실제로 지나는 록스존". 첫 블록은 1개, 나머지는 2개다
//    (8 × (입장 + 퇴장) − 월볼 뒤에 없는 퇴장 = 15).
// 2. Run 1 은 그 플랜의 평균 러닝보다 3% 넘게 앞서지 못한다. 번들 비율표는 Run 1 = Run 2 = 1.0
//    이라, 목표가 느릴수록 첫 런이 평균보다 더 빨라졌다 (2:15:00 목표에서 −52초).

class PacePlannerDistributionTest {

    private val planner = PacePlanner.loadBundled()

    // MARK: - 합계 불변식

    /** 구간 목표의 합은 사용자가 정한 목표 시간과 정확히 같아야 한다. */
    @Test
    fun blocksAndStationsAlwaysAddUpToTheGoal() {
        for (division in HyroxDivision.entries) {
            val range = planner.goalRange(division)!!
            for (goal in range.minTotalS..range.maxTotalS step 137) {
                for (mode in listOf(PacePlanner.RunMode.Adaptive, PacePlanner.RunMode.Equal)) {
                    val label = "${division.raw} @ ${goal}s ($mode)"
                    val plan = planner.computePlan(goal, division, mode)
                    assertNotNull(label, plan)
                    plan!!
                    assertEquals(label, goal, plan.runTotal + plan.stationTotal)
                    assertEquals(label, goal, plan.computedTotal)
                    assertEquals(PacePlanner.RUN_COUNT, plan.runTimes.size)
                    assertTrue("$label produced a non-positive block", plan.runTimes.all { it > 0 })
                }
            }
        }
    }

    // MARK: - 블록별 록스존

    @Test
    fun roxZoneCountsCoverTheCourseExactly() {
        assertEquals(PacePlanner.RUN_COUNT, PacePlanner.BLOCK_ROX_ZONE_COUNTS.size)
        assertEquals(PacePlanner.ROX_ZONE_COUNT, PacePlanner.BLOCK_ROX_ZONE_COUNTS.sum())
        assertEquals(1, PacePlanner.BLOCK_ROX_ZONE_COUNTS.first())
        assertTrue(PacePlanner.BLOCK_ROX_ZONE_COUNTS.drop(1).all { it == 2 })
        // 공식 코스의 구간 수와 맞는지: 8 러닝 + 8 스테이션 + 15 록스존 = 31.
        assertEquals(STANDARD_SEGMENT_COUNT_WITH_ROX, PacePlanner.RUN_COUNT * 2 + PacePlanner.ROX_ZONE_COUNT)
    }

    /** 균등 모드에서는 러닝 몫이 8등분이므로 블록 간 차이는 순수하게 록스존 개수 차이다. */
    @Test
    fun firstBlockCarriesOneRoxZoneInsteadOfTwo() {
        val plan = planner.computePlan(5400, HyroxDivision.MenOpenSingle, PacePlanner.RunMode.Equal)!!
        // 2번째 블록부터는 전부 같은 목표(반올림 1초 이내).
        for (index in 2 until PacePlanner.RUN_COUNT) {
            assertTrue("block ${index + 1} should match block 2", abs(plan.runTimes[index] - plan.runTimes[1]) <= 1)
        }
        val oneZone = plan.runTotal.toDouble() * plan.roxFraction / PacePlanner.ROX_ZONE_COUNT
        assertEquals(
            "the first block should be short by exactly one ROX Zone",
            oneZone,
            (plan.runTimes[1] - plan.runTimes[0]).toDouble(),
            1.5,
        )
        assertTrue("the fixture should have a ROX Zone worth measuring", oneZone > 20)
    }

    /** 예전 분배(러닝 비례)라면 첫 블록이 록스존을 1.6개어치 받았다. */
    @Test
    fun firstBlockNoLongerGetsARunProportionalShareOfRoxZones() {
        val plan = planner.computePlan(5400, HyroxDivision.MenOpenSingle)!!
        val roxPool = plan.runTotal.toDouble() * plan.roxFraction
        val proportionalShare = roxPool / PacePlanner.RUN_COUNT
        val actualShare = roxPool / PacePlanner.ROX_ZONE_COUNT
        assertTrue(actualShare < proportionalShare)
        assertTrue(proportionalShare - actualShare > 10)
    }

    // MARK: - 보수적인 첫 런

    @Test
    fun firstRunKeepsAtMostTheAllowedLeadOverTheAverageRun() {
        for (goal in listOf(4200, 5400, 6600, 8100)) {
            val bucket = planner.interpolate(goal / 60.0, HyroxDivision.MenOpenSingle)!!
            val shaped = planner.pacingRunRatios(goal, PacePlanner.fadeScale(bucket))
            val mean = shaped.sum() / shaped.size
            assertEquals("goal ${goal}s", 1 - PacePlanner.MAXIMUM_OPENER_LEAD, shaped[0] / mean, 0.001)
        }
    }

    /** 예전 비율표보다 첫 런이 덜 앞서야 한다 — 특히 목표가 느릴수록 차이가 크다. */
    @Test
    fun firstRunIsMoreConservativeThanTheRawRatioTable() {
        for (goal in listOf(4200, 5400, 6600, 8100)) {
            val bucket = planner.interpolate(goal / 60.0, HyroxDivision.MenOpenSingle)!!
            val raw = planner.interpolatedRunRatios(goal)
            val shaped = planner.pacingRunRatios(goal, PacePlanner.fadeScale(bucket))
            val rawLead = raw[0] / (raw.sum() / raw.size)
            val shapedLead = shaped[0] / (shaped.sum() / shaped.size)
            assertTrue("goal ${goal}s: the opener got no slower", rawLead < shapedLead)
            assertTrue("goal ${goal}s", rawLead < 1 - PacePlanner.MAXIMUM_OPENER_LEAD)
        }
    }

    /** 목표가 느릴수록 예전 표의 과속 지시가 컸다는 사실 자체를 붙잡아 둔다. */
    @Test
    fun theRawTableOverSpedTheOpenerMostForSlowGoals() {
        val fast = planner.interpolatedRunRatios(3600)
        val slow = planner.interpolatedRunRatios(8100)
        val fastLead = 1 - fast[0] / (fast.sum() / fast.size)
        val slowLead = 1 - slow[0] / (slow.sum() / slow.size)
        assertTrue(slowLead > fastLead)
        assertTrue("2:15 목표에서 첫 런이 평균보다 10% 넘게 빨랐다", slowLead > 0.10)
    }

    @Test
    fun equalModeKeepsEveryRunEqualDespiteTheOpenerCap() {
        val ratios = planner.pacingRunRatios(5400, 1.0, PacePlanner.RunMode.Equal)
        assertEquals(PacePlanner.RUN_COUNT, ratios.size)
        for (ratio in ratios) assertEquals(1.0, ratio, 0.0001)
    }

    // MARK: - 더블스 계수

    @Test
    fun doublesAndMixedGetAFlatterFadeThanSingles() {
        val singles = listOf(
            HyroxDivision.MenOpenSingle, HyroxDivision.WomenOpenSingle,
            HyroxDivision.MenProSingle, HyroxDivision.WomenProSingle,
        )
        val doubles = listOf(
            HyroxDivision.MenOpenDouble, HyroxDivision.WomenOpenDouble, HyroxDivision.MenProDouble,
            HyroxDivision.WomenProDouble, HyroxDivision.MixedDouble,
        )
        for (goal in listOf(4200, 5400, 6600)) {
            val minutes = goal / 60.0
            val singleScales = singles.mapNotNull { planner.interpolate(minutes, it)?.let(PacePlanner::fadeScale) }
            val doubleScales = doubles.mapNotNull { planner.interpolate(minutes, it)?.let(PacePlanner::fadeScale) }
            assertEquals(singles.size, singleScales.size)
            assertEquals(doubles.size, doubleScales.size)
            assertTrue(
                "goal ${goal}s: doubles must fade less than every singles division",
                singleScales.min() > doubleScales.max(),
            )
            assertTrue(singleScales.max() <= PacePlanner.FADE_SCALE_RANGE.endInclusive)
            assertTrue(doubleScales.min() >= PacePlanner.FADE_SCALE_RANGE.start)
        }
    }

    /** 계수가 실제 플랜까지 내려가는지 — 더블스의 마지막 블록은 싱글보다 덜 늘어진다. */
    @Test
    fun doublesPlanHasALessSteepFadeThanSingles() {
        fun lastOverFirstRun(division: HyroxDivision): Double {
            val plan = planner.computePlan(5400, division)!!
            val bucket = planner.interpolate(90.0, division)!!
            val ratios = planner.pacingRunRatios(plan.goalTotalS, PacePlanner.fadeScale(bucket))
            return ratios[PacePlanner.RUN_COUNT - 1] / ratios[0]
        }
        assertTrue(lastOverFirstRun(HyroxDivision.MenOpenDouble) < lastOverFirstRun(HyroxDivision.MenOpenSingle))
    }

    @Test
    fun fadeScaleIsClampedForOddBuckets() {
        assertEquals(PacePlanner.FADE_SCALE_RANGE.endInclusive, PacePlanner.clampFadeScale(Double.NaN), 0.0)
        assertEquals(PacePlanner.FADE_SCALE_RANGE.endInclusive, PacePlanner.clampFadeScale(5.0), 0.0)
        assertEquals(PacePlanner.FADE_SCALE_RANGE.start, PacePlanner.clampFadeScale(0.0), 0.0)
    }

    // MARK: - 블록을 구간으로 되돌리기 (안드로이드 전용)

    /** 안드로이드는 구간마다 목표를 저장한다. 블록을 런/록스존으로 갈라도 합은 그대로여야 한다. */
    @Test
    fun blocksSplitBackIntoRunAndRoxZonesWithoutLosingASecond() {
        for (division in HyroxDivision.entries) {
            val plan = planner.computePlan(planner.medianGoalSeconds(division)!!, division)!!
            for (index in 0 until PacePlanner.RUN_COUNT) {
                val rox = plan.blockRoxSeconds(index)
                val run = plan.blockRunSeconds(index)
                assertEquals(division.raw, plan.runTimes[index], run + rox)
                assertTrue("${division.raw} block $index run $run", run > 0)
                assertTrue("${division.raw} block $index rox $rox", rox > 0)
            }
            // 첫 블록은 록스존이 하나라 나머지 블록의 절반(반올림 1초 이내)이다.
            assertTrue(abs(plan.blockRoxSeconds(1) - 2 * plan.blockRoxSeconds(0)) <= 1)
            val roxTotal = (0 until PacePlanner.RUN_COUNT).sumOf(plan::blockRoxSeconds)
            assertEquals(division.raw, plan.runTotal * plan.roxFraction, roxTotal.toDouble(), 4.0)
        }
    }

    @Test
    fun swiftRoundingIsHalfAwayFromZero() {
        assertEquals(3, PacePlanner.roundHalfAway(2.5))
        assertEquals(-3, PacePlanner.roundHalfAway(-2.5))
        assertEquals(-2, PacePlanner.roundHalfAway(-2.4))
        assertEquals(0, PacePlanner.roundHalfAway(0.49))
    }
}
