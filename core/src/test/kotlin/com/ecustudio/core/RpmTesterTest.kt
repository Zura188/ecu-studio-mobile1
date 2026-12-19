package com.ecustudio.core

import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.VarioCatalog
import com.ecustudio.core.rpm.ActualRpm
import com.ecustudio.core.rpm.ActualRpmStatus
import com.ecustudio.core.rpm.RpmSource
import com.ecustudio.core.rpm.RpmTester
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Uji penguji RPM SIMULASI dan pemisahannya dari RPM ECU (Fase 4). */
class RpmTesterTest {
    @Test
    fun testerIsAlwaysSimulationSource() {
        assertEquals(RpmSource.SIMULASI, RpmTester().source)
        assertTrue(RpmSource.SIMULASI.label.contains("SIMULASI"))
        assertFalse(RpmSource.ECU.label.contains("SIMULASI"))
    }

    @Test
    fun actualEcuRpmIsUnavailableForEveryProfileLevelBecauseNoProtocolIsImplemented() {
        assertIs<ActualRpmStatus.Unavailable>(ActualRpm.status(null))
        assertIs<ActualRpmStatus.Unavailable>(ActualRpm.status(VarioCatalog.profiles.first()))
        for (level in CompatibilityStatus.values()) {
            val p = TestData.syntheticProfile(level)
            assertIs<ActualRpmStatus.Unavailable>(ActualRpm.status(p), "level $level")
        }
    }

    @Test
    fun stoppedTesterDoesNotMoveOrRecordHistory() {
        val t = RpmTester()
        t.setTarget(5000.0)
        t.step(1000)
        assertEquals(0.0, t.currentRpm)
        assertEquals(0, t.history.size)
    }

    @Test
    fun needleRisesAtConfiguredRateAndStopsAtTarget() {
        val t = RpmTester()
        t.setRates(2000.0, 4000.0)
        t.setTarget(3000.0)
        t.start()
        t.step(500)
        assertEquals(1000.0, t.currentRpm, 1e-9)
        t.step(500)
        assertEquals(2000.0, t.currentRpm, 1e-9)
        t.step(2000)
        assertEquals(3000.0, t.currentRpm, 1e-9)
        assertEquals(3000, t.elapsedMs)
    }

    @Test
    fun needleFallsAtFallRateAndNeverGoesBelowTarget() {
        val t = RpmTester()
        t.setRates(100000.0.coerceAtMost(50000.0), 1000.0)
        t.setTarget(4000.0)
        t.start()
        t.step(1000)
        assertEquals(4000.0, t.currentRpm, 1e-9)
        t.setTarget(1500.0)
        t.step(1000)
        assertEquals(3000.0, t.currentRpm, 1e-9)
        t.step(5000)
        assertEquals(1500.0, t.currentRpm, 1e-9)
    }

    @Test
    fun limiterClampsAndFlagsOnlyWhileTargetIsAtOrAboveIt() {
        val t = RpmTester()
        t.setLimiter(8000.0, true)
        t.setRates(50000.0, 50000.0)
        t.setTarget(11000.0)
        t.start()
        t.step(1000)
        assertEquals(8000.0, t.currentRpm, 1e-9)
        assertTrue(t.limiterActive)
        t.setTarget(6000.0)
        t.step(100)
        assertFalse(t.limiterActive)
        assertEquals(6000.0, t.currentRpm, 1e-9)
    }

    @Test
    fun disabledLimiterLetsNeedleReachTargetAboveLimiterValue() {
        val t = RpmTester()
        t.setRates(50000.0, 50000.0)
        t.setLimiter(8000.0, false)
        t.setTarget(11000.0)
        t.start()
        t.step(1000)
        assertEquals(11000.0, t.currentRpm, 1e-9)
        assertFalse(t.limiterActive)
    }

    @Test
    fun stopFreezesNeedleAndStartResumes() {
        val t = RpmTester()
        t.setRates(1000.0, 1000.0)
        t.setTarget(5000.0)
        t.start()
        t.step(1000)
        t.stop()
        t.step(1000)
        assertEquals(1000.0, t.currentRpm, 1e-9)
        assertFalse(t.running)
        t.start()
        t.step(1000)
        assertEquals(2000.0, t.currentRpm, 1e-9)
    }

    @Test
    fun resetClearsPositionHistoryAndFlagsButKeepsSettings() {
        val t = RpmTester()
        t.setRates(1234.0, 2345.0)
        t.setLimiter(7000.0, true)
        t.setTarget(9000.0)
        t.start()
        t.step(10000)
        assertTrue(t.limiterActive)
        t.reset()
        assertEquals(0.0, t.currentRpm)
        assertEquals(0.0, t.targetRpm)
        assertEquals(0, t.history.size)
        assertEquals(0, t.elapsedMs)
        assertFalse(t.running)
        assertFalse(t.limiterActive)
        assertEquals(1234.0, t.riseRate)
        assertEquals(2345.0, t.fallRate)
        assertEquals(7000.0, t.limiterRpm)
    }

    @Test
    fun invalidSettingsAreRejectedAndLeaveStateUntouched() {
        val t = RpmTester()
        assertFalse(t.setTarget(-1.0).ok)
        assertFalse(t.setTarget(12001.0).ok)
        assertFalse(t.setTarget(Double.NaN).ok)
        assertEquals(0.0, t.targetRpm)
        assertFalse(t.setRates(0.0, 100.0).ok)
        assertFalse(t.setRates(100.0, 60000.0).ok)
        assertFalse(t.setRates(Double.POSITIVE_INFINITY, 100.0).ok)
        assertEquals(3000.0, t.riseRate)
        assertFalse(t.setLimiter(100.0, true).ok)
        assertFalse(t.setLimiter(13000.0, true).ok)
        assertEquals(9000.0, t.limiterRpm)
    }

    @Test
    fun historyIsBoundedKeepsNewestAndHasIncreasingTime() {
        val t = RpmTester(maxHistory = 5)
        t.setTarget(5000.0)
        t.start()
        repeat(12) { t.step(100) }
        val h = t.history
        assertEquals(5, h.size)
        assertEquals(1200L, h.last().timeMs)
        assertEquals(800L, h.first().timeMs)
        assertTrue(h.zipWithNext().all { (a, b) -> b.timeMs > a.timeMs })
    }

    @Test
    fun sweepAlternatesBetweenLowAndHighAndCanBeStopped() {
        val t = RpmTester()
        t.setRates(5000.0, 5000.0)
        assertTrue(t.startSweep(1000.0, 6000.0).ok)
        assertTrue(t.running && t.sweeping)
        assertFalse(t.setTarget(3000.0).ok)
        var reachedHigh = false
        var reachedLowAfterHigh = false
        repeat(60) {
            t.step(100)
            if (t.currentRpm >= 5999.0) reachedHigh = true
            if (reachedHigh && t.currentRpm <= 1001.0) reachedLowAfterHigh = true
        }
        assertTrue(reachedHigh)
        assertTrue(reachedLowAfterHigh)
        t.stop()
        assertFalse(t.sweeping)
        assertFalse(t.running)
        assertTrue(t.setTarget(3000.0).ok)
    }

    @Test
    fun sweepWithInvalidRangeIsRejected() {
        val t = RpmTester()
        assertFalse(t.startSweep(5000.0, 5050.0).ok)
        assertFalse(t.startSweep(-1.0, 5000.0).ok)
        assertFalse(t.startSweep(1000.0, 13000.0).ok)
        assertFalse(t.running)
        assertFalse(t.sweeping)
    }

    @Test
    fun sweepAboveLimiterStillAlternatesInsteadOfSticking() {
        val t = RpmTester()
        t.setRates(50000.0, 50000.0)
        t.setLimiter(7000.0, true)
        t.startSweep(1000.0, 10000.0)
        val seenLow = BooleanArray(1)
        repeat(20) {
            t.step(100)
            if (t.currentRpm <= 1001.0) seenLow[0] = true
        }
        assertTrue(seenLow[0])
        assertTrue(t.history.maxOf { it.rpm } <= 7000.0)
    }
}
