package com.bbdyno.hyroxsim.core.domain.race

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class RaceTargetTest {

    /** 2001-01-01 00:00 UTC — iOS 테스트의 기준 시각(`timeIntervalSinceReferenceDate: 0`)과 같다. */
    private val t0 = 978_307_200_000L
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val utc = ZoneOffset.UTC

    private fun target(dateEpochMs: Long, name: String = "HYROX Seoul") =
        RaceTarget(eventName = name, dateEpochMs = dateEpochMs, createdAtEpochMs = t0, updatedAtEpochMs = t0)

    // MARK: - D-day (iOS `MappersTests`)

    @Test
    fun daysRemainingCountsWholeDays() {
        val target = target(t0 + 3 * day)
        assertEquals(3, target.daysRemaining(t0, utc))
        assertTrue(target.isUpcoming(t0, utc))
    }

    /** 시각이 아니라 날짜로 세기 때문에, 대회 당일은 아침이든 밤이든 D-0 이다. */
    @Test
    fun daysRemainingIsZeroOnRaceDay() {
        val target = target(t0 + 9 * hour)
        assertEquals(0, target.daysRemaining(t0, utc))
        assertEquals(0, target.daysRemaining(t0 + 23 * hour, utc))
        assertTrue(target.isUpcoming(t0 + 23 * hour, utc))
    }

    @Test
    fun daysRemainingIsNegativeForPastRace() {
        val target = target(t0 - 2 * day)
        assertEquals(-2, target.daysRemaining(t0, utc))
        assertFalse(target.isUpcoming(t0, utc))
    }

    /**
     * 날짜 경계는 주입한 시간대를 따른다. 같은 순간이라도 UTC 에서는 오늘, 한국 시간에서는
     * 내일 열리는 대회가 될 수 있다.
     */
    @Test
    fun daysRemainingUsesInjectedTimeZone() {
        val target = target(t0 + 20 * hour) // 2001-01-01 20:00 UTC
        assertEquals(0, target.daysRemaining(t0, utc))
        assertEquals(1, target.daysRemaining(t0, ZoneOffset.ofHours(9)))
    }

    // MARK: - 다가오는 대회 (iOS `PersistenceControllerTests`)

    @Test
    fun upcomingPicksNearestFutureRace() {
        val targets = listOf(
            target(t0 - 20 * day, "HYROX Busan"),
            target(t0 + 90 * day, "HYROX Tokyo"),
            target(t0 + 10 * day, "HYROX Seoul"),
        )
        assertEquals("HYROX Seoul", targets.upcoming(t0, utc)?.eventName)
    }

    /** 대회 당일은 아직 "다가오는 대회" 다 — 아침에 시작한 대회를 오후에 열어도 건너뛰면 안 된다. */
    @Test
    fun upcomingIncludesRaceDay() {
        val today = target(t0 + 6 * hour)
        assertEquals(today.id, listOf(today).upcoming(t0 + 20 * hour, utc)?.id)
    }

    @Test
    fun upcomingIsNullWhenAllRacesArePastOrEmpty() {
        val past = listOf(target(t0 - 20 * day, "HYROX Busan"), target(t0 - 1 * day))
        assertNull(past.upcoming(t0, utc))
        assertNull(emptyList<RaceTarget>().upcoming(t0, utc))
    }

    // MARK: - 저장

    /** 저장 키는 iOS Codable 키와 같다. */
    @Test
    fun serializationUsesTheSameKeysAsIos() {
        val original = RaceTarget(
            eventName = "HYROX Seoul", city = "Seoul", dateEpochMs = t0 + 30 * day,
            division = HyroxDivision.MenOpenSingle, goalDurationSeconds = 5_400.0, note = "숙소 예약 완료",
            createdAtEpochMs = t0, updatedAtEpochMs = t0 + hour,
        )
        val json = Json { encodeDefaults = true }
        val text = json.encodeToString(RaceTarget.serializer(), original)

        assertEquals(
            setOf(
                "id", "eventName", "city", "date", "division", "goalDurationSeconds", "note", "createdAt", "updatedAt",
            ),
            json.parseToJsonElement(text).jsonObject.keys,
        )
        assertEquals(original, json.decodeFromString(RaceTarget.serializer(), text))
    }

    @Test
    fun optionalFieldsMayBeMissing() {
        val text = """{"id":"x","eventName":"HYROX Seoul","date":$t0,"createdAt":$t0,"updatedAt":$t0}"""
        val restored = Json.decodeFromString(RaceTarget.serializer(), text)
        assertNull(restored.city)
        assertNull(restored.division)
        assertNull(restored.goalDurationSeconds)
        assertNull(restored.note)
        assertEquals(t0, restored.dateEpochMs)
    }
}
