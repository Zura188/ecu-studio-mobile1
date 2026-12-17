package com.ecustudio.core

import com.ecustudio.core.checksum.ChecksumAlgorithm
import com.ecustudio.core.checksum.ChecksumResult
import com.ecustudio.core.checksum.ChecksumSpec
import com.ecustudio.core.checksum.Checksums
import com.ecustudio.core.checksum.Hashing
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ChecksumTest {
    private val vector = "123456789".toByteArray(Charsets.US_ASCII)

    @Test
    fun crc16CcittFalseKnownVector() {
        assertEquals(0x29B1L, Checksums.compute(ChecksumAlgorithm.CRC16_CCITT_FALSE, vector, 0, vector.size))
    }

    @Test
    fun crc32KnownVector() {
        assertEquals(0xCBF43926L, Checksums.compute(ChecksumAlgorithm.CRC32, vector, 0, vector.size))
    }

    @Test
    fun sumAndXor() {
        val d = byteArrayOf(0xFF.toByte(), 0x02, 0x03)
        assertEquals(0x104L and 0xFFL, Checksums.compute(ChecksumAlgorithm.SUM8, d, 0, 3))
        assertEquals(0x104L, Checksums.compute(ChecksumAlgorithm.SUM16, d, 0, 3))
        assertEquals(0xFFL xor 2L xor 3L, Checksums.compute(ChecksumAlgorithm.XOR8, d, 0, 3))
    }

    @Test
    fun sha256KnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Hashing.sha256Hex("abc".toByteArray())
        )
        assertTrue(Hashing.isSha256Hex(Hashing.sha256Hex(ByteArray(0))))
        assertFalse(Hashing.isSha256Hex("../etc/passwd"))
    }

    @Test
    fun verifyDetectsMismatchThenRecomputeFixesWithoutMutatingInput() {
        val spec = ChecksumSpec(ChecksumAlgorithm.SUM16, 0, 6, 6, 2, true, "uji")
        val data = byteArrayOf(1, 2, 3, 4, 5, 6, 0, 0)
        val mismatch = assertIs<ChecksumResult.Mismatch>(Checksums.verify(data, spec))
        assertEquals(0L, mismatch.stored)
        assertEquals(21L, mismatch.computed)

        val fixed = Checksums.recompute(data, spec)
        assertEquals(0.toByte(), data[6])
        assertEquals(21.toByte(), fixed[6])
        assertIs<ChecksumResult.Valid>(Checksums.verify(fixed, spec))
    }

    @Test
    fun bigEndianStorage() {
        val spec = ChecksumSpec(ChecksumAlgorithm.CRC16_CCITT_FALSE, 0, 9, 9, 2, false, "uji")
        val data = vector + byteArrayOf(0, 0)
        val fixed = Checksums.recompute(data, spec)
        assertContentEquals(byteArrayOf(0x29, 0xB1.toByte()), fixed.copyOfRange(9, 11))
        assertIs<ChecksumResult.Valid>(Checksums.verify(fixed, spec))
    }

    @Test
    fun outOfBoundsIsReportedNotThrown() {
        val spec = ChecksumSpec(ChecksumAlgorithm.SUM8, 0, 100, 100, 1, true, "uji")
        assertIs<ChecksumResult.OutOfBounds>(Checksums.verify(ByteArray(8), spec))
    }

    @Test
    fun specWithoutEvidenceIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ChecksumSpec(ChecksumAlgorithm.SUM8, 0, 4, 4, 1, true, "  ")
        }
    }

    @Test
    fun specWithStoreInsideRangeIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ChecksumSpec(ChecksumAlgorithm.SUM8, 0, 10, 5, 1, true, "uji")
        }
    }

    @Test
    fun specWithWrongStoreSizeIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ChecksumSpec(ChecksumAlgorithm.CRC32, 0, 10, 10, 2, true, "uji")
        }
    }
}
