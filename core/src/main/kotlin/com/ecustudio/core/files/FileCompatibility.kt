package com.ecustudio.core.files

import com.ecustudio.core.checksum.ChecksumResult
import com.ecustudio.core.checksum.Checksums
import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.EcuProfile

/** Hasil pemeriksaan kecocokan file dengan sebuah profil. Pengeditan hanya boleh bila [Compatible]. */
sealed interface FileCheck {
    val summary: String
    val editAllowed: Boolean

    data object NoProfile : FileCheck {
        override val summary = "Belum ada profil dipilih: file hanya bisa dilihat (hex), tidak bisa diedit."
        override val editAllowed = false
    }

    data class ProfileNotVerified(val status: CompatibilityStatus) : FileCheck {
        override val summary = "Profil berstatus \"${status.label}\": format file belum terverifikasi, kecocokan tidak bisa dinilai. Pengeditan dikunci."
        override val editAllowed = false
    }

    data class SizeMismatch(val expected: Int, val actual: Int) : FileCheck {
        override val summary = "Ukuran file $actual byte, profil mengharapkan $expected byte: file tidak kompatibel atau rusak."
        override val editAllowed = false
    }

    data object ChecksumUnavailable : FileCheck {
        override val summary = "Profil belum punya spesifikasi checksum terverifikasi: integritas file tidak bisa divalidasi. Pengeditan dikunci."
        override val editAllowed = false
    }

    data class ChecksumInvalid(val detail: String) : FileCheck {
        override val summary = "Validasi checksum gagal: $detail"
        override val editAllowed = false
    }

    data object Compatible : FileCheck {
        override val summary = "Ukuran dan checksum sesuai profil terverifikasi."
        override val editAllowed = true
    }
}

object FileCompatibility {
    fun check(bytes: ByteArray, profile: EcuProfile?): FileCheck {
        if (profile == null) return FileCheck.NoProfile
        if (profile.status.level < CompatibilityStatus.FILE_VERIFIED.level) {
            return FileCheck.ProfileNotVerified(profile.status)
        }
        val expected = profile.expectedFileSize
        if (expected == null || expected != bytes.size) {
            return FileCheck.SizeMismatch(expected ?: -1, bytes.size)
        }
        val spec = profile.checksum ?: return FileCheck.ChecksumUnavailable
        return when (val r = Checksums.verify(bytes, spec)) {
            is ChecksumResult.Valid -> FileCheck.Compatible
            is ChecksumResult.Mismatch -> FileCheck.ChecksumInvalid("tersimpan ${r.stored}, terhitung ${r.computed}.")
            is ChecksumResult.OutOfBounds -> FileCheck.ChecksumInvalid(r.reason)
        }
    }
}
