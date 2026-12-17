package com.ecustudio.core.profile

enum class FeatureState(val label: String) {
    AVAILABLE("Tersedia"),
    LOCKED("Terkunci"),
    NOT_IMPLEMENTED("Belum diimplementasikan")
}

data class FeatureRow(val name: String, val state: FeatureState, val detail: String)

/**
 * Papan status jujur seluruh fitur yang diminta, dihitung dari profil terpilih.
 * Tidak ada baris yang dianggap berfungsi bila belum benar-benar ada kodenya atau belum terverifikasi.
 */
object FeatureBoard {

    fun rows(profile: EcuProfile?): List<FeatureRow> {
        val rows = ArrayList<FeatureRow>()

        fun add(name: String, state: FeatureState, detail: String) {
            rows.add(FeatureRow(name, state, detail))
        }

        fun hardware(name: String, feature: Feature) {
            val gate = FeatureGate.check(profile, feature)
            if (!gate.allowed) {
                add(name, FeatureState.LOCKED, gate.reason)
            } else {
                add(
                    name, FeatureState.NOT_IMPLEMENTED,
                    "Profil memenuhi syarat, tetapi protocol adapter terverifikasi untuk ECU ini belum diimplementasikan."
                )
            }
        }

        fun needsParams(name: String) {
            add(
                name, FeatureState.NOT_IMPLEMENTED,
                "Membutuhkan definisi parameter ECU terverifikasi (alamat dan satuan). Belum ada untuk profil mana pun."
            )
        }

        add(
            "Mapping Fuel / Ignition / AFR (tabel aplikasi)", FeatureState.AVAILABLE,
            "Edit tabel RPM x beban dengan validasi batas, undo/redo, dan bandingkan. Bekerja pada data SIMULASI dan file .ecumap; belum terhubung ke biner ECU mana pun."
        )
        add(
            "Idle Tuning (kurva target idle)", FeatureState.AVAILABLE,
            "Kurva target RPM idle terhadap suhu mesin dengan peringatan lompatan. Data SIMULASI; belum ditulis ke ECU."
        )
        add(
            "Visualisasi 2D / 3D, Bandingkan, Riwayat", FeatureState.AVAILABLE,
            "Heatmap, grafik 2D per baris, permukaan 3D, perbandingan before/after, dan riwayat versi."
        )
        add(
            "Backup & Restore file ECU", FeatureState.AVAILABLE,
            "Setiap file yang diimpor disimpan sebagai original hanya-baca bernama hash SHA-256; salinan kerja bisa dipulihkan kapan saja."
        )
        add(
            "ECU File Reader (hex)", FeatureState.AVAILABLE,
            "Lihat isi file dalam hex + ASCII dengan navigasi offset."
        )

        val editGate = FeatureGate.check(profile, Feature.FILE_MAP_EDIT)
        if (editGate.allowed) {
            add(
                "ECU File Editor (biner)", FeatureState.AVAILABLE,
                "Edit byte pada salinan kerja dengan checksum dihitung ulang otomatis. Hanya untuk file yang lolos validasi ukuran dan checksum profil."
            )
        } else {
            add("ECU File Editor (biner)", FeatureState.LOCKED, editGate.reason)
        }

        add(
            "Data Logging (CSV)", FeatureState.AVAILABLE,
            "Log CSV dengan header mode (SIMULASI atau ECU) agar tidak tertukar. Saat ini hanya sumber SIMULASI."
        )
        add(
            "Live Data — SIMULASI", FeatureState.AVAILABLE,
            "Data buatan untuk menguji dasbor dan logger. Bukan data ECU."
        )
        add(
            "ECU Connection (jalur adapter)", FeatureState.AVAILABLE,
            "USB OTG (CDC-ACM standar) dan Bluetooth Classic SPP. Belum didukung: BLE serta adapter berchip FTDI/CH34x/CP210x. Jalur adapter terbuka BUKAN berarti ECU terhubung."
        )

        hardware("ECU Identification / Scanner", Feature.HW_READ)
        hardware("Live Data ECU asli", Feature.LIVE_DATA_REAL)
        hardware("DTC Scanner", Feature.DTC_REAL)

        needsParams("IACV / ISC Calibration")
        needsParams("Injector Calibration")
        needsParams("TPS Calibration")
        needsParams("RPM Limiter / Rev Limiter")

        val flash = FeatureGate.check(profile, Feature.FLASH)
        add("ECU Flashing", FeatureState.LOCKED, flash.reason)

        return rows
    }
}
