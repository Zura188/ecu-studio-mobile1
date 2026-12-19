package com.ecustudio.core.profile

/**
 * Status jujur satu fitur.
 *
 * - [IMPLEMENTED]      berfungsi sekarang tanpa hardware, pada data aplikasi/file/log yang nyata (bukan data ECU).
 * - [SIMULATION]       berfungsi, tetapi hanya dengan data SIMULASI buatan aplikasi; tidak pernah dari ECU.
 * - [HARDWARE_PENDING] membutuhkan hardware, protokol, atau verifikasi ECU yang belum ada; belum bisa dipakai.
 * - [UNSUPPORTED]      tidak didukung: oleh kebijakan build, atau karena profil/adapter belum memenuhi syarat.
 */
enum class FeatureState(val label: String) {
    IMPLEMENTED("IMPLEMENTED"),
    SIMULATION("SIMULASI"),
    HARDWARE_PENDING("HARDWARE PENDING"),
    UNSUPPORTED("UNSUPPORTED")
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

        // Fitur yang pada dasarnya membutuhkan ECU asli. Selama profil belum memenuhi syarat, alasan gerbangnya
        // ditampilkan; setelah memenuhi pun tetap HARDWARE_PENDING karena protokol adapter belum ada.
        fun hardware(name: String, feature: Feature) {
            val gate = FeatureGate.check(profile, feature)
            add(
                name, FeatureState.HARDWARE_PENDING,
                if (!gate.allowed) gate.reason
                else "Profil memenuhi syarat, tetapi protocol adapter terverifikasi untuk ECU ini belum diimplementasikan."
            )
        }

        fun needsParams(name: String) {
            add(
                name, FeatureState.HARDWARE_PENDING,
                "Membutuhkan definisi parameter ECU terverifikasi (alamat dan satuan) dan ECU/adapter nyata. Belum ada untuk profil mana pun."
            )
        }

        // ---- Mapping & file
        add(
            "Mapping Fuel / Ignition / AFR (tabel aplikasi)", FeatureState.IMPLEMENTED,
            "Edit tabel RPM x beban dengan validasi batas, undo/redo, dan bandingkan. Bekerja pada tabel SIMULASI dan file .ecumap; belum terhubung ke biner ECU mana pun."
        )
        add(
            "Editor mapping lanjutan: blok, salin/tempel, interpolasi", FeatureState.IMPLEMENTED,
            "Pilih sel dengan ketuk, dua ketukan (Rentang), atau geser jari (Geser blok); baris/kolom/semua/balik pilihan; angka pasti, tambah, persen; salin/tempel blok; interpolasi; haluskan; reset sel terpilih; undo/redo."
        )
        add(
            "Idle Tuning (kurva target idle)", FeatureState.IMPLEMENTED,
            "Kurva target RPM idle terhadap suhu mesin dengan peringatan lompatan. Data SIMULASI/file aplikasi; belum ditulis ke ECU."
        )
        add(
            "Visualisasi 2D / 3D, Bandingkan, Riwayat", FeatureState.IMPLEMENTED,
            "Heatmap, grafik 2D per baris, permukaan 3D, perbandingan before/after, dan riwayat versi."
        )
        add(
            "Backup & Restore file ECU", FeatureState.IMPLEMENTED,
            "Setiap file yang diimpor disimpan sebagai original hanya-baca bernama hash SHA-256; salinan kerja bisa dipulihkan kapan saja."
        )
        add(
            "ECU File Reader (hex)", FeatureState.IMPLEMENTED,
            "Lihat isi file dalam hex + ASCII dengan navigasi offset."
        )

        val editGate = FeatureGate.check(profile, Feature.FILE_MAP_EDIT)
        if (editGate.allowed) {
            add(
                "ECU File Editor (biner)", FeatureState.IMPLEMENTED,
                "Edit byte pada salinan kerja dengan checksum dihitung ulang otomatis. Hanya untuk file yang lolos validasi ukuran dan checksum profil."
            )
        } else {
            add("ECU File Editor (biner)", FeatureState.UNSUPPORTED, editGate.reason)
        }

        // ---- Monitoring, simulasi, log
        add(
            "RPM Tester + Tachometer", FeatureState.SIMULATION,
            "Tachometer melingkar, target, laju naik/turun, limiter penahan, uji sapuan, riwayat. Semua angka buatan pengguna (SIMULASI). RPM ECU ditampilkan terpisah dan saat ini tidak tersedia."
        )
        add(
            "Live Data — SIMULASI", FeatureState.SIMULATION,
            "11 kanal buatan (RPM, TPS, MAP, IAT, ECT, AFR, aki, injector PW/duty, pengapian, beban) dengan status kewajaran sensor. Bukan data ECU."
        )
        add(
            "Data Logging (CSV)", FeatureState.SIMULATION,
            "Log CSV dengan header mode (SIMULASI atau ECU) agar tidak tertukar. Saat ini hanya sumber SIMULASI."
        )
        add(
            "Analisis Log: putar ulang, bandingkan, catatan, ekspor laporan", FeatureState.IMPLEMENTED,
            "Bekerja pada file log yang direkam: putar ulang berskala waktu, statistik kanal, perbandingan dua log, catatan uji, ekspor laporan teks. Log SIMULASI tetap diberi label SIMULASI."
        )
        add(
            "Dyno Analysis (analisis sesi dari log)", FeatureState.SIMULATION,
            "Grafik nilai terhadap RPM dan perbandingan dua sesi dari log. Saat ini hanya log SIMULASI. Tidak ada klaim daya atau torsi."
        )
        add(
            "Pengukuran daya / torsi (dyno asli)", FeatureState.UNSUPPORTED,
            "Aplikasi tidak memiliki sumber pengukuran daya. Tidak ada angka daya atau torsi yang ditampilkan."
        )

        // ---- Koneksi
        add(
            "ECU Connection (jalur adapter)", FeatureState.HARDWARE_PENDING,
            "USB OTG (CDC-ACM standar) dan Bluetooth Classic SPP sudah ada kodenya, tetapi belum diuji pada adapter fisik. Jalur adapter terbuka BUKAN berarti ECU terhubung."
        )
        add(
            "Bluetooth Low Energy (BLE)", FeatureState.UNSUPPORTED,
            "Belum ada driver. Tidak diaktifkan sebelum bisa diuji pada adapter nyata."
        )
        add(
            "Adapter USB berchip FTDI / CH34x / CP210x", FeatureState.UNSUPPORTED,
            "Belum ada driver. Tidak dikirim tanpa uji pada hardware; hanya CDC-ACM standar yang ada."
        )

        // ---- ECU asli
        hardware("ECU Identification / Scanner", Feature.HW_READ)
        hardware("Live Data ECU asli", Feature.LIVE_DATA_REAL)
        hardware("DTC Scanner", Feature.DTC_REAL)

        // ---- Fondasi engine tuning (hanya sesuai kemampuan ECU yang terverifikasi)
        needsParams("IACV / ISC Calibration")
        needsParams("Injector Calibration")
        needsParams("TPS Calibration")
        needsParams("RPM Limiter / Rev Limiter")
        needsParams("Acceleration Enrichment")
        needsParams("Deceleration Fuel Cut")
        needsParams("Temperature Correction")
        needsParams("Sensor Calibration")

        val flash = FeatureGate.check(profile, Feature.FLASH)
        add("ECU Flashing", FeatureState.UNSUPPORTED, flash.reason)

        return rows
    }
}
