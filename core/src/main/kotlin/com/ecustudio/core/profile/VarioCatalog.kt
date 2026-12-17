package com.ecustudio.core.profile

/**
 * Katalog NAMA kendaraan Honda Vario injeksi sesuai daftar target proyek.
 * Ini hanya daftar entri: tahun, tipe ECU, nomor part, protokol, format file, dan checksum
 * sengaja dibiarkan null karena BELUM ada verifikasi. Semua entri berstatus UNSUPPORTED.
 */
object VarioCatalog {
    private const val NOTE =
        "Entri katalog dari daftar target proyek. Belum ada data teknis terverifikasi (tipe ECU, protokol, format file, checksum)."

    private fun vario(id: String, model: String, variant: String?) = EcuProfile(
        id = id,
        manufacturer = "Honda",
        model = model,
        variant = variant,
        notes = NOTE
    )

    val profiles: List<EcuProfile> = listOf(
        vario("honda-vario-125-led-old-non-iss", "Vario 125 LED", "Old Non-ISS"),
        vario("honda-vario-125-led-old-iss", "Vario 125 LED", "Old ISS"),
        vario("honda-vario-150-led-old", "Vario 150 LED", "Old"),
        vario("honda-vario-110-fi", "Vario 110 FI", null),
        vario("honda-vario-125-fi", "Vario 125 FI", null),
        vario("honda-vario-150", "Vario 150", null),
        vario("honda-vario-125-led-next", "Vario 125 LED", "Generasi berikutnya"),
        vario("honda-vario-150-led-next", "Vario 150 LED", "Generasi berikutnya"),
        vario("honda-vario-160", "Vario 160", null)
    )
}
