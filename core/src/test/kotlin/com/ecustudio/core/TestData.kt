package com.ecustudio.core

import com.ecustudio.core.checksum.ChecksumAlgorithm
import com.ecustudio.core.checksum.ChecksumSpec
import com.ecustudio.core.checksum.Checksums
import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.EcuProfile
import com.ecustudio.core.profile.VerificationRecord
import java.io.File
import java.nio.file.Files

/**
 * DATA UJI UNIT. Seluruh isi di sini sintetis dan BUKAN data ECU asli.
 * Objek ini hanya ada di source set test dan tidak ikut dalam aplikasi.
 */
object TestData {
    const val SHA_A: String = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"

    fun record(level: CompatibilityStatus) = VerificationRecord(
        level = level,
        evidenceSha256 = if (level.level >= CompatibilityStatus.FILE_VERIFIED.level) SHA_A else null,
        note = "catatan uji unit",
        verifiedBy = "unit-test",
        dateIso = "2026-01-01"
    )

    fun checksumSpec() = ChecksumSpec(ChecksumAlgorithm.CRC32, 0, 12, 12, 4, true, "bukti uji unit (sintetis)")

    fun syntheticProfile(level: CompatibilityStatus, withChecksum: Boolean = true): EcuProfile {
        var p = EcuProfile(
            id = "test-synthetic-ecu",
            manufacturer = "TEST",
            model = "Synthetic",
            ecuType = "UNIT-TEST",
            protocol = "TEST-PROTO",
            fileFormat = "TEST-BIN",
            expectedFileSize = 16,
            checksum = if (withChecksum) checksumSpec() else null
        )
        for (s in CompatibilityStatus.entries.drop(1)) {
            if (s.level <= level.level) p = p.withVerification(record(s))
        }
        return p
    }

    /** 16 byte sintetis dengan checksum CRC32 yang benar di byte 12..15. */
    fun validFile(): ByteArray = Checksums.recompute(ByteArray(16) { it.toByte() }, checksumSpec())

    fun <T> withTempDir(block: (File) -> T): T {
        val dir = Files.createTempDirectory("ecu-core-test").toFile()
        try {
            return block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
