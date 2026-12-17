package com.ecustudio.core

import com.ecustudio.core.checksum.Hashing
import com.ecustudio.core.codec.MapCodec
import com.ecustudio.core.codec.MapFormatException
import com.ecustudio.core.codec.MapOrigin
import com.ecustudio.core.files.EcuFileManager
import com.ecustudio.core.files.FileCheck
import com.ecustudio.core.files.FileCompatibility
import com.ecustudio.core.files.FileOrigin
import com.ecustudio.core.files.HexDump
import com.ecustudio.core.files.ImportResult
import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.VarioCatalog
import com.ecustudio.core.sim.Simulation
import org.junit.Test
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CodecAndFilesTest {

    // ----- MapCodec -----

    @Test
    fun codecRoundTripKeepsTableAndOrigin() {
        for (t in Simulation.tables()) {
            val decoded = MapCodec.decode(MapCodec.encode(t, MapOrigin.SIMULASI))
            assertEquals(t, decoded.table)
            assertEquals(MapOrigin.SIMULASI, decoded.origin)
        }
    }

    @Test
    fun codecAcceptsWindowsLineEndings() {
        val t = Simulation.fuelCorrection()
        val text = MapCodec.encode(t, MapOrigin.USER).replace("\n", "\r\n")
        assertEquals(t, MapCodec.decode(text).table)
    }

    @Test
    fun codecDetectsTamperedFile() {
        val text = MapCodec.encode(Simulation.fuelCorrection(), MapOrigin.SIMULASI)
        val tampered = text.replace("rpm: 1000.0", "rpm: 1001.0")
        assertFailsWith<MapFormatException> { MapCodec.decode(tampered) }
    }

    @Test
    fun codecRejectsMissingChecksumAndGarbage() {
        assertFailsWith<MapFormatException> { MapCodec.decode("hello") }
        val noSha = MapCodec.encode(Simulation.fuelCorrection(), MapOrigin.USER).substringBefore("sha256: ")
        assertFailsWith<MapFormatException> { MapCodec.decode(noSha) }
    }

    private fun signed(body: String) = body + "sha256: " + Hashing.sha256Hex(body.toByteArray(Charsets.UTF_8)) + "\n"

    private val validBody = "ECUSTUDIO-MAP 1\norigin: USER\nname: x\nkind: FUEL\nunit: %\nload_label: TPS %\n" +
        "decimals: 1\nmin: 0.0\nmax: 10.0\nrpm: 1000.0,2000.0\nload: 0.0,100.0\nrow: 1.0,2.0\nrow: 3.0,9.0\n"

    @Test
    fun codecAcceptsHandWrittenValidFileWithUserOrigin() {
        val d = MapCodec.decode(signed(validBody))
        assertEquals(MapOrigin.USER, d.origin)
        assertEquals(9.0, d.table[1, 1])
    }

    @Test
    fun codecRejectsValidChecksumButOutOfRangeValue() {
        assertFailsWith<MapFormatException> { MapCodec.decode(signed(validBody.replace("3.0,9.0", "3.0,99.0"))) }
    }

    @Test
    fun codecRejectsWrongRowCountAndBadNumbers() {
        assertFailsWith<MapFormatException> { MapCodec.decode(signed(validBody.replace("row: 3.0,9.0\n", ""))) }
        assertFailsWith<MapFormatException> { MapCodec.decode(signed(validBody.replace("1.0,2.0", "1.0,abc"))) }
        assertFailsWith<MapFormatException> { MapCodec.decode(signed(validBody.replace("kind: FUEL", "kind: NGAWUR"))) }
    }

    // ----- EcuFileManager -----

    private fun bytes(n: Int, seed: Int = 1) = ByteArray(n) { ((it * 7 + seed) and 0xFF).toByte() }

    @Test
    fun importStoresOriginalNamedByHashAndPersists() = TestData.withTempDir { dir ->
        var now = 1000L
        val fm = EcuFileManager(dir) { now++ }
        val data = bytes(64)
        val r = assertIs<ImportResult.Imported>(fm.import("dump.bin", data))
        assertEquals(Hashing.sha256Hex(data), r.record.sha256)
        assertTrue(File(dir, "originals/${r.record.sha256}.bin").exists())
        assertContentEquals(data, fm.readOriginalVerified(r.record.sha256))

        val again = EcuFileManager(dir)
        assertEquals(1, again.list().size)
        assertEquals("dump.bin", again.list()[0].displayName)
    }

    @Test
    fun duplicateEmptyAndHugeAreHandled() = TestData.withTempDir { dir ->
        val fm = EcuFileManager(dir)
        assertIs<ImportResult.Rejected>(fm.import("kosong.bin", ByteArray(0)))
        val data = bytes(32)
        assertIs<ImportResult.Imported>(fm.import("a.bin", data))
        assertIs<ImportResult.Duplicate>(fm.import("b.bin", data))
        assertEquals(1, fm.list().size)
    }

    @Test
    fun simulationOriginIsRecorded() = TestData.withTempDir { dir ->
        val fm = EcuFileManager(dir)
        val r = assertIs<ImportResult.Imported>(fm.import("SIM_dummy.bin", Simulation.dummyFileBytes(), FileOrigin.SIMULATION))
        assertEquals(FileOrigin.SIMULATION, r.record.origin)
        assertEquals(FileOrigin.SIMULATION, fm.get(r.record.sha256)?.origin)
    }

    @Test
    fun displayNameIsSanitized() = TestData.withTempDir { dir ->
        val fm = EcuFileManager(dir)
        val r = assertIs<ImportResult.Imported>(fm.import("../evil\u0001name.bin", bytes(8)))
        assertFalse(r.record.displayName.contains('/'))
        assertFalse(r.record.displayName.any { it < ' ' })
    }

    @Test
    fun listIsNewestFirst() = TestData.withTempDir { dir ->
        var now = 0L
        val fm = EcuFileManager(dir) { now += 10; now }
        fm.import("pertama.bin", bytes(8, 1))
        fm.import("kedua.bin", bytes(8, 2))
        assertEquals(listOf("kedua.bin", "pertama.bin"), fm.list().map { it.displayName })
    }

    @Test
    fun workingCopyFlowAndRestore() = TestData.withTempDir { dir ->
        val fm = EcuFileManager(dir)
        val data = bytes(64)
        val sha = (fm.import("a.bin", data) as ImportResult.Imported).record.sha256

        assertNull(fm.readWorkingCopy(sha))
        assertTrue(fm.createWorkingCopy(sha).ok)
        assertContentEquals(data, fm.readWorkingCopy(sha))
        assertFalse(fm.verify(sha).workingDiffersFromOriginal)

        val edited = data.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertTrue(fm.saveWorkingCopy(sha, edited).ok)
        assertTrue(fm.verify(sha).workingDiffersFromOriginal)
        assertContentEquals(data, fm.readOriginalVerified(sha))

        assertTrue(fm.restoreWorkingCopy(sha).ok)
        assertFalse(fm.verify(sha).workingDiffersFromOriginal)
        assertContentEquals(data, fm.readWorkingCopy(sha))
    }

    @Test
    fun saveRejectsWrongSizeAndUnknownFile() = TestData.withTempDir { dir ->
        val fm = EcuFileManager(dir)
        val sha = (fm.import("a.bin", bytes(64)) as ImportResult.Imported).record.sha256
        fm.createWorkingCopy(sha)
        assertFalse(fm.saveWorkingCopy(sha, bytes(63)).ok)
        assertFalse(fm.saveWorkingCopy(Hashing.sha256Hex(bytes(5)), bytes(5)).ok)
        assertFailsWith<IllegalArgumentException> { fm.verify("../../etc/passwd") }
        Unit // Pastikan method @Test mengembalikan Unit untuk JUnit 4.
    }

    @Test
    fun corruptedOriginalIsDetectedAndBlocksWorkingCopy() = TestData.withTempDir { dir ->
        val fm = EcuFileManager(dir)
        val sha = (fm.import("a.bin", bytes(64)) as ImportResult.Imported).record.sha256
        val orig = File(dir, "originals/$sha.bin")
        orig.setWritable(true)
        orig.writeBytes(bytes(64, 99))

        val rep = fm.verify(sha)
        assertTrue(rep.originalPresent)
        assertFalse(rep.originalHashMatches)
        assertFalse(rep.originalHealthy)
        assertNull(fm.readOriginalVerified(sha))
        assertFalse(fm.createWorkingCopy(sha).ok)
        assertFalse(fm.restoreWorkingCopy(sha).ok)
    }

    // ----- FileCompatibility & HexDump -----

    @Test
    fun noProfileOrUnverifiedProfileLocksEditing() {
        val f = TestData.validFile()
        assertIs<FileCheck.NoProfile>(FileCompatibility.check(f, null))
        val vario = FileCompatibility.check(f, VarioCatalog.profiles.first())
        assertIs<FileCheck.ProfileNotVerified>(vario)
        assertFalse(vario.editAllowed)
        val ident = FileCompatibility.check(f, TestData.syntheticProfile(CompatibilityStatus.IDENTIFIED))
        assertIs<FileCheck.ProfileNotVerified>(ident)
    }

    @Test
    fun verifiedProfileChecksSizeAndChecksum() {
        val p = TestData.syntheticProfile(CompatibilityStatus.FILE_VERIFIED)
        val ok = FileCompatibility.check(TestData.validFile(), p)
        assertIs<FileCheck.Compatible>(ok)
        assertTrue(ok.editAllowed)

        assertIs<FileCheck.SizeMismatch>(FileCompatibility.check(ByteArray(20), p))

        val bad = TestData.validFile().also { it[0] = (it[0] + 1).toByte() }
        val r = FileCompatibility.check(bad, p)
        assertIs<FileCheck.ChecksumInvalid>(r)
        assertFalse(r.editAllowed)
    }

    @Test
    fun missingChecksumSpecBlocksEditEvenWhenSizeMatches() {
        val p = TestData.syntheticProfile(CompatibilityStatus.FILE_VERIFIED, withChecksum = false)
        val r = FileCompatibility.check(TestData.validFile(), p)
        assertIs<FileCheck.ChecksumUnavailable>(r)
        assertFalse(r.editAllowed)
    }

    @Test
    fun hexDumpFormatsOffsetsBytesAndAscii() {
        val d = HexDump.format("ABC".toByteArray() + byteArrayOf(0, 0xFF.toByte()), 0, 16)
        assertTrue(d.startsWith("00000000  41 42 43 00 FF"))
        assertTrue(d.trimEnd().endsWith("ABC.."))
        assertNotNull(d.lines().firstOrNull())
        assertFailsWith<IllegalArgumentException> { HexDump.format(ByteArray(2), 5) }
        Unit // Pastikan method @Test mengembalikan Unit untuk JUnit 4.
    }
}
