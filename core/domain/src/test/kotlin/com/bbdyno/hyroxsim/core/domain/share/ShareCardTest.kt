package com.bbdyno.hyroxsim.core.domain.share

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.SegmentRecord
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import com.bbdyno.hyroxsim.core.domain.subscription.FeatureGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareCardTest {

    private val labels = ShareCardLabels(running = "RUNNING + ROXZONE", topFormat = "Top %s", goalFormat = "Goal %s")

    /** 기록 조립기. `goal` 이 null 이면 목표 없는 구간. */
    private class Builder(private val start: Long = 1_700_000_000_000L) {
        private val segments = mutableListOf<SegmentRecord>()
        private var cursorMs = 0L

        fun add(type: SegmentType, seconds: Int, goal: Double?, name: String? = null, pausedSeconds: Int = 0): Builder {
            segments += SegmentRecord(
                segmentId = "s${segments.size}", index = segments.size, type = type,
                startedAtEpochMs = start + cursorMs, endedAtEpochMs = start + cursorMs + seconds * 1000L,
                pausedDurationMs = pausedSeconds * 1000L,
                stationDisplayName = name,
                plannedDistanceMeters = if (type == SegmentType.Run) 1000.0 else null,
                goalDurationSeconds = goal,
            )
            cursorMs += seconds * 1000L
            return this
        }

        fun build(name: String = "HYROX Men's Open", division: HyroxDivision? = HyroxDivision.MenOpenSingle) =
            CompletedWorkout(
                templateName = name, division = division,
                startedAtEpochMs = start, finishedAtEpochMs = start + cursorMs, segments = segments.toList(),
            )
    }

    /** iOS `ScreenshotFixtures.fullRaceWorkout`: 남자 오픈 공식 코스, 1:27:57. */
    private fun fullRace(): CompletedWorkout {
        val runs = listOf(298, 312, 318, 322, 327, 331, 334, 338)
        val stations = listOf(262, 205, 318, 301, 279, 118, 296, 468)
        val builder = Builder()
        StationKind.standardOrder.forEachIndexed { i, kind ->
            builder.add(SegmentType.Run, runs[i], 320.0)
            builder.add(SegmentType.RoxZone, 30, 30.0)
            builder.add(SegmentType.Station, stations[i], 270.0, kind.displayName)
            if (i < 7) builder.add(SegmentType.RoxZone, 30, 30.0)
        }
        return builder.build()
    }

    private fun data(workout: CompletedWorkout, topPercent: Double? = 51.2) =
        ShareCardData.from(workout, topPercent, dateText = "Oct 12, 2026", labels = labels)

    @Test
    fun canvasSizesMatchInstagramFormats() {
        assertEquals(1080 to 1920, ShareTemplate.Classic.width to ShareTemplate.Classic.height)
        assertEquals(1080 to 1920, ShareTemplate.BigNumber.width to ShareTemplate.BigNumber.height)
        assertEquals(1080 to 1350, ShareTemplate.Splits.width to ShareTemplate.Splits.height)
        assertEquals(listOf("classic", "bigNumber", "splits"), ShareTemplate.entries.map { it.id })
    }

    @Test
    fun dataFromAFullRace() {
        val data = data(fullRace())
        assertEquals("1:27:57", data.totalTime)
        assertEquals(16, data.cells.size)
        assertEquals("running total + 8 stations", 9, data.splits.size)
        assertEquals("+01:47", data.delta)
        assertFalse(data.deltaIsAhead)
        assertEquals("TOP 51%", data.topPercentText)
        assertEquals("HYROX Men's Open", data.eventTitle)
        assertEquals("M Open · Oct 12, 2026", data.metaLine)
    }

    @Test
    fun splitsAreRunningTotalThenStationsInCourseOrder() {
        val splits = data(fullRace()).splits
        assertEquals(ShareCardData.Split("RUNNING + ROXZONE", "50:30", ShareTone.Neutral), splits[0])
        assertEquals(
            listOf(
                "SKIERG", "SLED PUSH", "SLED PULL", "BURPEE BROAD JUMPS",
                "ROWING", "FARMERS CARRY", "SANDBAG LUNGES", "WALL BALLS",
            ),
            splits.drop(1).map { it.title },
        )
        assertEquals(listOf("04:22", "03:25", "05:18", "05:01", "04:39", "01:58", "04:56", "07:48"), splits.drop(1).map { it.time })
        // 목표 4:30 보다 빠르면 앞섬, 느리면 뒤짐.
        assertEquals(
            listOf(
                ShareTone.Ahead, ShareTone.Ahead, ShareTone.Behind, ShareTone.Behind,
                ShareTone.Behind, ShareTone.Ahead, ShareTone.Behind, ShareTone.Behind,
            ),
            splits.drop(1).map { it.tone },
        )
    }

    @Test
    fun cellsAlternateRunGroupAndStation() {
        val cells = data(fullRace()).cells
        // 첫 런 묶음: 298 + 30 = 328 < 목표 350. 둘째부터는 앞뒤 록스존이 붙어 목표 380.
        assertEquals(ShareTone.Ahead, cells[0])
        assertEquals(ShareTone.Ahead, cells[1])
        assertEquals(ShareTone.Ahead, cells[2]) // 30 + 312 + 30 = 372 < 380
        assertEquals(ShareTone.Behind, cells[14]) // 30 + 338 + 30 = 398 > 380
        assertEquals(ShareTone.Behind, cells[15]) // 월볼 468 > 270
    }

    @Test
    fun topPercentIsOmittedWhenUnknown() {
        assertNull(data(fullRace(), topPercent = null).topPercentText)
    }

    @Test
    fun topPercentKeepsOneDecimalBelowOnePercent() {
        assertEquals("TOP 0.6%", data(fullRace(), topPercent = 0.62).topPercentText)
        assertEquals("TOP 18%", data(fullRace(), topPercent = 17.5).topPercentText)
    }

    @Test
    fun deltaNeedsAGoalOnEverySegment() {
        val partial = Builder()
            .add(SegmentType.Run, 300, 320.0)
            .add(SegmentType.Station, 200, null, "SkiErg")
            .build()
        val data = data(partial)
        assertNull(data.delta)
        assertTrue(data.deltaIsAhead)
        assertEquals(listOf(ShareTone.Ahead, ShareTone.Neutral), data.cells)

        val ahead = Builder()
            .add(SegmentType.Run, 292, 320.0)
            .add(SegmentType.Station, 270, 270.0, "SkiErg")
            .build()
        assertEquals("−00:28", data(ahead).delta)
        assertTrue(data(ahead).deltaIsAhead)
        // 목표와 정확히 같으면 중립.
        assertEquals(ShareTone.Neutral, data(ahead).splits.last().tone)
    }

    @Test
    fun stationsWithoutNamesAndLongSegmentsStillGetARow() {
        val workout = Builder()
            .add(SegmentType.Station, 3725, null)
            .add(SegmentType.Station, 61, null, "  ")
            .build(name = "Custom", division = null)
        val data = data(workout)
        // 러닝이 없으면 합계 줄도 없다.
        assertEquals(listOf("STATION 1", "STATION 2"), data.splits.map { it.title })
        assertEquals(listOf("1:02:05", "01:01"), data.splits.map { it.time })
        assertEquals("Oct 12, 2026", data.metaLine)
        assertEquals("1:03:06", data.totalTime)
    }

    @Test
    fun activeTimeExcludesPauses() {
        val workout = Builder()
            .add(SegmentType.Run, 330, 320.0, pausedSeconds = 30)
            .add(SegmentType.Station, 200, 270.0, "SkiErg")
            .build()
        val data = data(workout)
        assertEquals("0:08:20", data.totalTime)
        assertEquals("−01:30", data.delta)
        // 요약 레이아웃은 iOS 와 같이 일시정지를 포함한 전체 시간.
        val classic = SummaryShareCardContent.from(workout, "Oct 12, 2026, 9:41 AM", labels)
        assertEquals("0:08:50", classic.totalTimeText)
        assertEquals("-1:00", classic.deltaText)
        assertEquals(ShareTone.Ahead, classic.deltaTone)
    }

    @Test
    fun classicContentFromAFullRace() {
        val content = SummaryShareCardContent.from(fullRace(), "Oct 12, 2026, 9:41 AM", labels)
        assertEquals("HYROX Men's Open", content.title)
        assertEquals("Men's Open — Singles", content.division)
        assertEquals("1:27:57", content.totalTimeText)
        assertEquals("Goal 1:26:10", content.goalText)
        assertEquals("+1:47", content.deltaText)
        assertEquals(ShareTone.Behind, content.deltaTone)
        // 오래 걸린 스테이션 3개, 가장 긴 것이 1.0.
        assertEquals(listOf("Wall Balls", "Sled Pull", "Burpee Broad Jumps"), content.highlights.map { it.title })
        assertEquals(listOf("07:48", "05:18", "05:01"), content.highlights.map { it.valueText })
        assertEquals(1.0, content.highlights[0].ratio, 1e-9)
        assertEquals(318.0 / 468.0, content.highlights[1].ratio, 1e-9)
    }

    @Test
    fun classicContentWithoutGoalsOrStations() {
        val workout = Builder().add(SegmentType.Run, 300, null).build(division = null)
        val content = SummaryShareCardContent.from(workout, "Oct 12, 2026", labels)
        assertNull(content.goalText)
        assertNull(content.deltaText)
        assertNull(content.division)
        assertEquals(ShareTone.Neutral, content.deltaTone)
        assertTrue(content.highlights.isEmpty())
        assertNotNull(content.totalTimeText)
    }

    /** 첫 레이아웃만 무료. */
    @Test
    fun onlyFirstTemplateIsFree() {
        val free = FeatureGate(AccessTier.Free)
        assertEquals(listOf(true, false, false), ShareTemplate.entries.map { it.isUnlocked(free) })
        val subscriber = FeatureGate(AccessTier.Subscriber)
        assertEquals(listOf(true, true, true), ShareTemplate.entries.map { it.isUnlocked(subscriber) })
    }
}
