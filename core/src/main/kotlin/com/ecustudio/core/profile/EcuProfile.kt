package com.ecustudio.core.profile

import com.ecustudio.core.checksum.ChecksumSpec
import com.ecustudio.core.checksum.Hashing

data class ParameterDef(
    val id: String,
    val name: String,
    val unit: String,
    val min: Double,
    val max: Double,
    val fileOffset: Int?
) {
    init {
        require(id.isNotBlank()) { "id parameter kosong." }
        require(min < max) { "Batas parameter $id tidak valid." }
        require(fileOffset == null || fileOffset >= 0) { "Offset parameter $id negatif." }
    }
}

/** Catatan bukti naiknya level kompatibilitas. */
data class VerificationRecord(
    val level: CompatibilityStatus,
    val evidenceSha256: String?,
    val note: String,
    val verifiedBy: String,
    val dateIso: String
) {
    init {
        require(level != CompatibilityStatus.UNSUPPORTED) { "UNSUPPORTED bukan hasil verifikasi." }
        require(note.isNotBlank()) { "Catatan verifikasi wajib diisi." }
        require(verifiedBy.isNotBlank()) { "Nama pemverifikasi wajib diisi." }
        require(dateIso.isNotBlank()) { "Tanggal verifikasi wajib diisi." }
        if (level.level >= CompatibilityStatus.FILE_VERIFIED.level) {
            require(evidenceSha256 != null && Hashing.isSha256Hex(evidenceSha256)) {
                "Level ${level.name} wajib menyertakan SHA-256 bukti (dump atau log komunikasi)."
            }
        }
    }
}

/**
 * Profil sebuah ECU. Semua field teknis nullable: null berarti BELUM DIVERIFIKASI,
 * bukan "tidak ada". Tidak ada nilai bawaan untuk alamat memori, protokol, atau checksum.
 */
data class EcuProfile(
    val id: String,
    val manufacturer: String,
    val model: String,
    val variant: String? = null,
    val years: String? = null,
    val ecuType: String? = null,
    val partNumber: String? = null,
    val protocol: String? = null,
    val fileFormat: String? = null,
    val readableParams: List<ParameterDef> = emptyList(),
    val writableParams: List<ParameterDef> = emptyList(),
    val expectedFileSize: Int? = null,
    val checksum: ChecksumSpec? = null,
    val verifications: List<VerificationRecord> = emptyList(),
    val notes: String? = null
) {
    init {
        require(ID_REGEX.matches(id)) { "id profil harus huruf kecil/angka/titik/strip/garis bawah: $id" }
        require(manufacturer.isNotBlank()) { "Pabrikan kosong." }
        require(model.isNotBlank()) { "Model kosong." }
        require(expectedFileSize == null || expectedFileSize > 0) { "Ukuran file yang diharapkan tidak valid." }
    }

    val displayName: String get() = listOfNotNull(manufacturer, model, variant).joinToString(" ")

    /** Level tertinggi yang punya rantai bukti tanpa celah, mulai dari IDENTIFIED. */
    val status: CompatibilityStatus
        get() {
            var reached = CompatibilityStatus.UNSUPPORTED
            for (s in CompatibilityStatus.entries.drop(1)) {
                if (verifications.any { it.level == s }) reached = s else break
            }
            return reached
        }

    /** Menambah bukti verifikasi. Level tidak boleh dilompati dan prasyarat data harus lengkap. */
    fun withVerification(record: VerificationRecord): EcuProfile {
        val next = status.next()
            ?: throw IllegalArgumentException("Profil sudah di level tertinggi.")
        require(record.level == next) {
            "Level berikutnya harus ${next.name}, bukan ${record.level.name}; level tidak boleh dilompati."
        }
        when (record.level) {
            CompatibilityStatus.IDENTIFIED ->
                require(ecuType != null || partNumber != null) { "IDENTIFIED butuh tipe ECU atau nomor part." }
            CompatibilityStatus.FILE_VERIFIED ->
                require(fileFormat != null && expectedFileSize != null) { "FILE_VERIFIED butuh format dan ukuran file terverifikasi." }
            CompatibilityStatus.HW_READ_VERIFIED ->
                require(protocol != null) { "HW_READ_VERIFIED butuh protokol terverifikasi." }
            CompatibilityStatus.HW_WRITE_VERIFIED ->
                require(protocol != null && checksum != null) { "HW_WRITE_VERIFIED butuh protokol dan checksum terverifikasi." }
            CompatibilityStatus.UNSUPPORTED -> Unit
        }
        return copy(verifications = verifications + record)
    }

    companion object {
        private val ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]*$")

        fun slug(text: String): String =
            text.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
    }
}
