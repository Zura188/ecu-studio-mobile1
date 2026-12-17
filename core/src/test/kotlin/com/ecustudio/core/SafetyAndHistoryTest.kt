package com.ecustudio.core

import com.ecustudio.core.history.MapHistory
import com.ecustudio.core.sim.Simulation
import com.ecustudio.core.table.SafetyAdvisor
import com.ecustudio.core.table.Severity
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SafetyAndHistoryTest {

    @Test
    fun unchangedSimulationTablesProduceNoWarnings() {
        for (t in Simulation.tables()) {
            assertTrue(SafetyAdvisor.analyze(t, t).isEmpty(), t.name)
        }
        val idle = Simulation.idleTargetRpm()
        assertTrue(SafetyAdvisor.analyzeIdle(idle, idle).isEmpty())
    }

    @Test
    fun ignitionAdvanceWarnsThenCritical() {
        val base = Simulation.ignitionAdvance()
        val warn = SafetyAdvisor.analyze(base, base.withValue(2, 3, base[2, 3] + 2.5))
        assertTrue(warn.any { it.severity == Severity.WARNING && it.row == 2 && it.col == 3 && it.message.contains("knocking") })
        assertFalse(warn.any { it.severity == Severity.CRITICAL && it.row == 2 && it.col == 3 })

        val crit = SafetyAdvisor.analyze(base, base.withValue(2, 3, base[2, 3] + 4.5))
        assertTrue(crit.any { it.severity == Severity.CRITICAL && it.row == 2 && it.col == 3 })
    }

    @Test
    fun leanFuelWarnsThenCritical() {
        val base = Simulation.fuelCorrection()
        val warn = SafetyAdvisor.analyze(base, base.withValue(4, 4, base[4, 4] - 6.0))
        assertTrue(warn.any { it.severity == Severity.WARNING && it.row == 4 && it.col == 4 })

        val crit = SafetyAdvisor.analyze(base, base.withValue(4, 4, base[4, 4] - 11.0))
        assertTrue(crit.any { it.severity == Severity.CRITICAL && it.row == 4 && it.col == 4 && it.message.contains("overheat") })
    }

    @Test
    fun enrichingFuelDoesNotTriggerLeanWarning() {
        val base = Simulation.fuelCorrection()
        val rich = SafetyAdvisor.analyze(base, base.withValue(4, 4, base[4, 4] + 3.0))
        assertFalse(rich.any { it.row == 4 && it.col == 4 && it.message.contains("berkurang") })
    }

    @Test
    fun leanAfrTargetAtHighLoadWarns() {
        val base = Simulation.afrTarget()
        val warn = SafetyAdvisor.analyze(base, base.withValue(10, 5, 14.9))
        assertTrue(warn.any { it.severity == Severity.WARNING && it.row == 10 && it.col == 5 })
        val crit = SafetyAdvisor.analyze(base, base.withValue(10, 5, 15.9))
        assertTrue(crit.any { it.severity == Severity.CRITICAL && it.row == 10 && it.col == 5 })
        // beban rendah tidak diperingatkan untuk AFR 14.7
        assertFalse(SafetyAdvisor.analyze(base, base).any { it.severity != Severity.INFO })
    }

    @Test
    fun sharpNeighborJumpWarns() {
        val base = Simulation.ignitionAdvance()
        val w = SafetyAdvisor.analyze(base, base.withValue(0, 0, 45.0))
        assertTrue(w.any { it.message.contains("Lompatan") })
    }

    @Test
    fun idleStepTooLargeWarns() {
        val base = Simulation.idleTargetRpm()
        val w = SafetyAdvisor.analyzeIdle(base, base.withValue(2, 2200.0))
        assertTrue(w.any { it.severity == Severity.WARNING })
    }

    @Test
    fun warningsStateTheyAreHeuristics() {
        val base = Simulation.ignitionAdvance()
        val w = SafetyAdvisor.analyze(base, base.withValue(2, 3, base[2, 3] + 5.0))
        assertTrue(w.all { it.message.contains("bukan batas pabrikan") })
    }

    // ----- History -----

    @Test
    fun undoRedoAndDuplicateCommit() {
        val base = Simulation.fuelCorrection()
        val h = MapHistory(base)
        assertFalse(h.canUndo)
        val t1 = base.withValue(0, 0, 1.0)
        assertTrue(h.commit("ubah 1", t1))
        assertFalse(h.commit("sama", t1))
        assertEquals(t1, h.current)
        assertTrue(h.undo())
        assertEquals(base, h.current)
        assertTrue(h.canRedo)
        assertTrue(h.redo())
        assertEquals(t1, h.current)
        assertFalse(h.redo())
    }

    @Test
    fun commitAfterUndoDropsRedoBranch() {
        val base = Simulation.fuelCorrection()
        val h = MapHistory(base)
        h.commit("a", base.withValue(0, 0, 1.0))
        h.commit("b", base.withValue(0, 0, 2.0))
        h.undo()
        h.commit("c", base.withValue(0, 0, 3.0))
        assertFalse(h.canRedo)
        assertEquals(listOf("Original", "a", "c"), h.entries().map { it.label })
    }

    @Test
    fun jumpToAndOriginalAreStable() {
        val base = Simulation.fuelCorrection()
        val h = MapHistory(base)
        h.commit("a", base.withValue(0, 0, 1.0))
        h.commit("b", base.withValue(0, 0, 2.0))
        assertTrue(h.jumpTo(0))
        assertEquals(base, h.current)
        assertFalse(h.jumpTo(9))
        assertEquals(base, h.original)
    }

    @Test
    fun historyIsBoundedButKeepsOriginal() {
        val base = Simulation.fuelCorrection()
        val h = MapHistory(base, maxEntries = 3)
        for (i in 1..6) h.commit("v$i", base.withValue(0, 0, i.toDouble()))
        assertTrue(h.entries().size <= 3)
        assertEquals("Original", h.entries()[0].label)
        assertEquals(base.withValue(0, 0, 6.0), h.current)
    }

    @Test
    fun historyRejectsDifferentShape() {
        val h = MapHistory(Simulation.fuelCorrection())
        val other = MapTableHelper.tiny()
        assertFailsWith<IllegalArgumentException> { h.commit("x", other) }
    }
}

private object MapTableHelper {
    fun tiny() = com.ecustudio.core.table.MapTable.create(
        "t", com.ecustudio.core.table.MapKind.FUEL, "%", "TPS %",
        listOf(1000.0, 2000.0), listOf(0.0), listOf(listOf(1.0, 2.0)), 0.0, 5.0, 1
    )
}
