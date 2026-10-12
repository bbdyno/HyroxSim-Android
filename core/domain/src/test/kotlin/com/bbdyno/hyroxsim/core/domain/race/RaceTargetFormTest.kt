package com.bbdyno.hyroxsim.core.domain.race

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class RaceTargetFormTest {

    private val t0 = 978_307_200_000L // 2001-01-01 00:00 UTC
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val utc = ZoneOffset.UTC

    private val saved = RaceTarget(
        id = "race-1", eventName = "HYROX Seoul", city = "Seoul", dateEpochMs = t0 + 10 * day,
        division = HyroxDivision.WomenProSingle, goalDurationSeconds = 5_100.0, note = "숙소 예약 완료",
        createdAtEpochMs = t0 - day, updatedAtEpochMs = t0 - day,
    )

    /** 새 대회는 한 달 뒤, 홈에서 보던 디비전으로 시작한다. */
    @Test
    fun newFormDefaultsToThirtyDaysAhead() {
        val form = RaceTargetForm.from(null, HyroxDivision.MenOpenDouble, t0 + 9 * hour, utc)
        assertFalse(form.isEditingExisting)
        assertEquals(t0 + 30 * day + 9 * hour, form.dateEpochMs)
        assertEquals(HyroxDivision.MenOpenDouble, form.division)
        assertEquals("", form.eventName)
        assertNull(form.goalDurationSeconds)
        assertFalse(form.isPastDate(t0, utc))
    }

    @Test
    fun editingFormStartsFromTheSavedRace() {
        val form = RaceTargetForm.from(saved, HyroxDivision.MenOpenSingle, t0, utc)
        assertTrue(form.isEditingExisting)
        assertEquals("HYROX Seoul", form.eventName)
        assertEquals("Seoul", form.city)
        assertEquals(saved.dateEpochMs, form.dateEpochMs)
        // 저장된 디비전이 기본 디비전보다 먼저다.
        assertEquals(HyroxDivision.WomenProSingle, form.division)
        assertEquals(5_100.0, form.goalDurationSeconds!!, 0.0)
        assertEquals("숙소 예약 완료", form.note)
    }

    @Test
    fun emptyNameIsRejected() {
        val form = RaceTargetForm.from(null, null, t0, utc).copy(eventName = "  \n ")
        assertEquals(RaceTargetForm.ValidationError.EmptyEventName, form.validationError)
        val thrown = assertThrows(RaceTargetForm.ValidationException::class.java) { form.makeTarget(t0) }
        assertEquals(RaceTargetForm.ValidationError.EmptyEventName, thrown.error)
    }

    /** 앞뒤 공백은 잘라 내고, 비어 있는 도시·메모는 null 로 저장한다. */
    @Test
    fun makeTargetTrimsTextAndDropsBlankOptionals() {
        val form = RaceTargetForm.from(null, HyroxDivision.MenOpenSingle, t0, utc)
            .copy(eventName = "  HYROX Busan ", city = "   ", note = "\n", goalDurationSeconds = 4_800.0)
        assertNull(form.validationError)

        val target = form.makeTarget(t0 + hour)
        assertEquals("HYROX Busan", target.eventName)
        assertNull(target.city)
        assertNull(target.note)
        assertEquals(4_800.0, target.goalDurationSeconds!!, 0.0)
        assertEquals(HyroxDivision.MenOpenSingle, target.division)
        assertEquals(form.dateEpochMs, target.dateEpochMs)
        assertEquals(t0 + hour, target.createdAtEpochMs)
        assertEquals(t0 + hour, target.updatedAtEpochMs)
    }

    /** 편집은 id 와 만든 시각을 유지하고 수정 시각만 바꾼다. */
    @Test
    fun editingKeepsIdAndCreatedAt() {
        val target = RaceTargetForm.from(saved, null, t0, utc)
            .copy(eventName = "HYROX Incheon", goalDurationSeconds = null)
            .makeTarget(t0 + hour)
        assertEquals("race-1", target.id)
        assertEquals(saved.createdAtEpochMs, target.createdAtEpochMs)
        assertEquals(t0 + hour, target.updatedAtEpochMs)
        assertEquals("HYROX Incheon", target.eventName)
        assertNull(target.goalDurationSeconds)
        assertEquals("Seoul", target.city)
    }

    @Test
    fun newTargetsGetDistinctIds() {
        val form = RaceTargetForm.from(null, null, t0, utc).copy(eventName = "HYROX Seoul")
        assertNotEquals(form.makeTarget(t0).id, form.makeTarget(t0).id)
    }

    /** 지난 날짜도 저장은 된다 — 날짜 단위로만 과거를 판단하고, 오늘은 과거가 아니다. */
    @Test
    fun pastDateIsFlaggedButStillSaves() {
        val form = RaceTargetForm.from(null, null, t0, utc).copy(eventName = "HYROX Tokyo", dateEpochMs = t0 - hour)
        assertTrue(form.isPastDate(t0, utc))
        assertEquals(t0 - hour, form.makeTarget(t0).dateEpochMs)

        val today = form.copy(dateEpochMs = t0 + hour)
        assertFalse(today.isPastDate(t0 + 20 * hour, utc))
        // 같은 순간도 한국 시간으로는 이미 다음 날일 수 있다.
        assertTrue(today.isPastDate(t0 + 20 * hour, ZoneOffset.ofHours(9)))
    }
}
