package com.ecustudio.core

import com.ecustudio.core.table.Cell
import com.ecustudio.core.table.GridGeometry
import com.ecustudio.core.table.GridHit
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Pemetaan sentuhan ke sel (Fase 3): salah hitung di sini = blok terpilih meleset satu sel. */
class GridHitTest {
    // Header 40 lebar x 20 tinggi; sel 30 x 10; 4 baris x 5 kolom -> lebar total 190, tinggi total 60.
    private val g = GridGeometry(rows = 4, cols = 5, headerWidth = 40f, headerHeight = 20f, cellWidth = 30f, cellHeight = 10f)

    @Test
    fun bodyHitsMapToCorrectCellIncludingBoundaries() {
        assertEquals(GridHit.Body(0, 0), g.hit(40f, 20f))
        assertEquals(GridHit.Body(0, 0), g.hit(69.9f, 29.9f))
        assertEquals(GridHit.Body(0, 1), g.hit(70f, 20f))
        assertEquals(GridHit.Body(1, 0), g.hit(40f, 30f))
        assertEquals(GridHit.Body(3, 4), g.hit(189.9f, 59.9f))
    }

    @Test
    fun headersAndCornerAreDistinguishedFromBody() {
        assertEquals(GridHit.Corner, g.hit(0f, 0f))
        assertEquals(GridHit.Corner, g.hit(39.9f, 19.9f))
        assertEquals(GridHit.ColumnHeader(0), g.hit(40f, 5f))
        assertEquals(GridHit.ColumnHeader(4), g.hit(185f, 19.9f))
        assertEquals(GridHit.RowHeader(0), g.hit(10f, 20f))
        assertEquals(GridHit.RowHeader(3), g.hit(39.9f, 59f))
    }

    @Test
    fun pointsOutsideOrInvalidAreOutside() {
        assertEquals(GridHit.Outside, g.hit(-0.1f, 30f))
        assertEquals(GridHit.Outside, g.hit(50f, -1f))
        assertEquals(GridHit.Outside, g.hit(190f, 30f))
        assertEquals(GridHit.Outside, g.hit(50f, 60f))
        assertEquals(GridHit.Outside, g.hit(Float.NaN, 30f))
    }

    @Test
    fun clampedCellFollowsFingerPastEdgesAndOverHeaders() {
        assertEquals(Cell(0, 0), g.clampedCell(-50f, -50f))
        assertEquals(Cell(3, 4), g.clampedCell(500f, 500f))
        assertEquals(Cell(2, 0), g.clampedCell(10f, 45f))
        assertEquals(Cell(0, 3), g.clampedCell(140f, 2f))
        assertEquals(Cell(1, 2), g.clampedCell(100f, 30f))
    }

    @Test
    fun invalidGeometryIsRejected() {
        assertFailsWith<IllegalArgumentException> { GridGeometry(0, 5, 40f, 20f, 30f, 10f) }
        assertFailsWith<IllegalArgumentException> { GridGeometry(4, 5, 40f, 20f, 0f, 10f) }
        assertFailsWith<IllegalArgumentException> { GridGeometry(4, 5, -1f, 20f, 30f, 10f) }
    }

    @Test
    fun dragFromOneCellToAnotherFeedsSelectRectWithTheSameCorners() {
        val s = com.ecustudio.core.session.MapEditorSession(
            com.ecustudio.core.sim.Simulation.fuelCorrection(), com.ecustudio.core.codec.MapOrigin.SIMULASI
        )
        val geo = GridGeometry(s.table.rows, s.table.cols, 40f, 20f, 20f, 20f)
        val start = geo.hit(40f + 20f * 2 + 3f, 20f + 20f * 1 + 3f) as GridHit.Body
        val end = geo.clampedCell(40f + 20f * 5 + 15f, 20f + 20f * 3 + 15f)
        s.selectRect(start.row, start.col, end.row, end.col)
        assertEquals(4 * 3, s.selection.size)
        assertEquals(true, Cell(1, 2) in s.selection && Cell(3, 5) in s.selection)
    }
}
