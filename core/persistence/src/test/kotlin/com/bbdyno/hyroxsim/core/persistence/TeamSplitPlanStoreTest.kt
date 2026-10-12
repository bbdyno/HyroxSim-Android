package com.bbdyno.hyroxsim.core.persistence

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.team.RelayDivision
import com.bbdyno.hyroxsim.core.domain.team.TeamEntry
import com.bbdyno.hyroxsim.core.domain.team.TeamSplitPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TeamSplitPlanStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val doubles = TeamSplitPlan.balanced(TeamEntry.Doubles(HyroxDivision.MenOpenDouble), 4_500.0)
        .settingShare(0.8, stationIndex = 1, slot = 0)
        .settingMemberNames(listOf("Kim", "Lee"))
    private val relay = TeamSplitPlan.balanced(TeamEntry.Relay(RelayDivision.Mixed), 4_200.0)
        .assigning(stationIndex = 7, slot = 0)

    private fun file() = File(folder.root, "team-split-plans.json")

    @Test
    fun emptyStoreHasNoPlan() {
        val store = TeamSplitPlanStore(folder.root)
        assertNull(store.plan(null))
        assertNull(store.plan("race-1"))
        assertTrue(store.remove("race-1"))
    }

    /** 저장한 계획은 저장소를 새로 열어도(앱을 다시 켜도) 그대로 돌아온다. */
    @Test
    fun savedPlanSurvivesReopening() {
        assertTrue(TeamSplitPlanStore(folder.root).save(doubles, "race-1"))

        val restored = TeamSplitPlanStore(folder.root).plan("race-1")
        assertEquals(doubles, restored)
        assertEquals(0.8, restored!!.share(1, 0), 1e-9)
        assertEquals("Lee", restored.name(1))
    }

    /** 키를 대회 ID 로 나누므로 대회가 둘이면 계획도 둘이다. 대회를 고르지 않은 자리도 따로 있다. */
    @Test
    fun plansAreKeptPerRace() {
        val store = TeamSplitPlanStore(folder.root)
        store.save(doubles, "race-1")
        store.save(relay, "race-2")
        store.save(relay.resettingToBalanced(), null)

        assertEquals(doubles, store.plan("race-1"))
        assertEquals(relay, store.plan("race-2"))
        assertEquals(relay.resettingToBalanced(), store.plan(null))
        assertNull(store.plan("race-3"))
    }

    @Test
    fun savingAgainReplacesThePlan() {
        val store = TeamSplitPlanStore(folder.root)
        store.save(doubles, "race-1")
        store.save(relay, "race-1")
        assertEquals(relay, store.plan("race-1"))
    }

    @Test
    fun removeDeletesOnlyThatRace() {
        val store = TeamSplitPlanStore(folder.root)
        store.save(doubles, "race-1")
        store.save(relay, null)

        assertTrue(store.remove("race-1"))
        assertNull(store.plan("race-1"))
        assertEquals(relay, TeamSplitPlanStore(folder.root).plan(null))
    }

    @Test
    fun storageKeyMatchesIos() {
        assertEquals("com.hyroxsim.teamSplitPlan.default", TeamSplitPlanStore.storageKey(null))
        assertEquals("com.hyroxsim.teamSplitPlan.race-1", TeamSplitPlanStore.storageKey("race-1"))
    }

    /** 파일이 깨져 있으면 계획이 없는 것으로 보고, 다음 저장으로 다시 쓸 수 있다. */
    @Test
    fun corruptFileReadsAsEmptyAndCanBeOverwritten() {
        file().writeText("{ not json")
        val store = TeamSplitPlanStore(folder.root)
        assertNull(store.plan(null))
        assertTrue(store.save(doubles, null))
        assertEquals(doubles, store.plan(null))
    }

    /** 계획 하나가 깨졌다고 다른 대회의 계획까지 잃지 않는다. */
    @Test
    fun oneBrokenPlanDoesNotHideTheOthers() {
        val store = TeamSplitPlanStore(folder.root)
        store.save(doubles, "race-1")
        val key = TeamSplitPlanStore.storageKey("race-2")
        file().writeText(file().readText().trimEnd().dropLast(1) + ""","$key":{"entry":"??"}}""")

        assertNull(store.plan("race-2"))
        assertEquals(doubles, store.plan("race-1"))
        // 깨진 자리는 새 계획으로 덮어쓸 수 있고, 멀쩡한 계획은 그대로 남는다.
        assertTrue(store.save(relay, "race-2"))
        assertEquals(relay, store.plan("race-2"))
        assertEquals(doubles, store.plan("race-1"))
    }

    /** 저장할 수 없으면 false — 화면은 메모리에 든 값으로 계속 동작한다. */
    @Test
    fun saveReportsFailureInsteadOfThrowing() {
        val missing = File(folder.root, "missing/dir")
        val store = TeamSplitPlanStore(missing)
        assertFalse(store.save(doubles, null))
        assertNull(store.plan(null))
    }
}
