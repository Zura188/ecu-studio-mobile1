package com.ecustudio.core

import com.ecustudio.core.checksum.ChecksumResult
import com.ecustudio.core.checksum.Checksums
import com.ecustudio.core.files.EcuFileEditor
import com.ecustudio.core.files.EditResult
import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.VarioCatalog
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class EditorTest {
    private val profile = TestData.syntheticProfile(CompatibilityStatus.FILE_VERIFIED)

    @Test
    fun patchWritesBytesAndRecomputesChecksumWithoutMutatingInput() {
        val original = TestData.validFile()
        val snapshot = original.copyOf()
        val ok = assertIs<EditResult.Ok>(EcuFileEditor.patch(original, profile, 3, byteArrayOf(0x55)))
        assertContentEquals(snapshot, original)
        assertEquals(0x55.toByte(), ok.bytes[3])
        assertIs<ChecksumResult.Valid>(Checksums.verify(ok.bytes, TestData.checksumSpec()))
        assertEquals(snapshot.size, ok.bytes.size)
    }

    @Test
    fun patchRejectsChecksumRegionAndOutOfBounds() {
        val f = TestData.validFile()
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(f, profile, 12, byteArrayOf(1)))
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(f, profile, 10, byteArrayOf(1, 2, 3)))
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(f, profile, 15, byteArrayOf(1, 2)))
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(f, profile, -1, byteArrayOf(1)))
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(f, profile, 2, ByteArray(0)))
    }

    @Test
    fun patchRejectedWhenProfileIsNotVerifiedOrFileInvalid() {
        val f = TestData.validFile()
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(f, null, 3, byteArrayOf(1)))
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(f, VarioCatalog.profiles.first(), 3, byteArrayOf(1)))
        val identOnly = TestData.syntheticProfile(CompatibilityStatus.IDENTIFIED)
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(f, identOnly, 3, byteArrayOf(1)))

        val broken = f.copyOf().also { it[0] = (it[0] + 1).toByte() }
        assertIs<EditResult.Rejected>(EcuFileEditor.patch(broken, profile, 3, byteArrayOf(1)))
    }
}
