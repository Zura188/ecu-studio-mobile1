package com.ecustudio.core

import com.ecustudio.core.codec.MapCodec
import com.ecustudio.core.codec.MapFormatException
import com.ecustudio.core.codec.MapOrigin
import com.ecustudio.core.files.HexDump
import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.FeatureBoard
import com.ecustudio.core.profile.FeatureState
import com.ecustudio.core.profile.VarioCatalog
import com.ecustudio.core.session.CurveEditorSession
import com.ecustudio.core.session.LiveBuffer
import com.ecustudio.core.session.MapEditorSession
import com.ecustudio.core.sim.LiveSample
import com.ecustudio.core.sim.Simulation
import com.ecustudio.core.table.AdjustMode
import com.ecustudio.core.table.MapKind
import com.ecustudio.core.table.MapTable
import com.ecustudio.core.table.Severity
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionTest {

    private fun fuel() = MapEditorSession(Simulation.fuelCorrection(), MapOrigin.SIMULASI)

    // ----- MapEditorSession: pilihan sel -----

    @Test
    fun selectionToggleRowColumnAllAndClear() {
        val s = fuel()
        assertTrue(s.toggle(1, 1).ok)
        assertEquals(1, s.selection.size)
        assertTrue(s.toggle(1, 1).ok)
        assertTrue(s.selection.isEmpty())

        assertTrue(s.selectRow(2).ok)
        assertEquals(11, s.selection.size)
        assertTrue(s.selection.all { it.row == 2 })

        assertTrue(s.selectColumn(4).ok)
        assertTrue(s.selection.all { it.col == 4 })

        assertTrue(s.selectAll().ok)
        assertEquals(121, s.selection.size)
        s.clearSelection()
        assertTrue(s.selection.isEmpty())
    }

    @Test
    fun selectionOutOfBoundsIsRejected() {
        val s = fuel()
        assertFalse(s.toggle(99, 0).ok)
        assertFalse(s.selectRow(-1).ok)
        assertFalse(s.selectColumn(11).ok)
        assertTrue(s.selection.isEmpty())
    }

    // ----- MapEditorSession: edit -----

    @Test
    fun editWithoutSelectionIsRejected() {
        val s = fuel()
        assertFalse(s.adjustSelected(AdjustMode.ADD, 1.0).ok)
        assertFalse(s.setSelected(1.0).ok)
        assertFalse(s.smoothSelected().ok)
        assertFalse(s.hasChanges)
    }

    @Test
    fun adjustUndoRedoAndResetFlow() {
        val s = fuel()
        val before = s.table[3, 3]
        s.toggle(3, 3)
        val r = s.adjustSelected(AdjustMode.ADD, 2.0)
        assertTrue(r.ok)
        assertTrue(r.message.startsWith("Tambah"))
        assertEquals(before + 2.0, s.table[3, 3], 1e-9)
        assertTrue(s.hasChanges)
        assertEquals(before, s.original[3, 3], 1e-9)

        assertTrue(s.undo().ok)
        assertEquals(before, s.table[3, 3], 1e-9)
        assertFalse(s.hasChanges)
        assertTrue(s.redo().ok)
        assertEquals(before + 2.0, s.table[3, 3], 1e-9)

        assertTrue(s.resetToOriginal().ok)
        assertFalse(s.hasChanges)
        assertTrue(s.undo().ok) // reset sendiri bisa dibatalkan
        assertEquals(before + 2.0, s.table[3, 3], 1e-9)
    }

    @Test
    fun outOfRangeEditIsRejectedAndLeavesNothingChanged() {
        val s = fuel() // batas -25..25
        s.selectRow(0)
        val versionsBefore = s.history.entries().size
        val r = s.adjustSelected(AdjustMode.ADD, 100.0)
        assertFalse(r.ok)
        assertTrue(r.message.contains("di luar batas"))
        assertEquals(versionsBefore, s.history.entries().size)
        assertFalse(s.hasChanges)
    }

    @Test
    fun setSelectedIsAllOrNothing() {
        val s = fuel()
        s.toggle(0, 0)
        s.toggle(0, 1)
        assertFalse(s.setSelected(99.0).ok)
        assertFalse(s.hasChanges)
        assertTrue(s.setSelected(5.0).ok)
        assertEquals(5.0, s.table[0, 0], 1e-9)
        assertEquals(5.0, s.table[0, 1], 1e-9)
    }

    @Test
    fun noOpEditDoesNotCreateHistoryEntry() {
        val s = fuel()
        s.toggle(0, 0)
        val r = s.adjustSelected(AdjustMode.ADD, 0.0)
        assertTrue(r.ok)
        assertEquals(1, s.history.entries().size)
        assertFalse(s.canUndo)
    }

    @Test
    fun smoothChangesSpikeAndIsUndoable() {
        val s = fuel()
        s.toggle(5, 5)
        s.setSelected(20.0)
        s.clearSelection()
        s.toggle(5, 5)
        assertTrue(s.smoothSelected().ok)
        assertTrue(s.table[5, 5] < 20.0)
        assertTrue(s.undo().ok)
        assertEquals(20.0, s.table[5, 5], 1e-9)
    }

    @Test
    fun jumpToVersion() {
        val s = fuel()
        s.toggle(0, 0)
        s.setSelected(1.0)
        s.setSelected(2.0)
        assertTrue(s.jumpTo(0).ok)
        assertFalse(s.hasChanges)
        assertTrue(s.jumpTo(2).ok)
        assertEquals(2.0, s.table[0, 0], 1e-9)
        assertFalse(s.jumpTo(50).ok)
    }

    @Test
    fun warningsAppearForDangerousIgnitionEdit() {
        val s = MapEditorSession(Simulation.ignitionAdvance(), MapOrigin.SIMULASI)
        assertTrue(s.warnings().isEmpty())
        s.toggle(2, 3)
        s.adjustSelected(AdjustMode.ADD, 5.0)
        assertTrue(s.warnings().any { it.severity == Severity.CRITICAL && it.row == 2 && it.col == 3 })
    }

    @Test
    fun diffCountsChangedCells() {
        val s = fuel()
        s.toggle(1, 1)
        s.toggle(1, 2)
        s.adjustSelected(AdjustMode.ADD, 1.0)
        assertEquals(2, s.diff().changedCount)
    }

    // ----- ekspor / pemulihan -----

    @Test
    fun exportRoundTripKeepsOriginSimulasi() {
        val s = fuel()
        s.toggle(0, 0)
        s.setSelected(3.0)
        val back = MapEditorSession.fromText(s.exportText())
        assertEquals(MapOrigin.SIMULASI, back.origin)
        assertEquals(s.table, back.table)
    }

    @Test
    fun fromTextsRestoresOriginalAndCurrent() {
        val s = fuel()
        s.toggle(2, 2)
        s.setSelected(7.0)
        val base = MapCodec.encode(s.original, s.origin)
        val current = MapCodec.encode(s.table, s.origin)

        val restored = MapEditorSession.fromTexts(base, current)
        assertEquals(s.original, restored.original)
        assertEquals(s.table, restored.table)
        assertTrue(restored.hasChanges)
        assertEquals(1, restored.diff().changedCount)
        assertTrue(restored.undo().ok)
        assertFalse(restored.hasChanges)
    }

    @Test
    fun fromTextsWithIdenticalTextsHasNoChanges() {
        val t = MapCodec.encode(Simulation.afrTarget(), MapOrigin.USER)
        val s = MapEditorSession.fromTexts(t, t)
        assertFalse(s.hasChanges)
        assertEquals(MapOrigin.USER, s.origin)
    }

    @Test
    fun fromTextsRejectsMismatchedOriginShapeAndGarbage() {
        val sim = MapCodec.encode(Simulation.fuelCorrection(), MapOrigin.SIMULASI)
        val user = MapCodec.encode(Simulation.fuelCorrection(), MapOrigin.USER)
        assertFailsWith<IllegalArgumentException> { MapEditorSession.fromTexts(sim, user) }

        val small = MapTable.create(
            "kecil", MapKind.FUEL, "%", "TPS %", listOf(1000.0, 2000.0), listOf(0.0),
            listOf(listOf(1.0, 2.0)), -25.0, 25.0, 1
        )
        assertFailsWith<IllegalArgumentException> {
            MapEditorSession.fromTexts(sim, MapCodec.encode(small, MapOrigin.SIMULASI))
        }
        assertFailsWith<MapFormatException> { MapEditorSession.fromText("bukan file mapping") }
    }

    // ----- CurveEditorSession -----

    @Test
    fun curveSelectionAndEditFlow() {
        val c = CurveEditorSession(Simulation.idleTargetRpm())
        assertFalse(c.setSelected(1500.0).ok)
        assertFalse(c.select(99).ok)
        assertTrue(c.select(2).ok)
        val before = c.curve[2]
        assertTrue(c.stepSelected(50.0).ok)
        assertEquals(before + 50.0, c.curve[2], 1e-9)
        assertTrue(c.hasChanges)
        assertEquals(1, c.diff().size)

        assertTrue(c.undo().ok)
        assertEquals(before, c.curve[2], 1e-9)
        assertTrue(c.redo().ok)
        assertTrue(c.resetToOriginal().ok)
        assertFalse(c.hasChanges)
        assertTrue(c.undo().ok)
        assertEquals(before + 50.0, c.curve[2], 1e-9)
    }

    @Test
    fun curveOutOfRangeAndLargeStepBehavior() {
        val c = CurveEditorSession(Simulation.idleTargetRpm())
        c.select(0)
        val rejected = c.setSelected(9000.0)
        assertFalse(rejected.ok)
        assertFalse(c.hasChanges)

        c.select(3)
        c.setSelected(c.curve[3] + 500.0)
        assertTrue(c.warnings().isNotEmpty())
    }

    @Test
    fun curveRestoreRequiresSameAxis() {
        val c = CurveEditorSession(Simulation.idleTargetRpm())
        val modified = Simulation.idleTargetRpm().withValue(1, 1650.0)
        assertTrue(c.restore(modified).ok)
        assertEquals(1650.0, c.curve[1], 1e-9)

        val other = com.ecustudio.core.table.Curve1D.create(
            "lain", "x", "rpm", listOf(0.0, 10.0), listOf(1000.0, 1100.0), 800.0, 3000.0, 0
        )
        assertFalse(c.restore(other).ok)
    }

    @Test
    fun curveHistoryIsBoundedAndKeepsOriginal() {
        val c = CurveEditorSession(Simulation.idleTargetRpm(), maxVersions = 3)
        c.select(0)
        for (i in 1..6) c.setSelected(1900.0 - i)
        assertTrue(c.labels.size <= 3)
        assertEquals("Original", c.labels.first())
        assertEquals(1894.0, c.curve[0], 1e-9)
    }

    // ----- LiveBuffer -----

    @Test
    fun liveBufferKeepsOnlyLatestSamples() {
        val b = LiveBuffer(capacity = 3)
        assertNull(b.latest())
        for (t in 1..5) b.append(LiveSample(t.toLong(), mapOf("rpm" to t * 1000.0)))
        assertEquals(3, b.size)
        assertEquals(listOf(3000.0, 4000.0, 5000.0), b.series("rpm"))
        assertEquals(5L, b.latest()?.timeMs)
        assertTrue(b.series("tidak-ada").isEmpty())
        b.clear()
        assertEquals(0, b.size)
        assertFailsWith<IllegalArgumentException> { LiveBuffer(0) }
    }

    // ----- FeatureBoard -----

    private fun state(rows: List<com.ecustudio.core.profile.FeatureRow>, name: String): FeatureState =
        rows.first { it.name == name }.state

    @Test
    fun featureBoardWithoutProfileMarksHardwareAndEditorHonestly() {
        val rows = FeatureBoard.rows(null)
        assertEquals(rows.size, rows.map { it.name }.toSet().size)
        assertEquals(FeatureState.IMPLEMENTED, state(rows, "Mapping Fuel / Ignition / AFR (tabel aplikasi)"))
        assertEquals(FeatureState.IMPLEMENTED, state(rows, "Backup & Restore file ECU"))
        assertEquals(FeatureState.UNSUPPORTED, state(rows, "ECU File Editor (biner)"))
        assertEquals(FeatureState.HARDWARE_PENDING, state(rows, "ECU Identification / Scanner"))
        assertEquals(FeatureState.HARDWARE_PENDING, state(rows, "DTC Scanner"))
        assertEquals(FeatureState.UNSUPPORTED, state(rows, "ECU Flashing"))
    }

    @Test
    fun featureBoardSeparatesSimulationFromRealFeatures() {
        val rows = FeatureBoard.rows(null)
        for (name in listOf("RPM Tester + Tachometer", "Live Data — SIMULASI", "Data Logging (CSV)", "Dyno Analysis (analisis sesi dari log)")) {
            assertEquals(FeatureState.SIMULATION, state(rows, name), name)
        }
        assertEquals(FeatureState.UNSUPPORTED, state(rows, "Pengukuran daya / torsi (dyno asli)"))
        assertEquals(FeatureState.UNSUPPORTED, state(rows, "Bluetooth Low Energy (BLE)"))
        assertEquals(FeatureState.UNSUPPORTED, state(rows, "Adapter USB berchip FTDI / CH34x / CP210x"))
        assertEquals(FeatureState.HARDWARE_PENDING, state(rows, "ECU Connection (jalur adapter)"))
        assertEquals(FeatureState.IMPLEMENTED, state(rows, "Analisis Log: putar ulang, bandingkan, catatan, ekspor laporan"))
    }

    @Test
    fun featureBoardForUnverifiedVarioNeverClaimsHardwareFeatures() {
        for (p in VarioCatalog.profiles) {
            val rows = FeatureBoard.rows(p)
            assertEquals(FeatureState.UNSUPPORTED, state(rows, "ECU File Editor (biner)"), p.id)
            assertEquals(FeatureState.UNSUPPORTED, state(rows, "ECU Flashing"), p.id)
            for (name in listOf("ECU Identification / Scanner", "Live Data ECU asli", "DTC Scanner")) {
                assertEquals(FeatureState.HARDWARE_PENDING, state(rows, name), "${p.id}: $name")
            }
        }
    }

    @Test
    fun featureBoardNeverMarksUnbuiltFeaturesImplementedAtAnyLevel() {
        val tuning = listOf(
            "IACV / ISC Calibration", "Injector Calibration", "TPS Calibration", "RPM Limiter / Rev Limiter",
            "Acceleration Enrichment", "Deceleration Fuel Cut", "Temperature Correction", "Sensor Calibration"
        )
        for (level in CompatibilityStatus.entries) {
            val rows = FeatureBoard.rows(TestData.syntheticProfile(level))
            assertEquals(FeatureState.UNSUPPORTED, state(rows, "ECU Flashing"), level.name)
            for (name in tuning) {
                assertEquals(FeatureState.HARDWARE_PENDING, state(rows, name), "$level: $name")
            }
            for (name in listOf("ECU Identification / Scanner", "Live Data ECU asli", "DTC Scanner", "ECU Connection (jalur adapter)")) {
                assertEquals(FeatureState.HARDWARE_PENDING, state(rows, name), "$level: $name")
            }
        }
    }

    @Test
    fun featureBoardOpensFileEditorAtFileVerifiedButHardwareStaysPending() {
        val file = FeatureBoard.rows(TestData.syntheticProfile(CompatibilityStatus.FILE_VERIFIED))
        assertEquals(FeatureState.IMPLEMENTED, state(file, "ECU File Editor (biner)"))
        assertEquals(FeatureState.HARDWARE_PENDING, state(file, "ECU Identification / Scanner"))

        val hw = FeatureBoard.rows(TestData.syntheticProfile(CompatibilityStatus.HW_READ_VERIFIED))
        val ident = hw.first { it.name == "ECU Identification / Scanner" }
        assertEquals(FeatureState.HARDWARE_PENDING, ident.state)
        assertTrue(ident.detail.contains("belum diimplementasikan"))
    }

    // ----- HexDump.parse -----

    @Test
    fun hexParseAcceptsSeparatorsAndPrefixes() {
        assertContentEquals(byteArrayOf(0x55, 0xAA.toByte()), HexDump.parse("55 AA"))
        assertContentEquals(byteArrayOf(0x10, 0xFF.toByte()), HexDump.parse("0x10,ff"))
        assertContentEquals(byteArrayOf(0x01, 0x02, 0x03), HexDump.parse(" 010203 "))
    }

    @Test
    fun hexParseRejectsInvalidInput() {
        assertNull(HexDump.parse(""))
        assertNull(HexDump.parse("   "))
        assertNull(HexDump.parse("5"))
        assertNull(HexDump.parse("55 A"))
        assertNull(HexDump.parse("GG"))
        assertNull(HexDump.parse("12 3z"))
    }

    @Test
    fun hexParseOffset() {
        assertEquals(16, HexDump.parseOffset("0x10"))
        assertEquals(16, HexDump.parseOffset("16"))
        assertEquals(0, HexDump.parseOffset(" 0 "))
        assertNull(HexDump.parseOffset("-1"))
        assertNull(HexDump.parseOffset("zz"))
        assertNull(HexDump.parseOffset("0x"))
        assertNull(HexDump.parseOffset(""))
    }
}
