package com.bbdyno.hyroxsim.core.domain.race

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessDiagnoser
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessItem
import com.bbdyno.hyroxsim.core.domain.analysis.isStandardHyroxCourse
import com.bbdyno.hyroxsim.core.domain.analysis.totalActiveSeconds
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataLoader
import com.bbdyno.hyroxsim.core.domain.pace.dataKey
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 실제 결과 화면 두 장을 글자 인식한 결과를 그대로 옮겨 둔 자료로 검증한다.
 * iOS `RaceResultTextParserTests` 의 자료와 같다. (선수 이름 줄은 뺐다.)
 */
class RaceResultTextParserTest {

    private fun line(text: String, x: Double, y: Double, w: Double, h: Double) = RecognizedTextLine(text, x, y, w, h)

    /** 구간 표: Split | Time | Place. */
    private val splitTable: List<RecognizedTextLine> = listOf(
        line("Place", 0.849, 0.036, 0.118, 0.022),
        line("Split", 0.140, 0.036, 0.108, 0.025),
        line("Time", 0.613, 0.036, 0.108, 0.025),
        line("Running !", 0.145, 0.083, 0.194, 0.027),
        line("00:05:03", 0.608, 0.084, 0.188, 0.022),
        line("00:03:57", 0.607, 0.126, 0.183, 0.026),
        line("01", 0.043, 0.129, 0.048, 0.022),
        line("10", 0.844, 0.129, 0.054, 0.020),
        line("1000m SkiErg", 0.140, 0.129, 0.280, 0.025),
        line("Running 2", 0.145, 0.170, 0.205, 0.030),
        line("00:04:00", 0.607, 0.171, 0.188, 0.026),
        line("23", 0.844, 0.216, 0.065, 0.025),
        line("50m Sled Push", 0.145, 0.216, 0.306, 0.022),
        line("00:01:37", 0.608, 0.216, 0.172, 0.025),
        line("02", 0.032, 0.218, 0.065, 0.022),
        line("00:04:17", 0.607, 0.259, 0.174, 0.026),
        line("Running 3", 0.150, 0.260, 0.199, 0.024),
        line("00:02:35", 0.607, 0.304, 0.184, 0.027),
        line("8", 0.855, 0.305, 0.032, 0.020),
        line("50m Sled Pull", 0.145, 0.305, 0.280, 0.022),
        line("03", 0.032, 0.308, 0.065, 0.022),
        line("Running 4", 0.139, 0.349, 0.210, 0.030),
        line("00:04:05", 0.607, 0.350, 0.188, 0.026),
        line("80m Burpee Broad", 0.151, 0.395, 0.371, 0.022),
        line("7", 0.844, 0.395, 0.043, 0.025),
        line("00:02:33", 0.608, 0.395, 0.183, 0.022),
        line("04", 0.032, 0.398, 0.065, 0.022),
        line("Jump", 0.139, 0.428, 0.124, 0.024),
        line("Running 5", 0.139, 0.469, 0.211, 0.028),
        line("00:04:17", 0.607, 0.473, 0.172, 0.020),
        line("00:04:12", 0.608, 0.515, 0.172, 0.022),
        line("1000m Row", 0.145, 0.515, 0.231, 0.020),
        line("l6", 0.844, 0.518, 0.054, 0.020),
        line("05", 0.032, 0.518, 0.059, 0.022),
        line("Running 6", 0.144, 0.558, 0.206, 0.032),
        line("00:04:04", 0.607, 0.560, 0.188, 0.023),
        line("58", 0.849, 0.605, 0.059, 0.022),
        line("200m Farmers Carry", 0.145, 0.605, 0.414, 0.022),
        line("00:01:28", 0.608, 0.605, 0.172, 0.022),
        line("06", 0.032, 0.608, 0.065, 0.022),
        line("Running 7", 0.145, 0.649, 0.205, 0.027),
        line("00:03:54", 0.607, 0.649, 0.183, 0.023),
        line("00:02:41", 0.607, 0.695, 0.172, 0.025),
        line("100m Sandbag", 0.140, 0.695, 0.301, 0.025),
        line("07", 0.032, 0.697, 0.059, 0.020),
        line("Lunges", 0.150, 0.728, 0.146, 0.020),
        line("00:04:14", 0.607, 0.769, 0.173, 0.025),
        line("Running 8", 0.145, 0.770, 0.204, 0.025),
        line("Wall Balls", 0.145, 0.815, 0.199, 0.023),
        line("00:03:56", 0.613, 0.815, 0.183, 0.023),
        line("10", 0.844, 0.815, 0.054, 0.022),
        line("08", 0.032, 0.818, 0.065, 0.020),
        line("00:03:58", 0.607, 0.860, 0.188, 0.023),
        line("34", 0.849, 0.860, 0.059, 0.022),
        line("Roxzone Time", 0.151, 0.860, 0.274, 0.020),
        line("00:33:51", 0.613, 0.904, 0.172, 0.023),
        line("Run Total", 0.145, 0.904, 0.199, 0.020),
        line("83", 0.849, 0.905, 0.065, 0.022),
        line("Best Run Lap", 0.145, 0.948, 0.270, 0.028),
        line("00:03:54", 0.613, 0.949, 0.178, 0.023),
        line("83", 0.849, 0.950, 0.065, 0.022)
    )

    /** 공유 카드: 이름 아래 줄에 시간. */
    private val shareCard: List<RecognizedTextLine> = listOf(
        line("HYROX", 0.073, 0.072, 0.264, 0.042),
        line("ATHLETE RESULTS_", 0.540, 0.100, 0.319, 0.032),
        line("2025 ANAHEIM", 0.012, 0.128, 0.374, 0.037),
        line("1000M SKI-ERG", 0.546, 0.196, 0.215, 0.023),
        line("00:04:07", 0.546, 0.223, 0.184, 0.033),
        line("50M SLED PUSH", 0.540, 0.279, 0.239, 0.023),
        line("00:03:07", 0.546, 0.305, 0.185, 0.029),
        line("50M SLED PULL", 0.546, 0.361, 0.221, 0.023),
        line("00:04:10", 0.540, 0.384, 0.184, 0.037),
        line("80M BURPEE BROAD JUMP", 0.540, 0.438, 0.387, 0.023),
        line("00:03:20", 0.540, 0.466, 0.196, 0.037),
        line("1000M ROW", 0.546, 0.521, 0.166, 0.027),
        line("00:04:31", 0.540, 0.548, 0.184, 0.037),
        line("200M FARMERS CARRY", 0.546, 0.603, 0.325, 0.023),
        line("00:01:45", 0.540, 0.629, 0.185, 0.034),
        line("100M SANDBAG LUNGES", 0.546, 0.685, 0.344, 0.023),
        line("00:03:28", 0.539, 0.709, 0.198, 0.042),
        line("WALL BALLS", 0.546, 0.767, 0.184, 0.023),
        line("00:06:07", 0.539, 0.793, 0.191, 0.035),
        line("TOTAL TIME", 0.540, 0.849, 0.178, 0.023),
        line("01:03:29", 0.540, 0.872, 0.178, 0.037),
        line("TOTAL RUN-TIME", 0.546, 0.932, 0.245, 0.023),
        line("00:29:13", 0.540, 0.958, 0.178, 0.033)
    )

    private fun stations(vararg seconds: Int): Map<StationKind, Int> =
        StationKind.standardOrder.zip(seconds.toList()).toMap()

    // MARK: - 시간 읽기

    @Test
    fun timeParsing() {
        assertEquals(303, RaceResultTextParser.seconds("00:05:03"))
        assertEquals(3809, RaceResultTextParser.seconds("01:03:29"))
        assertEquals(303, RaceResultTextParser.seconds("5:03"))
        assertEquals("common OCR slips", 252, RaceResultTextParser.seconds("OO:O4:l2"))
        assertEquals(252, RaceResultTextParser.seconds("00: 04: 12"))
        assertNull(RaceResultTextParser.seconds("10"))
        assertNull(RaceResultTextParser.seconds("Running 2"))
        assertNull(RaceResultTextParser.seconds("00:75:00"))
        assertNull(RaceResultTextParser.seconds("00:00:00"))
        assertNull(RaceResultTextParser.seconds("1000m"))
    }

    // MARK: - 구간 표

    @Test
    fun splitTableReadsEveryStation() {
        val result = RaceResultTextParser.parse(splitTable)
        assertEquals(stations(237, 97, 155, 153, 252, 88, 161, 236), result.stationSeconds)
        assertTrue(result.missingStations.isEmpty())
    }

    /** 1번 랩은 "Running !" 로 잘못 읽혔다. 비어 있는 한 칸에 넣는다. */
    @Test
    fun splitTableReadsAllRunLaps_includingTheMisreadOne() {
        val result = RaceResultTextParser.parse(splitTable)
        assertEquals(listOf<Int?>(303, 240, 257, 245, 257, 244, 234, 254), result.runLapSeconds)
    }

    @Test
    fun splitTableTotals() {
        val result = RaceResultTextParser.parse(splitTable)
        assertEquals(238, result.roxzoneSeconds)
        assertEquals(2031, result.runTotalSeconds)
        assertNull("the table has no finish time row", result.totalSeconds)
        // 러닝 합계 + 록스존 + 스테이션 = 2031 + 238 + 1379.
        assertEquals(3648, result.resolvedTotalSeconds)
        assertNull(result.eventName)
    }

    /** "Best Run Lap" 의 시간을 러닝이나 합계로 가져가면 안 된다. */
    @Test
    fun bestRunLapIsIgnored() {
        val result = RaceResultTextParser.parse(splitTable)
        assertEquals(2031, result.runTotalSeconds)
        assertEquals(234, result.runLapSeconds[6])
    }

    // MARK: - 공유 카드

    @Test
    fun shareCardReadsStationsFromTheLineBelow() {
        val result = RaceResultTextParser.parse(shareCard)
        assertEquals(stations(247, 187, 250, 200, 271, 105, 208, 367), result.stationSeconds)
    }

    @Test
    fun shareCardTotalsAndEvent() {
        val result = RaceResultTextParser.parse(shareCard)
        assertEquals(3809, result.totalSeconds)
        assertEquals("TOTAL RUN-TIME is the run total, not the finish time", 1753, result.runTotalSeconds)
        assertNull(result.roxzoneSeconds)
        assertEquals(List<Int?>(8) { null }, result.runLapSeconds)
        assertEquals(3809, result.resolvedTotalSeconds)
        assertEquals("HYROX 2025 ANAHEIM", result.eventName)
    }

    // MARK: - 견고함

    @Test
    fun nothingRecognisedIsEmpty() {
        assertTrue(RaceResultTextParser.parse(emptyList()).isEmpty)
        assertTrue(RaceResultTextParser.parse(listOf(line("Hello", 0.1, 0.1, 0.2, 0.03))).isEmpty)
    }

    /** 일부만 찍힌 사진. 읽은 것만 채우고 나머지는 비워 둔다. */
    @Test
    fun croppedTableKeepsWhatItFound() {
        val top = splitTable.filter { it.y < 0.30 }
        val result = RaceResultTextParser.parse(top)
        assertEquals(mapOf(StationKind.SkiErg to 237, StationKind.SledPush to 97), result.stationSeconds)
        assertEquals(6, result.missingStations.size)
        assertNull(result.resolvedTotalSeconds)
        assertFalse(result.isEmpty)
    }

    // MARK: - 대회 기록으로

    private fun keyed(parsed: ParsedRaceResult): Map<String, Int> =
        parsed.stationSeconds.mapKeys { it.key.dataKey!! }

    @Test
    fun parsedCardBecomesAComparableRace() {
        val parsed = RaceResultTextParser.parse(shareCard)
        val race = RaceResult(
            eventName = "HYROX 2025 ANAHEIM", dateEpochMs = 1_760_000_000_000L,
            division = HyroxDivision.MenOpenSingle, totalSeconds = parsed.resolvedTotalSeconds!!,
            stationSeconds = keyed(parsed), runTotalSeconds = parsed.runTotalSeconds, source = RaceResult.Source.Scan,
        )
        assertTrue(race.hasAllStations)
        // 록스존을 몰라도 완주 − 스테이션 = 러닝 + 록스존.
        assertEquals(3809 - 1835, race.runningAndRoxzoneSeconds)

        val workout = race.asCompletedWorkout()!!
        assertTrue(workout.isStandardHyroxCourse)
        assertEquals(3809.0, workout.totalActiveSeconds, 0.001)

        val dataset = PaceDataLoader.loadBundled().dataset(HyroxDivision.MenOpenSingle)
        val diagnosis = WeaknessDiagnoser.diagnose(workout, dataset)!!
        assertEquals(9, diagnosis.items.size)
        assertEquals(
            "6:07 wall balls is the big loss",
            WeaknessItem.Kind.Station(StationKind.WallBalls), diagnosis.items.first().kind,
        )
    }

    @Test
    fun raceWithLapsAndRoxzoneKeepsTheTotal() {
        val parsed = RaceResultTextParser.parse(splitTable)
        val race = RaceResult(
            eventName = "HYROX", dateEpochMs = 1_760_000_000_000L, division = HyroxDivision.MenProSingle,
            totalSeconds = parsed.resolvedTotalSeconds!!, stationSeconds = keyed(parsed),
            runTotalSeconds = parsed.runTotalSeconds, runLapSeconds = parsed.runLapSeconds.filterNotNull(),
            roxzoneSeconds = parsed.roxzoneSeconds, source = RaceResult.Source.Scan,
        )
        assertEquals(2031 + 238, race.runningAndRoxzoneSeconds)
        val workout = race.asCompletedWorkout()!!
        // 랩 합(2034)은 공식 러닝 합계(2031)와 3초 다르다 — 화면의 반올림 차이.
        assertEquals((2034 + 238 + 1379).toDouble(), workout.totalActiveSeconds, 0.001)
    }

    @Test
    fun raceMissingAStationCannotBeCompared() {
        val race = RaceResult(
            eventName = "HYROX", dateEpochMs = 0L, division = HyroxDivision.MenOpenSingle, totalSeconds = 5000,
            stationSeconds = mapOf("skiErg" to 240),
        )
        assertFalse(race.hasAllStations)
        assertNull(race.runningAndRoxzoneSeconds)
        assertNull(race.asCompletedWorkout())
    }

    @Test
    fun raceResultRoundTripsThroughJson() {
        val race = RaceResult(
            eventName = "HYROX Seoul", dateEpochMs = 1_760_000_000_000L, division = HyroxDivision.MixedDouble,
            totalSeconds = 4321, stationSeconds = mapOf("skiErg" to 240), runTotalSeconds = 2000,
            runLapSeconds = listOf(250, 251), roxzoneSeconds = 200, source = RaceResult.Source.Scan, note = "PB",
        )
        val serializer = ListSerializer(RaceResult.serializer())
        val text = Json.encodeToString(serializer, listOf(race))
        assertEquals(listOf(race), Json.decodeFromString(serializer, text))
    }

    // MARK: - 줄 다시 나누기

    private fun word(text: String, x: Double, y: Double = 0.2, w: Double = text.length * 0.02) =
        RecognizedWord(text, x, y, w, 0.025)

    /** 엔진이 표의 한 행을 한 줄로 묶어 줘도 이름·시간·순위가 따로 나온다. */
    @Test
    fun assemblerSplitsARowIntoLabelTimeAndPlace() {
        val row = listOf(
            word("02", 0.03), word("50m", 0.145), word("Sled", 0.22), word("Push", 0.31),
            word("00:01:37", 0.608), word("23", 0.844),
        )
        val lines = RecognizedTextAssembler.lines(listOf(row))
        assertEquals(listOf("02", "50m Sled Push", "00:01:37", "23"), lines.map { it.text })
        val label = lines[1]
        assertEquals(0.145, label.x, 1e-9)
        assertEquals(0.31 + 0.08 - 0.145, label.w, 1e-9)

        val parsed = RaceResultTextParser.parse(lines)
        assertEquals(mapOf(StationKind.SledPush to 97), parsed.stationSeconds)
    }

    /** 공유 카드처럼 이름과 시간이 다른 줄이면 그대로 둔다. */
    @Test
    fun assemblerKeepsSeparateLines() {
        val lines = RecognizedTextAssembler.lines(
            listOf(
                listOf(word("1000M", 0.546, 0.196), word("SKI-ERG", 0.66, 0.196)),
                listOf(word("00:04:07", 0.546, 0.223)),
            ),
        )
        assertEquals(listOf("1000M SKI-ERG", "00:04:07"), lines.map { it.text })
        assertEquals(mapOf(StationKind.SkiErg to 247), RaceResultTextParser.parse(lines).stationSeconds)
    }

    // MARK: - 안드로이드 글자 인식(ML Kit) 결과

    /**
     * 같은 구간 표 사진을 ML Kit 으로 읽은 결과 그대로. iOS(Vision)와 다르게 틀린다:
     * 순번이 이름에 붙고("o1 1000m SkiErg"), 끝 글자가 세로줄이 되고("Sled Pul|"),
     * 시간 뒤에 부스러기가 붙는다("00:02:41l").
     */
    private val mlKitSplitTable: List<RecognizedTextLine> = listOf(
        line("Split", 0.148, 0.035, 0.089, 0.022),
        line("Running l", 0.151, 0.080, 0.175, 0.024),
        line("o1 1000m SkiErg", 0.030, 0.123, 0.382, 0.024),
        line("Running 2", 0.151, 0.171, 0.191, 0.022),
        line("02 50m Sled Push", 0.030, 0.211, 0.409, 0.027),
        line("Running 3", 0.153, 0.262, 0.191, 0.021),
        line("03 50m Sled Pul|", 0.027, 0.303, 0.390, 0.025),
        line("Running 4", 0.151, 0.352, 0.194, 0.021),
        line("04 80m Burpee Broad", 0.027, 0.394, 0.487, 0.022),
        line("Jump", 0.148, 0.429, 0.110, 0.018),
        line("Running 5", 0.151, 0.472, 0.191, 0.021),
        line("05 1000m Row", 0.040, 0.513, 0.325, 0.024),
        line("Running 6", 0.151, 0.562, 0.194, 0.021),
        line("Running 7", 0.151, 0.651, 0.194, 0.020),
        line("07 100m Sandbag", 0.032, 0.690, 0.401, 0.027),
        line("Lunges", 0.153, 0.727, 0.137, 0.020),
        line("Running8", 0.151, 0.772, 0.194, 0.020),
        line("08 Wall Balls", 0.030, 0.812, 0.306, 0.022),
        line("Roxzone Time", 0.148, 0.859, 0.269, 0.017),
        line("Run Total", 0.151, 0.903, 0.177, 0.020),
        line("Time", 0.613, 0.034, 0.094, 0.021),
        line("Best Run Lap", 0.151, 0.948, 0.258, 0.020),
        line("00:05:03", 0.618, 0.084, 0.169, 0.017),
        line("00:03:57", 0.618, 0.126, 0.161, 0.018),
        line("10", 0.858, 0.127, 0.035, 0.017),
        line("00:04:00", 0.618, 0.172, 0.169, 0.018),
        line("00:01:37", 0.618, 0.214, 0.151, 0.021),
        line("23", 0.858, 0.218, 0.043, 0.015),
        line("00:04:17", 0.618, 0.262, 0.153, 0.017),
        line("06 200m Farmers Carry", 0.032, 0.602, 0.516, 0.022),
        line("00:01:28", 0.618, 0.606, 0.151, 0.017),
        line("58", 0.858, 0.606, 0.046, 0.017),
        line("00:02:35", 0.618, 0.307, 0.169, 0.017),
        line("8", 0.858, 0.308, 0.024, 0.015),
        line("00:04:05", 0.616, 0.350, 0.169, 0.018),
        line("00:02:33", 0.618, 0.396, 0.167, 0.017),
        line("7", 0.858, 0.398, 0.019, 0.014),
        line("00:04:17", 0.618, 0.472, 0.145, 0.017),
        line("Place", 0.858, 0.038, 0.099, 0.017),
        line("00:04:12", 0.618, 0.517, 0.153, 0.017),
        line("16", 0.858, 0.515, 0.032, 0.018),
        line("00:04:04", 0.618, 0.562, 0.167, 0.017),
        line("00:03:54", 0.618, 0.651, 0.169, 0.017),
        line("00:02:41l", 0.618, 0.696, 0.156, 0.017),
        line("4", 0.863, 0.696, 0.013, 0.014),
        line("00:04:14", 0.618, 0.770, 0.153, 0.018),
        line("00:03:56", 0.618, 0.817, 0.169, 0.017),
        line("00:03:58", 0.618, 0.861, 0.167, 0.015),
        line("34", 0.860, 0.861, 0.038, 0.015),
        line("00:33:51", 0.618, 0.906, 0.153, 0.017),
        line("83", 0.858, 0.906, 0.046, 0.017),
        line("00:03:54", 0.618, 0.951, 0.167, 0.017),
        line("83", 0.860, 0.951, 0.043, 0.017),
    )

    @Test
    fun mlKitSplitTableReadsTheSameValuesAsVision() {
        val result = RaceResultTextParser.parse(mlKitSplitTable)
        assertEquals(stations(237, 97, 155, 153, 252, 88, 161, 236), result.stationSeconds)
        assertEquals(listOf<Int?>(303, 240, 257, 245, 257, 244, 234, 254), result.runLapSeconds)
        assertEquals(238, result.roxzoneSeconds)
        assertEquals(2031, result.runTotalSeconds)
        assertEquals(3648, result.resolvedTotalSeconds)
    }

    @Test
    fun timeWithStrayEdgeMarksIsStillATime() {
        assertEquals(161, RaceResultTextParser.seconds("00:02:41l"))
        assertEquals(161, RaceResultTextParser.seconds("|00:02:41"))
        assertNull(RaceResultTextParser.seconds("l6"))
        assertNull(RaceResultTextParser.seconds("Pul|"))
    }

    /** 공유 카드를 ML Kit 으로 읽은 결과 (선수 이름 줄은 뺐다). "SKI-ERG" 가 "SK-ERG" 로 나온다. */
    private val mlKitShareCard: List<RecognizedTextLine> = listOf(
        line("HYROX", 0.083, 0.075, 0.245, 0.032),
        line("2025 ANAHEIM", 0.028, 0.128, 0.353, 0.030),
        line("ATHLETE RESULTS_", 0.546, 0.105, 0.304, 0.021),
        line("1000M SK-ERG", 0.549, 0.196, 0.202, 0.018),
        line("00:04:07", 0.549, 0.224, 0.175, 0.025),
        line("50M SLED PUSH", 0.549, 0.279, 0.221, 0.018),
        line("00:03:07", 0.549, 0.306, 0.178, 0.023),
        line("5OM SLED PULL", 0.546, 0.358, 0.212, 0.021),
        line("00:04:10", 0.549, 0.386, 0.166, 0.025),
        line("8OM BURPEE BROAD JUMP", 0.549, 0.443, 0.365, 0.016),
        line("00:03:20", 0.549, 0.468, 0.178, 0.025),
        line("1000M ROw", 0.549, 0.525, 0.153, 0.016),
        line("00:04:31", 0.549, 0.550, 0.163, 0.025),
        line("200M FARMERS CARRY", 0.549, 0.605, 0.316, 0.018),
        line("00:01:45", 0.549, 0.630, 0.166, 0.025),
        line("100M SANDBAG LUNGES", 0.549, 0.687, 0.328, 0.018),
        line("00:03:28", 0.549, 0.712, 0.178, 0.027),
        line("WALL BALLS", 0.546, 0.769, 0.175, 0.016),
        line("00:06:07", 0.549, 0.790, 0.172, 0.030),
        line("TOTAL TIME", 0.549, 0.852, 0.156, 0.016),
        line("01:03:29", 0.549, 0.872, 0.156, 0.027),
        line("TOTAL RUN-TIME", 0.549, 0.932, 0.230, 0.018),
        line("00:29:13", 0.549, 0.959, 0.163, 0.025),
    )

    @Test
    fun mlKitShareCardReadsTheSameValuesAsVision() {
        val result = RaceResultTextParser.parse(mlKitShareCard)
        assertEquals(stations(247, 187, 250, 200, 271, 105, 208, 367), result.stationSeconds)
        assertEquals(3809, result.totalSeconds)
        assertEquals(1753, result.runTotalSeconds)
        assertNull(result.roxzoneSeconds)
        assertEquals("HYROX 2025 ANAHEIM", result.eventName)
    }
}
