# Status fitur ECU Studio Mobile (0.2.0-fase2)

Empat status dipakai di seluruh aplikasi (layar **Status Fitur**) dan dihitung oleh `FeatureBoard` di `:core`:

| Status | Arti |
|---|---|
| **IMPLEMENTED** | Berfungsi sekarang tanpa hardware, pada data aplikasi, file, atau log yang nyata (bukan data ECU). |
| **SIMULASI** | Berfungsi, tetapi hanya dengan data buatan aplikasi. Tidak pernah berasal dari ECU. |
| **HARDWARE PENDING** | Butuh hardware, protokol, atau verifikasi ECU yang belum ada. Belum bisa dipakai. |
| **UNSUPPORTED** | Tidak didukung: oleh kebijakan build, atau karena profil/adapter belum memenuhi syarat. |

Kolom "Diuji" menyatakan apa yang benar-benar dijalankan. **Kode `:app` (layar) belum pernah dikompilasi dengan
Android SDK di lingkungan pengembangan dan belum pernah dijalankan di HP**; yang diuji otomatis hanya logika `:core`.

## Mapping dan file

| Fitur | Status | Diuji |
|---|---|---|
| Mapping Fuel / Ignition / AFR (tabel aplikasi): validasi batas, undo/redo, bandingkan, riwayat, `.ecumap` | IMPLEMENTED (pada tabel SIMULASI dan file `.ecumap`; belum ke biner ECU) | Logika: tes `:core` |
| Pilihan sel: ketuk, **Rentang** (dua ketukan), **Geser blok** (geser jari), baris/kolom/semua/balik, tambah ke pilihan | IMPLEMENTED | Logika + pemetaan sentuhan: tes `:core`. Gestur di HP: **belum** |
| Edit: angka pasti, tambah/kurang, persen, haluskan, **interpolasi**, **salin/tempel blok**, **reset sel terpilih**, multi-sel | IMPLEMENTED | Tes `:core` |
| Info sel terakhir disentuh + ukuran/rentang blok | IMPLEMENTED | Layar belum diuji |
| Peta berbasis TPS / RPM satu dimensi | Hanya kurva idle (IMPLEMENTED). Kurva 1D umum **belum** ada | - |
| Idle Tuning (kurva target idle terhadap suhu) | IMPLEMENTED (belum ke ECU) | Tes `:core` |
| Visualisasi 2D / 3D / Bandingkan / Riwayat | IMPLEMENTED | Layar belum diuji |
| Backup & Restore (original SHA-256 hanya-baca, salinan kerja, pulihkan) | IMPLEMENTED | Tes `:core` |
| ECU File Reader (hex + ASCII) | IMPLEMENTED | Tes `:core` |
| ECU File Editor (biner) | UNSUPPORTED sampai profil `File terverifikasi` (lalu IMPLEMENTED) | Tes `:core` |
| Bandingkan dua file ECU biner (diff) | **Belum ada** | - |

## Monitoring, RPM, log, analisis

| Fitur | Status | Diuji |
|---|---|---|
| **RPM Tester + Tachometer** (jarum, angka digital, skala, zona limiter, Start/Stop/Reset, target, laju naik/turun, limiter, uji sapuan, riwayat) | SIMULASI | Logika: tes `:core`. Gambar/jarum di HP: **belum** |
| **RPM ECU (aktual)** | HARDWARE PENDING: panel selalu "tidak tersedia" | Tes `:core` pada semua level profil |
| Live Data SIMULASI, 11 kanal: RPM, TPS, MAP, IAT, ECT, AFR, aki, injector PW, injector duty, pengapian, beban mesin | SIMULASI | Tes `:core` |
| Status sensor (kewajaran fisik umum) | SIMULASI (pada data simulasi) | Tes `:core` |
| Live Data ECU asli, parameter yang tak didukung | HARDWARE PENDING; layar menampilkan "tidak tersedia", tanpa angka | Tes `:core` |
| Data Logging CSV (header mode SIMULASI/ECU) | SIMULASI (sumber saat ini) | Tes `:core` |
| **Analisis Log**: putar ulang berskala waktu, statistik, bandingkan dua log, catatan uji, ekspor laporan teks | IMPLEMENTED (pada log yang direkam; log SIMULASI tetap berlabel SIMULASI) | Logika: tes `:core` |
| **Dyno Analysis (analisis sesi dari log)**: nilai terhadap RPM, bandingkan dua sesi | SIMULASI (hanya log simulasi yang ada) | Tes `:core` |
| Pengukuran daya / torsi asli | UNSUPPORTED (tidak ada sumber pengukuran; tidak ada klaim daya) | - |

## Koneksi dan diagnostik

| Fitur | Status | Diuji |
|---|---|---|
| USB OTG (CDC-ACM standar) dan Bluetooth Classic SPP, jalur adapter + pantau byte masuk hanya-baca | HARDWARE PENDING (kode ada; belum diuji pada adapter fisik). Jalur terbuka **bukan** koneksi ECU | Tidak ada tes hardware |
| **Log komunikasi** (izin, koneksi, putus, error baca) + ekspor | IMPLEMENTED (kejadian jalur adapter) | Logika: tes `:core` |
| **Sambungkan ulang adapter terakhir** | IMPLEMENTED (jalur adapter) | Layar belum diuji |
| BLE | UNSUPPORTED (belum ada driver) | - |
| Adapter FTDI / CH340 / CP210x | UNSUPPORTED (belum ada driver; tidak dikirim tanpa uji hardware) | - |
| ECU Identification / Scanner, DTC Scanner (baca/hapus) | HARDWARE PENDING | - |
| Info firmware ECU, uji koneksi tingkat ECU | HARDWARE PENDING (butuh protokol terverifikasi) | - |

## Engine tuning (fondasi) dan keselamatan

| Fitur | Status |
|---|---|
| IACV/ISC, Injector, TPS, RPM Limiter / Rev Limiter, Acceleration Enrichment, Deceleration Fuel Cut, Temperature Correction, Sensor Calibration | HARDWARE PENDING: butuh definisi parameter ECU terverifikasi dan ECU/adapter nyata. Tidak ada alamat atau nilai bawaan yang dikarang. |
| ECU Flashing | UNSUPPORTED (`BuildPolicy.FLASHING_IMPLEMENTED = false`) |
| Validasi batas sebelum simpan, peringatan keselamatan, konfirmasi hapus, log perubahan sesi | IMPLEMENTED (heuristik umum, bukan batas pabrikan) |
| Backup otomatis sebelum menulis ke ECU, cek identitas ECU, deteksi putus saat menulis | Belum ada karena belum ada jalur tulis ke ECU |

## Profil ECU

9 profil Vario injeksi (110 FI, 125 LED Old Non-ISS, 125 LED Old ISS, 125 FI, 150, 150 LED Old, 125 dan 150 generasi
berikutnya, 160): semuanya **UNSUPPORTED** (belum diverifikasi), tanpa data teknis. Profil yang belum diverifikasi hanya
untuk simulasi. Bidang "dukungan hardware" terpisah per profil **belum ada**; statusnya tercermin dari tangga
kompatibilitas.
