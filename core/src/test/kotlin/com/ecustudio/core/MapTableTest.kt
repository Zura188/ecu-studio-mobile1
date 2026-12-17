package com.ecustudio.core

import com.ecustudio.core.sim.Simulation
import com.ecustudio.core.table.AdjustMode
import com.ecustudio.core.table.Cell
import com.ecustudio.core.table.Curve1D
import com.ecustudio.core.table.MapDiff
import com.ecustudio.core.table.MapKind
import com.ecustudio.core.table.MapTable
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MapTableTest {
    private fun small(): MapTable = MapTable.create(
        "uji", MapKind.FUEL, "%", "TPS %",
        listOf(1000.0, 2000.0, 3000.0), listOf(0.0, 50.0, 100.0),
        listOf(listOf(1.0, 2.0, 3.0), listOf(4.0, 5.0, 6.0), listOf(7.0, 8.0, 9.0)),
        0.0, 20.0, 1
    )

    @Test
    fun createValidatesAxesShapeAndRange() {
        assertFailsWith<IllegalArgumentException> {
            MapTable.create("x", MapKind.FUEL, "%", "TPS", listOf(2000.0, 1000.0), listOf(0.0), listOf(listOf(1.0, 1.0)), 0.0, 5.0, 1)
        }
        assertFailsWith<IllegalArgumentException> {
            MapTable.create("x", MapKind.FUEL, "%", "TPS", listOf(1000.0, 2000.0), listOf(0.0, 10.0), listOf(listOf(1.0, 1.0)), 0.0, 5.0, 1)
        }
        assertFailsWith<IllegalArgumentException> {
            MapTable.create("x", MapKind.FUEL, "%", "TPS", listOf(1000.0, 2000.0), listOf(0.0), listOf(listOf(1.0, 9.0)), 0.0, 5.0, 1)
        }
        assertFailsWith<IllegalArgumentException> {
            MapTable.create("x", MapKind.FUEL, "%", "TPS", listOf(1000.0, 2000.0), listOf(0.0), listOf(listOf(1.0, Double.NaN)), 0.0, 5.0, 1)
        }
    }

    @Test
    fun editsAreImmutableAndRoundedToDecimals() {
        val t = small()
        val t2 = t.withValue(1, 1, 5.54)
        assertEquals(5.0, t[1, 1])
        assertEquals(5.5, t2[1, 1])
    }

    @Test
    fun outOfRangeEditIsRejectedNotClamped() {
        val t = small()
        assertFailsWith<IllegalArgumentException> { t.withValue(0, 0, 25.0) }
        assertFailsWith<IllegalArgumentException> { t.withValue(0, 0, -0.1) }
        assertFailsWith<IllegalArgumentException> { t.withValue(5, 0, 1.0) }
        assertEquals(1.0, t[0, 0])
    }

    @Test
    fun adjustAddAndPercent() {
        val t = small()
        val add = t.adjust(setOf(Cell(0, 0), Cell(0, 1)), AdjustMode.ADD, 1.5)
        assertEquals(2.5, add[0, 0])
        assertEquals(3.5, add[0, 1])
        assertEquals(3.0, add[0, 2])

        val pct = t.adjust(setOf(Cell(1, 0)), AdjustMode.PERCENT, 10.0)
        assertEquals(4.4, pct[1, 0])
    }

    @Test
    fun adjustIsAllOrNothing() {
        val t = small()
        assertFailsWith<IllegalArgumentException> {
            t.adjust(setOf(Cell(0, 0), Cell(2, 2)), AdjustMode.ADD, 12.0)
        }
        assertFailsWith<IllegalArgumentException> { t.adjust(emptySet(), AdjustMode.ADD, 1.0) }
    }

    @Test
    fun smoothAveragesNeighborhood() {
        val t = small().withValue(1, 1, 20.0)
        val s = t.smooth(setOf(Cell(1, 1)))
        assertEquals(6.7, s[1, 1])
        assertEquals(20.0, t[1, 1])
    }

    @Test
    fun bilinearInterpolationAndClamping() {
        val t = small()
        assertEquals(5.0, t.valueAt(2000.0, 50.0), 1e-9)
        assertEquals(1.5, t.valueAt(1500.0, 0.0), 1e-9)
        assertEquals(3.0, t.valueAt(1500.0, 25.0), 1e-9)
        assertEquals(3.0, t.valueAt(99999.0, 0.0), 1e-9)
        assertEquals(1.0, t.valueAt(-5.0, -5.0), 1e-9)
    }

    @Test
    fun diffReportsOnlyChangedCells() {
        val a = small()
        val b = a.withValue(2, 1, 9.5).withValue(0, 0, 1.5)
        val d = MapDiff.compare(a, b)
        assertEquals(2, d.changedCount)
        assertEquals(1.5, d.maxAbsDelta, 1e-9)
        assertEquals(0, MapDiff.compare(a, a).changedCount)
    }

    @Test
    fun diffRejectsDifferentAxes() {
        val a = small()
        val other = MapTable.create(
            "o", MapKind.FUEL, "%", "TPS %", listOf(1000.0, 2000.0), listOf(0.0), listOf(listOf(1.0, 2.0)), 0.0, 20.0, 1
        )
        assertFailsWith<IllegalArgumentException> { MapDiff.compare(a, other) }
    }

    @Test
    fun equalityIsByContent() {
        assertEquals(small(), small())
        assertTrue(small() != small().withValue(0, 0, 2.0))
    }

    @Test
    fun simulationTablesAreValidAndLabelled() {
        for (t in Simulation.tables()) {
            assertTrue(t.name.startsWith(Simulation.LABEL), t.name)
            assertEquals(11, t.rows)
            assertEquals(11, t.cols)
        }
    }

    // ----- Curve1D -----

    private fun curve(): Curve1D = Curve1D.create(
        "uji", "ECT", "rpm", listOf(0.0, 50.0, 100.0), listOf(2000.0, 1500.0, 1200.0), 800.0, 3000.0, 0
    )

    @Test
    fun curveEditInterpolateAndDiff() {
        val c = curve()
        val c2 = c.withValue(1, 1600.4)
        assertEquals(1600.0, c2[1])
        assertEquals(1500.0, c[1])
        assertEquals(1750.0, c.valueAt(25.0), 1e-9)
        assertEquals(1, c.diff(c2).size)
        assertFailsWith<IllegalArgumentException> { c.withValue(0, 5000.0) }
        assertFailsWith<IllegalArgumentException> { c.withValue(9, 1000.0) }
    }

    @Test
    fun simulationIdleCurveIsValid() {
        val idle = Simulation.idleTargetRpm()
        assertTrue(idle.name.startsWith(Simulation.LABEL))
        assertEquals(6, idle.size)
    }
}
