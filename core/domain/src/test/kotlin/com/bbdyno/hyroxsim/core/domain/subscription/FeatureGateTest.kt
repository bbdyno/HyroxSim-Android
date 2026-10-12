package com.bbdyno.hyroxsim.core.domain.subscription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureGateTest {

    @Test
    fun freeTierIsLimitedToTheAdvertisedCounts() {
        val gate = FeatureGate(AccessTier.Free)

        assertTrue(gate.canOpenHistory(4))
        assertFalse(gate.canOpenHistory(5))
        assertEquals(5, gate.visibleHistoryCount(12))
        assertEquals(3, gate.visibleHistoryCount(3))

        assertTrue(gate.canCreateCustomTemplate(0))
        assertFalse(gate.canCreateCustomTemplate(1))

        assertTrue(gate.canStartTrainingSession(0))
        assertFalse(gate.canStartTrainingSession(1))

        assertTrue(gate.canAddRaceResult(0))
        assertFalse(gate.canAddRaceResult(1))

        assertTrue(gate.canUseShareTemplate(0))
        assertFalse(gate.canUseShareTemplate(1))

        for (feature in PremiumFeature.entries) {
            assertFalse("$feature should be locked on the free tier", gate.allows(feature))
        }
    }

    @Test
    fun subscribersHaveNoLimits() {
        val gate = FeatureGate(AccessTier.Subscriber)
        assertTrue(gate.canOpenHistory(500))
        assertEquals(500, gate.visibleHistoryCount(500))
        assertTrue(gate.canCreateCustomTemplate(50))
        assertTrue(gate.canStartTrainingSession(9))
        assertTrue(gate.canAddRaceResult(30))
        assertTrue(gate.canUseShareTemplate(4))
        for (feature in PremiumFeature.entries) {
            assertTrue("$feature should be open for subscribers", gate.allows(feature))
        }
    }

    /** raw 값은 iOS 와 같아야 한다 — 페이월 문구 키와 저장된 등급이 이 값으로 이어진다. */
    @Test
    fun rawValuesMatchIos() {
        assertEquals("free", AccessTier.Free.raw)
        assertEquals("subscriber", AccessTier.Subscriber.raw)
        assertEquals(AccessTier.Subscriber, AccessTier.fromRaw("subscriber"))
        assertEquals(null, AccessTier.fromRaw("legacyBuyer"))
        assertEquals("levelAssessment", PremiumFeature.LevelAssessment.raw)
        assertEquals(15, PremiumFeature.entries.size)
    }
}
