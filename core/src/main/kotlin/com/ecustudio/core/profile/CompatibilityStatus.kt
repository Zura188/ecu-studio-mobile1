package com.ecustudio.core.profile

/**
 * Tangga status kompatibilitas. Status NAIK hanya dengan bukti dan tidak boleh melompat level.
 * Status tidak disimpan sebagai nilai bebas: ia dihitung dari daftar VerificationRecord pada profil.
 */
enum class CompatibilityStatus(val level: Int, val label: String) {
    UNSUPPORTED(0, "Belum didukung"),
    IDENTIFIED(1, "Teridentifikasi"),
    FILE_VERIFIED(2, "File terverifikasi"),
    HW_READ_VERIFIED(3, "Baca hardware terverifikasi"),
    HW_WRITE_VERIFIED(4, "Tulis hardware terverifikasi");

    fun next(): CompatibilityStatus? = entries.getOrNull(ordinal + 1)
}

/** Fitur aplikasi beserta status minimum profil yang dibutuhkan. */
enum class Feature(val label: String, val required: CompatibilityStatus) {
    FILE_MAP_EDIT("Edit mapping pada file ECU", CompatibilityStatus.FILE_VERIFIED),
    HW_READ("Baca ECU lewat hardware", CompatibilityStatus.HW_READ_VERIFIED),
    LIVE_DATA_REAL("Live data ECU asli", CompatibilityStatus.HW_READ_VERIFIED),
    DTC_REAL("DTC ECU asli", CompatibilityStatus.HW_READ_VERIFIED),
    FLASH("Tulis/flash ke ECU", CompatibilityStatus.HW_WRITE_VERIFIED)
}

/** Kebijakan build. Flashing belum diimplementasikan, jadi tidak ada jalur kode yang bisa menulis ke ECU. */
object BuildPolicy {
    const val FLASHING_IMPLEMENTED: Boolean = false

    /**
     * Pembacaan data langsung (RPM dan sensor lain) dari ECU asli. Belum ada protokol ECU yang diimplementasikan
     * atau diverifikasi, jadi tidak ada jalur kode yang bisa menghasilkan RPM ECU. Tetap false sampai ada.
     */
    const val ECU_LIVE_READ_IMPLEMENTED: Boolean = false
}

data class GateResult(val allowed: Boolean, val reason: String)

object FeatureGate {
    fun check(profile: EcuProfile?, feature: Feature): GateResult {
        if (feature == Feature.FLASH && !BuildPolicy.FLASHING_IMPLEMENTED) {
            return GateResult(false, "Flashing belum diimplementasikan pada build ini (menunggu protokol, checksum, dan uji hardware).")
        }
        if (profile == null) {
            return GateResult(false, "Pilih profil ECU terlebih dahulu.")
        }
        if (profile.status.level < feature.required.level) {
            return GateResult(
                false,
                "${feature.label} membutuhkan status \"${feature.required.label}\"; profil ${profile.displayName} saat ini \"${profile.status.label}\"."
            )
        }
        if (feature == Feature.FLASH && (profile.checksum == null || profile.protocol == null)) {
            return GateResult(false, "Flashing membutuhkan protokol dan spesifikasi checksum terverifikasi.")
        }
        return GateResult(true, "Diizinkan.")
    }
}
