# Changelog

Format mengikuti urutan perubahan terbaru di atas. Versi aplikasi ada di `app/build.gradle.kts`.

## 0.2.0-fase2

Fokus: editor mapping profesional (pilihan blok), RPM Tester, live data/log/analisis, papan fitur 4 status, log
komunikasi. **APK belum dibuat di lingkungan pengembangan** (Gradle/Android SDK tidak dapat diunduh di sana); kode
`:app` yang baru belum pernah dikompilasi atau dijalankan di HP. Audit: [docs/AUDIT_FASE1.md](docs/AUDIT_FASE1.md).

### Diadopsi dari ZIP perbaikan pengguna (17 Desember 2026)

- `AppViewModel.setHexSource` → `updateHexSource` (menghilangkan JVM *platform declaration clash* dengan setter properti
  `hexSource`); `FilesScreen` memanggil nama baru.
- `CodecAndFilesTest`: tes `saveRejectsWrongSizeAndUnknownFile` (berbadan-ekspresi, berakhir `assertFailsWith`)
  mengembalikan non-`void`, sehingga **ditolak JUnit 4** dan menggagalkan `:core:test` di GitHub Actions. Diperbaiki.
- **Patch USB OTG** pada `UsbCdcAcmDriver`: kirim bulk berhenti dengan pesan bila 0 byte; transfer parsial positif
  dilanjutkan; interface yang sudah diklaim dilepas dan koneksi ditutup bila setup gagal; `SET_LINE_CODING` harus
  menerima 7 byte; baud nol/negatif ditolak. Belum diuji pada adapter fisik dan tidak menambah protokol ECU.

### Ditambahkan

- **Editor mapping:** `selectRect`, `invertSelection`, `beginBlock`/`dragBlock` (geser blok), `copySelection`/`paste`
  (semua-atau-tidak-sama-sekali; ditolak bila melewati tepi), `resetSelectedToOriginal`, `interpolateSelected`;
  `MapTable.setCells` dan `interpolate` (bilinear menurut nilai sumbu). `GridGeometry`/`GridHit` untuk pemetaan sentuhan.
- **UI mapping:** mode **Ketuk / Rentang / Geser blok**, **Tambah ke pilihan**, `BlockGrid` (tabel dipaskan ke lebar
  layar, satu penangan sentuhan), info sel terakhir disentuh dan ukuran blok, nilai pasti terisi otomatis untuk satu sel,
  tombol Salin/Tempel/Reset sel/Interpolasi/Balik pilihan.
- **RPM Tester** (`RpmTester`, `ActualRpm`, layar dengan tachometer Canvas); RPM ECU selalu "tidak tersedia"
  (`BuildPolicy.ECU_LIVE_READ_IMPLEMENTED = false`).
- **Live SIMULASI 11 kanal** (+ MAP, IAT, injector PW/duty, pengapian, beban), `SensorCheck` (kewajaran fisik umum),
  panel status sensor, daftar parameter ECU asli "tidak tersedia".
- **Analisis Log:** `LogPlayer`, `LogAnalysis` (statistik, perbandingan, nilai-terhadap-RPM), `AnalysisReport`, layar
  putar ulang/grafik/bandingkan/catatan, ekspor laporan `.txt`.
- **Log komunikasi** (`CommLog`) dengan ekspor, tombol **Sambungkan ulang adapter terakhir**, dan pemberitahuan bila
  pembacaan adapter berhenti.
- **Navigasi:** bilah bawah Dasbor · Mapping · RPM · Live · Koneksi; Idle, File, Database ECU, Status Fitur, Analisis
  Log dibuka dari ubin Dasbor.
- Dokumen baru: `docs/FITUR.md`, `docs/HARDWARE_SUPPORT.md`, `docs/TESTING.md`, `docs/AUDIT_FASE1.md`.

### Diubah

- `FeatureBoard`/`FeatureState` memakai skema IMPLEMENTED / SIMULASI / HARDWARE PENDING / UNSUPPORTED, dengan baris
  fondasi tuning (Acceleration Enrichment, Decel Fuel Cut, Temperature Correction, Sensor Calibration) dan baris
  UNSUPPORTED untuk BLE, FTDI/CH34x/CP210x, dan pengukuran daya.
- `MiniRunner` menegakkan aturan JUnit 4 (kelas/method `public`, tanpa parameter, `void`); diverifikasi negatif.
- `versionCode` 3, `versionName` 0.2.0-fase2.

### Diverifikasi

- 174 tes `:core` lulus (13 kelas) dengan Kotlin 2.0.21 dan 1.9.25 (JDK 21). Tes baru: 64.
- **Tidak diverifikasi:** Gradle, kompilasi `:app`, APK, gestur geser blok di HP, tachometer, USB/Bluetooth nyata, ECU.

## 0.1.1-fase1

Fokus: membuat build APK bisa dijalankan dan skrip uji tidak lagi menutupi galat. **APK belum dibuat di
lingkungan pengembangan**; lihat [docs/INSTALASI.md](docs/INSTALASI.md).

### Diubah

- **Android 16:** `compileSdk`/`targetSdk` 36 (sebelumnya 35); AGP 8.7.3 → 8.9.1; Gradle wrapper 8.10.2 → 8.11.1;
  `android.suppressUnsupportedCompileSdk=36`. `versionCode` 2, `versionName` 0.1.1-fase1. Fallback ke kombinasi lama
  didokumentasikan di `docs/INSTALASI.md`.
- **Workflow GitHub Actions** dipecah menjadi dua pekerjaan mandiri (`core-test`, `apk`), memasang platform 36,
  menambah langkah *Periksa APK* (berkas ada, tidak kosong, berisi manifest dan dex, cetak SHA-256 dan `aapt2 dump
  badging`), mengunggah `app-debug.apk` secara spesifik, dan mengunggah laporan build saat gagal.
- **Izin:** menambah `BLUETOOTH_ADMIN` (maks API 30) agar `cancelDiscovery()` sah di Android 11 ke bawah; komentar
  izin di manifes dilengkapi.
- **`LiveBuffer`** memakai `ArrayList` + `subList().clear()` (tanpa `ArrayDeque`, `addLast`, `removeFirst`).
  Perilaku sama; seluruh tes tetap lulus.
- **`tools/local-test/run-core-tests.sh`:** kode keluar `kotlinc` diperiksa langsung dan galat kompilasi menghentikan
  proses (tidak ada lagi `|| true` pada kompilasi); jumlah tes dihitung dari baris `PASS`/`FAIL` mentah dan wajib sama
  dengan jumlah `@Test` di sumber; kompilator dapat dipilih lewat `KOTLINC`; kompilator/stdlib yang hilang menghentikan skrip.
- Pemeriksaan "kompilasi menghasilkan kelas" di skrip uji sempat memberi alarm palsu (SIGPIPE dari `find | grep -q`
  di bawah `pipefail`, terlihat sekali saat uji dari salinan hasil ekstrak ZIP); diganti dengan penghitungan `wc -l`.
  Setelah itu 6 kali jalan berturut-turut (Kotlin 1.9.25 dan 2.0.21) lulus semua.
- **`MiniRunner`:** memuat semua kelas tes (bukan hanya yang bernama `*Test`), melaporkan kelas yang gagal dimuat atau
  dibuat sebagai kegagalan.

### Ditambahkan

- `docs/INSTALASI.md` dan `docs/DAFTAR_BUG_DAN_FITUR.md`.

### Diverifikasi

- 110 tes lulus dengan Kotlin 1.9.25, 2.0.21, dan 2.5.0 (JDK 21). Uji negatif skrip uji: galat kompilasi dan tes gagal
  keduanya menghasilkan kode keluar 1.
- Tidak diverifikasi: Gradle, kompilasi `:app`, APK, perangkat.

## 0.1.0-fase1

Rilis fondasi pertama untuk Android native (menggantikan rancangan desktop Tauri yang dihentikan).
**Belum bisa membaca atau menulis ECU asli.** Lihat [docs/VERIFIKASI.md](docs/VERIFIKASI.md) untuk status uji.

### Ditambahkan

- **Struktur proyek Gradle** dua modul: `:core` (Kotlin/JVM murni) dan `:app` (Android, Compose, Room);
  wrapper Gradle 8.10.2, AGP 8.7.3, Kotlin 2.0.21, minSdk 26, targetSdk 35.
- **Database ECU dan profile registry**: 9 profil Honda Vario injeksi (110 FI, 125 LED Old Non-ISS/ISS, 125 FI, 150,
  150 LED Old, 125/150 LED generasi berikutnya, 160), semuanya `Belum didukung` dengan field teknis `null`.
  Profil buatan pengguna. Penyimpanan Room (`profiles`, `verifications`, `saved_maps`).
- **Tangga kompatibilitas** lima level yang dihitung dari catatan bukti (SHA-256 mulai level File terverifikasi),
  tak bisa melompat level, dengan gerbang fitur dan `BuildPolicy` yang menolak flashing.
- **File manager**: impor, original hanya-baca bernama SHA-256, verifikasi integritas, salinan kerja, pemulihan,
  ekspor, pembaca hex + ASCII, editor byte (terkunci sampai profil `File terverifikasi`, checksum dihitung ulang).
- **Mesin checksum generik** (SUM8, SUM16, XOR8, CRC16-CCITT-FALSE, CRC32) dan SHA-256.
- **Mapping editor**: tabel RPM × beban dengan validasi batas, pilih sel/baris/kolom, tambah/kurangi/persen/atur/haluskan,
  undo/redo, riwayat versi, bandingkan before/after, peringatan keselamatan heuristik, format `.ecumap` dengan SHA-256,
  simpan di perangkat, ekspor/impor.
- **Visualisasi**: heatmap interaktif, grafik 2D per baris, permukaan 3D (Canvas).
- **Idle tuning**: kurva target RPM idle terhadap suhu mesin dengan peringatan lompatan, undo/redo, tersimpan.
- **Simulator**: tabel, file, dan live data berlabel SIMULASI (rpm, tps, afr, ect, aki); logger CSV dengan header mode.
- **Koneksi**: sistem driver adapter modular; driver USB CDC-ACM (USB Host API) dan Bluetooth Classic SPP;
  pemindai adapter; pemantau byte masuk hanya-baca; mesin status koneksi yang memisahkan SIMULASI dari ECU asli.
- **UI Compose** tema gelap bergaya automotive: Dasbor, Mapping, Idle, File, Koneksi, ECU, Live & Log, Status Fitur;
  dialog peringatan keselamatan saat pertama dibuka; layar *Status Fitur* yang jujur.
- **Dokumentasi**: README, `docs/ARSITEKTUR.md`, `docs/VERIFIKASI.md`.
- **Pengujian**: 110 tes unit `:core` dalam 8 kelas; runner lokal tanpa Gradle di `tools/local-test/`.
- **CI**: GitHub Actions `build-apk.yml` (tes `:core`, `assembleDebug`, unggah APK debug dan laporan tes).

### Dinonaktifkan atau belum ada (sengaja)

- ECU Identification/Scanner, live data ECU, DTC Scanner: terkunci, butuh protokol terverifikasi.
- IACV/ISC, injector, TPS, RPM limiter: belum diimplementasikan, butuh parameter terverifikasi.
- ECU Flashing: nonaktif di kode.
- Driver BLE dan adapter FTDI/CH34x/CP210x.
- Layar untuk memasukkan catatan verifikasi.

### Diketahui

- `:app` belum pernah dikompilasi dengan Android SDK asli; build pertama mungkin butuh perbaikan kecil.
- Tes `:core` dijalankan dengan runner sederhana, belum dengan `./gradlew :core:test`.
- Perbaikan selama pengembangan: `cancelDiscovery()` Bluetooth dibungkus penanganan `SecurityException` (Android 12+);
  `heatColor` kebal terhadap nilai NaN.
