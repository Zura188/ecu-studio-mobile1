package com.ecustudio.core.files

import com.ecustudio.core.checksum.Checksums
import com.ecustudio.core.profile.EcuProfile

sealed interface EditResult {
    class Ok(val bytes: ByteArray) : EditResult
    data class Rejected(val reason: String) : EditResult
}

/**
 * Editor byte untuk salinan kerja file ECU. Hanya berjalan bila [FileCompatibility] menyatakan
 * file KOMPATIBEL dengan profil terverifikasi (ukuran dan checksum cocok). Wilayah penyimpanan
 * checksum tidak boleh diedit manual; checksum dihitung ulang otomatis. Input tidak pernah diubah.
 */
object EcuFileEditor {
    fun patch(bytes: ByteArray, profile: EcuProfile?, offset: Int, patch: ByteArray): EditResult {
        val check = FileCompatibility.check(bytes, profile)
        if (!check.editAllowed) return EditResult.Rejected(check.summary)
        val spec = profile?.checksum ?: return EditResult.Rejected("Profil tidak punya spesifikasi checksum.")
        if (patch.isEmpty()) return EditResult.Rejected("Tidak ada byte untuk ditulis.")
        if (offset < 0 || offset.toLong() + patch.size > bytes.size) {
            return EditResult.Rejected("Rentang edit berada di luar file (${bytes.size} byte).")
        }
        val end = offset + patch.size
        val storeEnd = spec.storeOffset + spec.storeSizeBytes
        if (offset < storeEnd && end > spec.storeOffset) {
            return EditResult.Rejected("Wilayah checksum dihitung otomatis dan tidak boleh diedit manual.")
        }
        val out = bytes.copyOf()
        patch.copyInto(out, offset)
        return EditResult.Ok(Checksums.recompute(out, spec))
    }
}
