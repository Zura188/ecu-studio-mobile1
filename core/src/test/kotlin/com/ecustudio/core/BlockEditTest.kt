package com.ecustudio.core

import com.ecustudio.core.sim.Simulation
import com.ecustudio.core.session.MapEditorSession
import com.ecustudio.core.table.AdjustMode
import com.ecustudio.core.table.Cell
import com.ecustudio.core.codec.MapCodec
import com.ecustudio.core.table.MapKind
import com.ecustudio.core.codec.MapOrigin
import com.ecustudio.core.table.MapTable
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Uji pilihan blok, papan klip, reset terpilih, dan interpolasi (Fase 3). */
class BlockEditTest {
    /** Tabel 3x3 dengan sumbu RPM tidak merata agar interpolasi diuji terhadap nilai sumbu, bukan nomor sel. */
    private fun small(): MapTable = MapTable.create(
        "uji", MapKind.FUEL, "%", "TPS %",
        listOf(1000.0, 2000.0, 4000.0), listOf(0.0, 50.0, 100.0),
        listOf(listOf(1.0, 2.0, 3.0), listOf(4.0, 5.0, 6.0), listOf(7.0, 8.0, 9.0)),
        0.0, 20.0, 2
    )

    private fun session() = MapEditorSession(small(), MapOrigin.USER)

    // ----- selectRect -----

    @Test
    fun selectRectSelectsAllCellsInsideRegardlessOfCornerOrder() {
        val s = session()
        assertTrue(s.selectRect(2, 1, 0, 0).ok)
        assertEquals(6, s.selection.size)
        assertTrue(Cell(0, 0) in s.selection && Cell(2, 1) in s.selection)
        assertFalse(Cell(0, 2) in s.selection)
    }

    @Test
    fun selectRectReplacesUnlessAdditive() {
        val s = session()
        s.selectRect(0, 0, 0, 0)
        s.selectRect(2, 2, 2, 2)
        assertEquals(setOf(Cell(2, 2)), s.selection)
        s.selectRect(0, 0, 0, 1, additive = true)
        assertEquals(setOf(Cell(2, 2), Cell(0, 0), Cell(0, 1)), s.selection)
    }

    @Test
    fun selectRectOutsideTableIsRejectedAndKeepsSelection() {
        val s = session()
        s.selectRect(0, 0, 1, 1)
        val before = s.selection
        assertFalse(s.selectRect(0, 0, 3, 1).ok)
        assertFalse(s.selectRect(-1, 0, 1, 1).ok)
        assertEquals(before, s.selection)
    }

    @Test
    fun invertSelectionSwapsSelectedAndUnselected() {
        val s = session()
        s.selectRect(0, 0, 0, 2)
        s.invertSelection()
        assertEquals(6, s.selection.size)
        assertFalse(Cell(0, 1) in s.selection)
        s.invertSelection()
        assertEquals(3, s.selection.size)
    }

    @Test
    fun dragBlockGrowsAndShrinksWithTheFingerFromTheGestureBase() {
        val s = session()
        s.beginBlock(additive = false)
        s.dragBlock(0, 0, 0, 0)
        assertEquals(1, s.selection.size)
        s.dragBlock(0, 0, 2, 2)
        assertEquals(9, s.selection.size)
        s.dragBlock(0, 0, 1, 0)
        assertEquals(setOf(Cell(0, 0), Cell(1, 0)), s.selection)
    }

    @Test
    fun dragBlockAdditiveKeepsEarlierSelectionAndNonAdditiveReplacesIt() {
        val s = session()
        s.selectRect(2, 2, 2, 2)
        s.beginBlock(additive = true)
        s.dragBlock(0, 0, 0, 1)
        s.dragBlock(0, 0, 0, 2)
        s.dragBlock(0, 0, 0, 0)
        assertEquals(setOf(Cell(2, 2), Cell(0, 0)), s.selection)
        s.beginBlock(additive = false)
        s.dragBlock(1, 1, 1, 1)
        assertEquals(setOf(Cell(1, 1)), s.selection)
    }

    @Test
    fun dragBlockOutsideTableIsRejectedAndKeepsSelection() {
        val s = session()
        s.beginBlock(additive = false)
        s.dragBlock(0, 0, 1, 1)
        val before = s.selection
        assertFalse(s.dragBlock(0, 0, 3, 3).ok)
        assertEquals(before, s.selection)
    }

    // ----- salin / tempel -----

    @Test
    fun copyWithoutSelectionIsRejectedAndPasteWithoutClipboardIsRejected() {
        val s = session()
        assertFalse(s.copySelection().ok)
        s.selectRect(0, 0, 0, 0)
        assertFalse(s.paste().ok)
        assertNull(s.clipboard)
    }

    @Test
    fun copyPasteMovesBlockToNewTopLeft() {
        val s = session()
        s.selectRect(0, 0, 1, 1)
        assertTrue(s.copySelection().ok)
        assertEquals(2, s.clipboard!!.rows)
        assertEquals(2, s.clipboard!!.cols)
        s.selectRect(1, 1, 1, 1)
        assertTrue(s.paste().ok)
        assertEquals(1.0, s.table[1, 1])
        assertEquals(2.0, s.table[1, 2])
        assertEquals(4.0, s.table[2, 1])
        assertEquals(5.0, s.table[2, 2])
        assertEquals(1.0, s.table[0, 0])
        assertEquals(4.0, s.table[1, 0])
    }

    @Test
    fun pasteBeyondTableEdgeIsRejectedWholeWithNoPartialChange() {
        val s = session()
        s.selectRect(0, 0, 1, 1)
        s.copySelection()
        s.selectRect(2, 2, 2, 2)
        val before = s.table
        val r = s.paste()
        assertFalse(r.ok)
        assertEquals(before.toRows(), s.table.toRows())
        assertFalse(s.canUndo)
    }

    @Test
    fun singleCellClipboardFillsEverySelectedCell() {
        val s = session()
        s.selectRect(1, 1, 1, 1)
        s.copySelection()
        s.selectRect(0, 0, 0, 2)
        assertTrue(s.paste().ok)
        assertEquals(listOf(5.0, 5.0, 5.0), s.table.rowValues(0))
    }

    @Test
    fun pasteIsUndoableAsOneStep() {
        val s = session()
        s.selectRect(0, 0, 1, 1)
        s.copySelection()
        s.selectRect(1, 1, 1, 1)
        s.paste()
        assertTrue(s.canUndo)
        s.undo()
        assertEquals(small().toRows(), s.table.toRows())
    }

    @Test
    fun clipboardSurvivesEditsAndKeepsCopiedValues() {
        val s = session()
        s.selectRect(0, 0, 0, 1)
        s.copySelection()
        s.adjustSelected(AdjustMode.ADD, 3.0)
        assertEquals(listOf(1.0, 2.0), s.clipboard!!.values[0])
        s.selectRect(2, 0, 2, 0)
        s.paste()
        assertEquals(1.0, s.table[2, 0])
        assertEquals(2.0, s.table[2, 1])
    }

    // ----- reset terpilih -----

    @Test
    fun resetSelectedRestoresOnlySelectedCellsAndIsUndoable() {
        val s = session()
        s.selectRect(0, 0, 1, 1)
        s.adjustSelected(AdjustMode.ADD, 2.0)
        assertEquals(3.0, s.table[0, 0])
        s.selectRect(0, 0, 0, 0)
        assertTrue(s.resetSelectedToOriginal().ok)
        assertEquals(1.0, s.table[0, 0])
        assertEquals(4.0, s.table[0, 1])
        assertEquals(6.0, s.table[1, 0])
        s.undo()
        assertEquals(3.0, s.table[0, 0])
    }

    @Test
    fun resetSelectedWithoutChangesAddsNoHistoryEntry() {
        val s = session()
        s.selectRect(0, 0, 2, 2)
        val r = s.resetSelectedToOriginal()
        assertTrue(r.ok)
        assertFalse(s.canUndo)
    }

    // ----- interpolasi -----

    @Test
    fun interpolateRowUsesAxisValuesNotCellIndexes() {
        val s = session()
        // Baris 0: sumbu RPM 1000, 2000, 4000. Ujung 1.0 dan 3.0 -> pada 2000 (1/3 jalan) = 1.6667 -> 1.67.
        s.selectRect(0, 0, 0, 2)
        assertTrue(s.interpolateSelected().ok)
        assertEquals(1.0, s.table[0, 0])
        assertEquals(1.67, s.table[0, 1])
        assertEquals(3.0, s.table[0, 2])
    }

    @Test
    fun interpolateColumnUsesLoadAxis() {
        val s = session()
        s.selectRect(1, 0, 1, 0)
        s.setSelected(10.0)
        assertEquals(10.0, s.table[1, 0])
        s.selectRect(0, 0, 2, 0)
        assertTrue(s.interpolateSelected().ok)
        // Ujung 1.0 dan 7.0, beban 0/50/100 -> tengah 4.0.
        assertEquals(4.0, s.table[1, 0])
    }

    @Test
    fun interpolateBlockIsBilinearFromCorners() {
        val t = MapTable.create(
            "uji", MapKind.FUEL, "%", "TPS %",
            listOf(0.0, 1.0, 2.0), listOf(0.0, 1.0, 2.0),
            listOf(listOf(0.0, 9.0, 4.0), listOf(9.0, 9.0, 9.0), listOf(4.0, 9.0, 8.0)),
            0.0, 20.0, 2
        )
        val s = MapEditorSession(t, MapOrigin.USER)
        s.selectRect(0, 0, 2, 2)
        assertTrue(s.interpolateSelected().ok)
        // Sudut 0, 4 / 4, 8 -> nilai = 2*fc + 2*fr dengan fc, fr in {0, .5, 1}.
        assertEquals(2.0, s.table[0, 1])
        assertEquals(2.0, s.table[1, 0])
        assertEquals(4.0, s.table[1, 1])
        assertEquals(6.0, s.table[1, 2])
        assertEquals(6.0, s.table[2, 1])
        assertEquals(0.0, s.table[0, 0])
        assertEquals(8.0, s.table[2, 2])
    }

    @Test
    fun interpolateRejectsSingleCellAndEmptySelection() {
        val s = session()
        assertFalse(s.interpolateSelected().ok)
        s.selectRect(1, 1, 1, 1)
        assertFalse(s.interpolateSelected().ok)
        assertFalse(s.canUndo)
    }

    @Test
    fun interpolateTableApiRejectsOutOfBoundsCells() {
        assertFailsWith<IllegalArgumentException> { small().interpolate(setOf(Cell(0, 0), Cell(0, 3))) }
        assertFailsWith<IllegalArgumentException> { small().interpolate(emptySet()) }
    }

    @Test
    fun setCellsIsAllOrNothingAndRoundsToDecimals() {
        val t = small()
        assertFailsWith<IllegalArgumentException> { t.setCells(mapOf(Cell(0, 0) to 2.0, Cell(1, 1) to 99.0)) }
        assertFailsWith<IllegalArgumentException> { t.setCells(emptyMap()) }
        val u = t.setCells(mapOf(Cell(0, 0) to 2.12345))
        assertEquals(2.12, u[0, 0])
        assertEquals(1.0, t[0, 0])
    }

    @Test
    fun blockEditsSurviveExportAndRestoreOfCurrentTable() {
        val s = session()
        s.selectRect(0, 0, 1, 1)
        s.adjustSelected(AdjustMode.PERCENT, 10.0)
        val restored = MapEditorSession.fromTexts(MapCodec.encode(s.original, MapOrigin.USER), s.exportText())
        assertEquals(s.table.toRows(), restored.table.toRows())
        assertNotNull(restored.diff())
    }
}
