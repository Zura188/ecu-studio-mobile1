# Verifikasi: apa yang sudah dan belum teruji

Dokumen ini sengaja memisahkan **yang benar-benar dijalankan** dari **yang hanya diperiksa** dan **yang belum
diperiksa sama sekali**. Jangan membaca "diperiksa" sebagai "berfungsi".

## 1. Ringkasan

| Komponen | Status | Dasar |
|---|---|---|
| Logika inti (`:core`) | **174 tes lulus, 0 gagal** (13 kelas) | Dijalankan dengan `kotlinc` 1.9.25, 2.0.21, dan 2.5.0 + runner sederhana (bagian 2). **Bukan** Gradle/JUnit asli |
| Gradle (`:core:test`, `:app:assembleDebug`) | **Belum pernah berjalan** | `services.gradle.org` ditolak proxy lingkungan pengembangan (HTTP 403) |
| Aplikasi Android (`:app`) | **Belum pernah dikompilasi dengan Android SDK/Compose asli** | Hanya pemeriksaan statis (bagian 3) |
| APK | **Belum ada** | Gradle/Android SDK tidak bisa diunduh di lingkungan pengembangan |
| Berjalan di HP | **Belum diuji** | Butuh APK |
| USB/Bluetooth dengan adapter nyata | **Belum diuji** | Butuh perangkat keras |
| ECU asli | **0 profil terverifikasi** | Tidak ada dump, bench ECU, atau adapter yang tersedia |
| Flashing | **Dinonaktifkan di kode** | `BuildPolicy.FLASHING_IMPLEMENTED = false`, tidak ada kode flashing |

## 2. Tes `:core`

Hasil terakhir (0.2.0-fase2): **174 lulus, 0 gagal, 13 kelas tes**, dengan Kotlin 2.0.21 dan 1.9.25 (JDK 21).

| Kelas tes | Jumlah | Yang diperiksa |
|---|---|---|
| `ChecksumTest` | 10 | Vektor acuan CRC16-CCITT-FALSE, CRC32, SHA-256; SUM/XOR; verifikasi mismatch lalu hitung ulang tanpa mengubah input; big-endian; rentang di luar batas dilaporkan (tidak melempar); spesifikasi checksum tanpa bukti atau dengan lokasi simpan salah ditolak |
| `CodecAndFilesTest` | 21 | Bolak-balik `.ecumap` (termasuk akhir baris Windows); penolakan file rusak, diubah, atau berisi nilai di luar batas; impor (nama berdasarkan hash, duplikat, kosong, terlalu besar); nama tampilan dibersihkan; salinan kerja dan pemulihan; original rusak terdeteksi dan memblokir salinan kerja; penguncian editor; hex dump |
| `ConnectionAndSimTest` | 13 | Mesin status koneksi (eksklusivitas simulasi/adapter, `ECU_REAL` tak tercapai tanpa protokol), simulator, logger CSV |
| `EditorTest` | 3 | Editor biner: terkunci tanpa profil terverifikasi, checksum dihitung ulang, wilayah checksum tidak bisa diedit |
| `MapTableTest` | 13 | Validasi sumbu dan batas; edit tak-berubah dan dibulatkan; di luar batas ditolak (tidak dipotong); adjust semua-atau-tidak-sama-sekali; haluskan; interpolasi bilinear; diff; tabel dan kurva simulasi valid |
| `ProfileTest` | 12 | Tangga status dari catatan bukti, tak bisa lompat level, prasyarat, gerbang fitur, flashing selalu ditolak, 9 profil Vario semua `UNSUPPORTED` |
| `SafetyAndHistoryTest` | 13 | Peringatan keselamatan, undo/redo, daftar versi, diff |
| `SessionTest` | 28 | Sesi editor mapping dan kurva idle (seleksi, undo/redo, edit atomik, ekspor/impor), buffer live, parser hex, dan `FeatureBoard` skema 4 status (tidak pernah menandai fitur yang belum dibangun sebagai IMPLEMENTED, pada level profil apa pun) |
| `BlockEditTest` | 22 | Pilih blok (`selectRect`, urutan sudut bebas, tambah/ganti, di luar tabel ditolak), balik pilihan, geser blok (`beginBlock`/`dragBlock`: membesar, mengecil, tambah/ganti), salin/tempel (semua-atau-tidak-sama-sekali, tepi tabel, satu sel mengisi semua pilihan, bisa di-undo), reset sel terpilih, interpolasi bilinear berdasarkan nilai sumbu, `setCells` |
| `GridHitTest` | 6 | Pemetaan titik sentuh ke sel/header/sudut/luar tabel (`GridGeometry`), penjepitan saat jari melewati tepi, geometri tidak valid ditolak |
| `RpmTesterTest` | 14 | Penguji RPM SIMULASI: laju naik/turun, target, limiter (aktif/nonaktif), Start/Stop/Reset, riwayat terbatas, uji sapuan, penolakan nilai tidak valid; RPM ECU **selalu tidak tersedia** pada semua level profil |
| `LogAnalysisTest` | 17 | 11 kanal live SIMULASI (rumus duty injektor, status sensor), `SensorCheck`, statistik, perbandingan dua log (peringatan beda mode, satuan beda), `byRpm`, pemutar ulang log (waktu, lompat, kecepatan, log rusak ditolak), log rekaman nyata dari logger, laporan analisis |
| `CommLogTest` | 4 | Log komunikasi: kapasitas, satu baris per kejadian, format ekspor |

**Cara menjalankan lokal:** `kotlinc` mengompilasi `:core` + tes, lalu `tools/local-test/MiniRunner.kt` menjalankan
setiap fungsi `@Test` lewat refleksi (`tools/local-test/run-core-tests.sh`).

**Integritas skrip uji (diperbaiki pada 0.1.1):** sebelumnya kompilasi memakai `|| true` sehingga galat kompilasi bisa
tertutup. Sekarang kode keluar `kotlinc` diperiksa langsung dan proses berhenti pada galat pertama; jumlah tes dihitung
dari baris `PASS`/`FAIL` mentah dan dicocokkan dengan jumlah `@Test` di sumber (kini 174). Skrip diuji secara negatif:
galat kompilasi buatan menghasilkan kode keluar 1 dan berhenti sebelum menjalankan tes; satu tes yang sengaja
digagalkan menghasilkan kode keluar 1 dan hitungan 109 lulus / 1 gagal.

**Aturan JUnit 4 ditegakkan oleh runner lokal (sejak 0.2.0):** `MiniRunner` menolak kelas tes yang tidak `public`
serta method `@Test` yang tidak `public`, punya parameter, atau tidak `void`. Ini menutup celah yang menyebabkan
kegagalan `:core:test` di GitHub Actions (tes berbadan-ekspresi yang berakhir pada `assertFailsWith` mengembalikan
nilai non-`void`; JUnit 4 menolaknya). Diverifikasi negatif: berkas tes lama menghasilkan `FAIL` dan kode keluar 1.

**Versi kompilator yang dicoba:** Kotlin 1.9.25, 2.0.21 (versi yang dipakai proyek), dan 2.5.0 (pada 0.1.1), semuanya dengan JDK 21:
174 lulus. Galat `unresolved reference: addLast` pada `LiveBuffer.kt` yang dilaporkan di lingkungan lain **tidak bisa
direproduksi** di sini; `LiveBuffer` tetap diubah agar tidak memakai `ArrayDeque`/`addLast`/`removeFirst`.

**Batas metode ini:**
- Yang dijalankan adalah kode tes yang sama dan pustaka `kotlin.test` asli, tetapi **bukan Gradle dan bukan
  runner JUnit 4 asli**. Anotasi `org.junit.Test` diganti stub (`StubJunit.kt`) hanya untuk uji lokal.
- Perintah `./gradlew :core:test` (dipakai CI) belum pernah dijalankan. Perbedaan perilaku sangat kecil
  kemungkinannya, tetapi belum dibuktikan.
- Tes memakai profil dan data buatan sendiri. Tes **tidak** membuktikan apa pun tentang ECU Honda yang sebenarnya.

## 3. Pemeriksaan statis `:app` (bukan kompilasi)

Karena SDK Android tidak bisa diunduh, kode `:app` diperiksa dengan cara berikut.

| Pemeriksaan | Hasil |
|---|---|
| Parse seluruh sumber `:app` dengan `kotlinc` | Tidak ada galat sintaks |
| Kompilasi `:app` terhadap kelas `:core` + stub tipis API Android/Compose/Room buatan sendiri | `AppViewModel`, driver USB/Bluetooth, `AdapterScanner`, `Db`, `ProfileRepository`: **0 galat tipe**. Sisa galat hanya di berkas UI karena API Compose tidak ada |
| Audit impor (±137 impor eksternal) | Semua paket valid untuk versi yang dipakai; tidak ada Composable, ekstensi `Modifier`, atau delegasi `by` tanpa impor |
| Audit cakupan `weight`/`align` (39 pemakaian) | Semua berada di cakupan `RowScope`/`ColumnScope` yang benar |
| Audit argumen bernama (95 pasangan fungsi/parameter) vs tanda tangan Material3 1.3.0 | 0 yang mencurigakan |
| Audit konteks Composable | Tidak ada pemanggilan Composable di dalam lambda non-Composable yang terdeteksi |
| Audit sumber daya dan manifes | Semua referensi `@resource` ada, XML well-formed, `.MainActivity` sesuai namespace |
| Tinjauan konfigurasi Gradle | AGP 8.9.1 ↔ Gradle 8.11.1 (minimum untuk compileSdk 36), Kotlin/Compose plugin/KSP 2.0.21, Room 2.6.1, Compose BOM 2024.10.01 dinilai koheren. **Dinilai dari pengetahuan, belum dijalankan** |
| Audit izin | `BLUETOOTH`/`BLUETOOTH_ADMIN` (maks API 30), `BLUETOOTH_CONNECT` runtime (API 31+, tidak diminta di bawahnya), tanpa `BLUETOOTH_SCAN`, tanpa `INTERNET`; izin USB lewat `UsbManager.requestPermission` dengan PendingIntent eksplisit |
| Audit pelabelan simulasi | Tag "ECU ASLI" hanya untuk `SessionMode.ECU_REAL` yang tidak dapat dicapai (tanpa protocol adapter); semua tabel/file/data simulasi berlabel SIMULASI; adapter terhubung ditandai "ADAPTER", bukan ECU |
| Tinjauan kode (manual) | Satu bug nyata ditemukan dan diperbaiki: `cancelDiscovery()` melempar `SecurityException` di Android 12+ tanpa izin scan |

**Batas yang jujur:**
- Stub ditulis dari pengetahuan saya tentang API, jadi pemeriksaan ini membuktikan **konsistensi internal**, bukan
  kecocokan dengan tanda tangan API yang asli.
- Pemeriksaan composable-context dan pemrosesan Room (KSP) oleh kompiler asli belum pernah berjalan.
- Kemungkinan besar masih ada beberapa galat kompilasi kecil saat build pertama (nama parameter, impor, tipe).
  Kirim log build, dan perbaikannya cepat.

## 4. Yang BELUM diverifikasi

- Build Gradle, pembuatan APK, instalasi, dan jalannya aplikasi di HP.
- Tampilan nyata (tata letak, warna, animasi, kinerja grafik 3D) pada layar HP; tablet dan landscape.
- Proses Room/KSP, migrasi database, perilaku setelah proses aplikasi dimatikan sistem.
- USB OTG dan Bluetooth dengan adapter sungguhan; perilaku izin di berbagai versi Android dan merek HP.
- Semua hal tentang ECU Honda: ukuran file, format, checksum, protokol, alamat tabel, parameter.
- Kebenaran heuristik keselamatan terhadap mesin nyata (itu hanya peringatan umum).

## 5. Daftar uji manual di HP

Kerjakan setelah APK terpasang. Centang yang berhasil, catat yang gagal beserta tangkapan layar.

**Awal dan offline**
- [ ] Aplikasi terbuka. Dialog peringatan tampil dan tidak bisa ditutup tanpa **Saya mengerti**.
- [ ] Aktifkan mode pesawat: semua langkah di bawah (kecuali USB/Bluetooth) tetap berjalan.
- [ ] Putar layar dan tekan tombol Kembali: tidak crash; Kembali dari layar mana pun menuju Dasbor.

**Simulasi dan live**
- [ ] **Koneksi → Mulai SIMULASI**: banner kuning "SIMULASI" tampil; tag di header menjadi SIMULASI.
- [ ] **Live**: sebelas gauge (RPM, TPS, MAP, IAT, ECT, AFR, Aki, Injector PW, Injector duty, Pengapian, Beban) bergerak; grafik RPM/TPS/AFR/MAP/duty berjalan; panel *Status sensor (SIMULASI)* menampilkan Wajar; label SIMULASI terlihat.
- [ ] Saat tidak ada sesi (atau mode adapter), layar Live menampilkan semua parameter sebagai "tidak tersedia", tanpa angka.
- [ ] *Mulai merekam (SIMULASI)* → tunggu → *Berhenti merekam*: jumlah baris bertambah, file muncul di daftar.
- [ ] *Ekspor* CSV ke penyimpanan; buka di aplikasi lain; baris header menyebut mode SIMULASI.
- [ ] *Hapus* meminta konfirmasi, lalu file hilang.
- [ ] **Putuskan**: layar Live menampilkan alasan terkunci, bukan data.

**Mapping**
- [ ] **Mapping → Buka tabel SIMULASI**: Fuel, Ignition, AFR masing-masing terbuka.
- [ ] Pilih sel, **+** / **−** / **Set** / **Haluskan**; sel yang berubah bertanda; Undo/Redo bekerja.
- [ ] Isi nilai di luar batas: ditolak dengan pesan, nilai tidak berubah.
- [ ] Naikkan avans pengapian atau kurangi bahan bakar secara ekstrem: panel *Peringatan keselamatan* muncul.
- [ ] Tab **2D**, **3D** (geser untuk memutar), **Bandingkan**, **Riwayat** tampil benar.
- [ ] **Simpan**, **Tutup**, buka lagi dari *Tersimpan*; **Hapus** meminta konfirmasi.
- [ ] **Ekspor** lalu **Impor file .ecumap**: tabel kembali sama. Ubah satu karakter di file hasil ekspor, impor: ditolak.

**Mapping lanjutan (Fase 3)**
- [ ] Mode **Ketuk**: ketuk sel memilih/membatalkan; ketuk header kolom/baris memilih satu kolom/baris.
- [ ] Mode **Rentang**: ketuk sel pertama (bingkai cyan), gulir tabel, ketuk sel kedua: seluruh blok di antaranya terpilih.
- [ ] Mode **Geser blok**: sentuh sel dan geser jari; blok persegi mengikuti jari, mengecil saat digeser balik, dan tetap mengikuti saat jari melewati tepi tabel. Sentuhan tanpa geser memilih satu sel. Ketuk header/sudut kiri-atas memilih kolom/baris/semua. Halaman tidak ikut tergulir saat menggeser di atas tabel.
- [ ] **Tambah ke pilihan** aktif: blok baru ditambahkan ke pilihan lama, dan menggeser balik hanya mengecilkan blok yang sedang digeser.
- [ ] Info sel terakhir disentuh (RPM, beban, nilai, nilai original) dan ukuran/rentang blok tampil di bawah tabel.
- [ ] Satu sel terpilih: kolom nilai pasti terisi nilai sel; ketik angka baru lalu **Set**.
- [ ] **Salin** blok, pilih sel lain, **Tempel**: blok tertempel; tempelan yang melewati tepi tabel ditolak dengan pesan dan tabel tidak berubah; Undo membatalkan tempelan sekaligus.
- [ ] **Reset sel** mengembalikan hanya sel terpilih ke original; **Interpolasi** mengisi pilihan dari empat sudut kotaknya.

**RPM Tester (Fase 4)**
- [ ] Tab **RPM**: tachometer, angka digital, tag **RPM SIMULASI** terlihat; panel **RPM ECU** menampilkan "— rpm" dan **TIDAK TERSEDIA**.
- [ ] Atur target (slider dan ketik), **Start**: jarum bergerak mulus ke target dengan laju naik/turun yang diatur; **Stop** menahan jarum; **Reset** mengembalikan ke 0 dan menghapus riwayat.
- [ ] Limiter aktif: jarum tertahan di batas dan tag **LIMITER AKTIF** merah muncul bila target di atas limiter; nonaktifkan limiter, jarum bisa melewatinya.
- [ ] **Mulai sapuan**: jarum bolak-balik antara batas bawah dan atas; **Hentikan** menghentikannya.
- [ ] Pindah ke tab lain lalu kembali: penguji berhenti (tidak berjalan di latar).

**Analisis log (Fase 5)**
- [ ] Rekam log SIMULASI di tab Live, buka **Analisis, putar ulang & bandingkan log**: pilih **Analisis (A)**; tab *Putar ulang*: Putar/Jeda, geser posisi, kecepatan 0.5×–4×; kanal tanpa nilai tertulis "tidak tersedia".
- [ ] Tab *Grafik RPM*: pilih kanal dan lebar kelompok RPM; grafik tampil.
- [ ] Rekam log kedua, pilih **Bandingkan (B)**: tabel selisih dan grafik tumpang tindih tampil; log beda mode memunculkan peringatan merah.
- [ ] Tab *Catatan*: simpan catatan, tutup lalu buka lagi log yang sama (catatan kembali); **Ekspor laporan (.txt)** menghasilkan file berisi mode data, statistik, dan pernyataan tanpa klaim daya.

**Log komunikasi (Fase 6/7)**
- [ ] Tab **Koneksi**: panel *Log komunikasi* mencatat izin USB, hubungkan, putus, dan error baca (cabut kabel saat terhubung: baris ERROR dan pesan "Pembacaan adapter berhenti"); **Ekspor**/**Bersihkan** bekerja.
- [ ] **Sambungkan ulang adapter terakhir** aktif setelah putus dan mencoba adapter yang sama.

**Idle**
- [ ] Ubah satu titik kurva, peringatan lompatan muncul bila terlalu tajam; Undo/Redo/Ke original bekerja.
- [ ] Tutup paksa aplikasi lalu buka lagi: kurva idle tersimpan.

**File ECU**
- [ ] **Impor file ECU** dengan file apa saja: muncul di daftar dengan hash SHA-256; impor ulang file yang sama dikenali duplikat.
- [ ] **Buat file SIMULASI**: file berlabel SIMULASI. Hex + ASCII tampil, navigasi offset bekerja.
- [ ] **Buat salinan kerja**, **Pulihkan**, **Ekspor backup**, **Ekspor kerja** berjalan.
- [ ] Edit byte (**Tulis ke salinan kerja**) **ditolak** dengan alasan profil belum terverifikasi. Ini perilaku yang benar.

**ECU dan status fitur**
- [ ] Layar ECU: 9 profil Vario, semuanya "Belum didukung". **Tambah** profil sendiri: muncul dan juga "Belum didukung".
- [ ] **Status Fitur**: setiap fitur berlabel IMPLEMENTED / SIMULASI / HARDWARE PENDING / UNSUPPORTED tanpa tombol palsu; Flashing UNSUPPORTED.

**Koneksi (butuh perangkat keras)**
- [ ] Adapter USB CDC-ACM: **Minta izin USB** → dialog sistem → **Hubungkan adapter** → status ADAPTER; byte masuk tampil di pemantau.
- [ ] Adapter FTDI/CH34x/CP210x tampil dengan catatan "driver belum tersedia".
- [ ] Bluetooth Classic yang sudah dipasangkan: izin Bluetooth diminta; hubungkan; byte masuk tampil.
- [ ] **Hubungkan ke ECU**: ditolak karena belum ada protokol terverifikasi. Ini perilaku yang benar.
- [ ] Putuskan; coba mulai SIMULASI saat adapter masih terhubung: ditolak sampai diputus.

## 6. Cara menaikkan status kompatibilitas sebuah profil

Kode menegakkan *adanya* bukti, bukan *kebenarannya*. Karena itu prosesnya harus disiplin di luar kode.

| Ke level | Bukti minimum yang masuk akal | Syarat di kode |
|---|---|---|
| Teridentifikasi | Foto/nomor part ECU dari unit nyata, atau dokumen resmi | `ecuType` atau `partNumber`; catatan + penanda + tanggal |
| File terverifikasi | Dump yang dibaca dari ECU nyata dengan alat yang dikenal; ukuran dan checksum dipahami dari sumber yang bisa diperiksa | `fileFormat`, `expectedFileSize`; SHA-256 dump sebagai bukti |
| Baca hardware terverifikasi | Log komunikasi + dua kali baca ulang menghasilkan hash identik pada ECU bench | `protocol`; SHA-256 bukti |
| Tulis hardware terverifikasi | Tulis-lalu-baca-ulang pada **ECU bench cadangan**, checksum divalidasi, prosedur pemulihan teruji | `protocol` + `checksum`; SHA-256 bukti |

Aturan praktis: jangan mencoba pada ECU motor yang dipakai harian; simpan dump dan log asli beserta hash-nya;
jangan memasukkan nilai dari tebakan atau dari data SIMULASI. Saat ini belum ada layar untuk memasukkan catatan
verifikasi, jadi kenaikan status dilakukan lewat perubahan kode yang ditinjau (lihat ARSITEKTUR.md bagian 8).

## 7. Cakupan terhadap PROJECT_SPECIFICATION_ECU_REMAPPING

| Butir spesifikasi | Status |
|---|---|
| ECU Identification | Terkunci (butuh profil HW_READ_VERIFIED dan protocol adapter terverifikasi) |
| ECU File Reader | Tersedia (hex + ASCII) |
| ECU File Editor | Kode dan tes ada; **terkunci** sampai ada profil FILE_VERIFIED |
| Fuel / Ignition / AFR Mapping | Tersedia pada tabel aplikasi (SIMULASI dan `.ecumap`); belum terhubung ke biner ECU |
| Injector Calibration, TPS Calibration, RPM Limiter, IACV/ISC | **Belum diimplementasikan**: butuh definisi parameter terverifikasi |
| Data Logging | Tersedia (CSV); sumber saat ini hanya SIMULASI |
| Live Monitoring | Hanya SIMULASI |
| DTC Scanner | Terkunci; belum ada kode (Diagnostic Engine belum dibuat) |
| Backup dan Restore | Tersedia |
| 2D/3D Mapping | Tersedia |
| Mapping Comparison | Tersedia (before/after dan riwayat versi) |
| ECU Database | Tersedia: 9 profil Vario + profil pengguna, semuanya "Belum didukung" |
| Informasi kompatibilitas per ECU (§6) | Semua field tersedia di `EcuProfile`; nilai teknis `null` sampai terverifikasi |
| Keamanan (§7) | Backup original otomatis saat impor, validasi checksum (bila profil punya spesifikasi), validasi file, validasi batas parameter, flashing nonaktif, simulasi dipisah |
| Fase 1 | Dasar, dashboard, ECU database, file manager, mapping editor: **kode selesai; build `:app` belum diverifikasi** |
| Fase 2 | Analisis file ECU (entropi, tabel kandidat, diff antar dump) dan profil Vario dari dump nyata: **belum dikerjakan** |
| Fase 3 | Baru jalur adapter + pemantau byte masuk. Pembacaan ECU, diagnostik asli: **belum** |
| Fase 4 | **Belum**; menunggu protokol dan hardware terverifikasi |


## Catatan patch USB OTG (17 Desember 2026, dari pengguna)

Driver CDC-ACM menghentikan pengiriman jika `bulkTransfer` menghasilkan 0 byte agar tidak terjadi loop tanpa kemajuan.
Respons parsial positif ditangani dengan melanjutkan offset. Jika setup CDC-ACM gagal, interface yang telah berhasil
diklaim dilepas dan koneksi ditutup. Respons `SET_LINE_CODING` harus sama dengan panjang konfigurasi 7 byte; baud rate
nol atau negatif ditolak. Perubahan ini belum diuji pada adapter USB fisik dan tidak menambahkan protokol ECU.

## Cakupan tambahan 0.2.0-fase2 (yang diverifikasi dan yang tidak)

Diverifikasi dengan tes `:core` (174 lulus): seluruh logika baru (pilihan blok, salin/tempel, interpolasi, pemetaan
sentuhan ke sel, penguji RPM, kanal live SIMULASI, kewajaran sensor, statistik/perbandingan/pemutar log, log
komunikasi, papan fitur 4 status).

**Tidak diverifikasi** (kode Compose/VM baru yang belum pernah dikompilasi dengan Android SDK dan belum pernah
dijalankan di HP): `BlockGrid` (gestur geser blok), `RpmTesterScreen` (tachometer Canvas dan perulangan 20 Hz),
`AnalysisScreen`, perubahan `MappingScreen`/`LiveScreen`/`ConnectionScreen`/`DashboardScreen`/`MainScreen`, dan
tambahan `AppViewModel`. Gestur geser blok khususnya **wajib dicoba di HP**: logika pemetaan sentuhan sudah diuji,
tetapi perilaku sentuhan Compose di perangkat nyata belum.
