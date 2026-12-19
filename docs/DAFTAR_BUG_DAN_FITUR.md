# Daftar bug, risiko, dan fitur yang belum selesai

Diperbarui untuk versi `0.2.0-fase2`. Ini daftar yang saya ketahui; bukan jaminan bahwa tidak ada masalah lain.

## A. Yang belum terbukti (bukan bug yang diketahui, tetapi belum diuji)

| Hal | Status |
|---|---|
| Kompilasi `:app` dengan Android SDK dan Compose asli | **Belum pernah** |
| `./gradlew :core:test` dan `./gradlew :app:assembleDebug` | **Belum pernah dijalankan.** Di lingkungan pengembangan, `services.gradle.org` ditolak proxy (HTTP 403) |
| APK | **Belum ada** sampai workflow GitHub Actions berhasil |
| Kode `:app` baru 0.2.0 (BlockGrid, RpmTesterScreen, AnalysisScreen, perubahan layar lain) | **Belum pernah dikompilasi atau dijalankan.** Satu-dua galat kompilasi kecil di build pertama mungkin muncul; kirim log GitHub Actions bila gagal |
| Gestur geser blok pada HP | Logika pemetaan teruji; perilaku sentuhan Compose di perangkat **belum** |
| Jalan di Android 16 / perangkat apa pun | **Belum diuji** (hanya konfigurasi `compileSdk`/`targetSdk` 36 yang disiapkan) |
| USB OTG dan Bluetooth dengan adapter nyata | Belum diuji |
| Tes `:core` dengan JUnit 4 asli | Belum; yang sudah: runner sederhana dengan Kotlin 1.9.25, 2.0.21, dan 2.5.0 (174 tes) |

## B. Bug dan risiko yang diketahui

| # | Masalah | Dampak / catatan |
|---|---|---|
| 1 | Galat `LiveBuffer.kt:16: unresolved reference: addLast` dilaporkan pada Kotlin 1.9 | **Tidak bisa direproduksi** (Kotlin 1.9.25, 2.0.21, 2.5.0 dengan JDK 21 semuanya berhasil). `LiveBuffer` sudah diganti ke `ArrayList` tanpa `addLast`/`removeFirst`. Bila galat serupa muncul lagi, kirim keluaran `kotlinc -version` dan `java -version` |
| 2 | Tanda tangan APK debug berbeda tiap build GitHub | APK baru tidak bisa menimpa yang lama; copot dulu (data lokal hilang) |
| 3 | Tidak ada layar untuk memasukkan catatan verifikasi ECU | Profil hanya bisa dinaikkan statusnya lewat perubahan kode |
| 4 | Riwayat undo/redo tidak disimpan ke database | Hanya versi awal dan versi aktif yang tersimpan; menutup aplikasi menghapus riwayat |
| 5 | Database Room `exportSchema = false`, versi 1 | Perubahan skema berikutnya wajib disertai migrasi |
| 6 | Pemantau byte masuk hanya menyimpan 4000 karakter terakhir | Sengaja, untuk membatasi memori |
| 7 | Bluetooth Classic dibaca dengan polling `available()` | Cukup untuk uji jalur, bukan desain final untuk aliran data cepat |
| 8 | Tampilan belum diuji pada tablet, layar lipat, dan landscape | Tata letak dirancang untuk layar HP potret |
| 9 | Peringatan keselamatan bersifat heuristik umum | Bukan batas pabrikan; tidak menjamin keamanan mesin |
| 11 | Mode **Geser blok**: tabel dipaskan ke lebar layar sehingga sel kecil (angka 7sp atau disembunyikan); menggeser di atas tabel tidak menggulir halaman | Disengaja (gulir berebut dengan geser). Nilai tepat ada di baris info di bawah tabel dan lewat kolom nilai pasti |
| 12 | Penguji RPM berhenti otomatis saat meninggalkan layar RPM | Disengaja agar tidak ada perulangan di latar |
| 13 | Log yang direkam sebelum 0.2.0 hanya punya 5 kanal | Tetap bisa dianalisis; kanal baru tidak ada di log lama |
| 14 | Grafik "nilai terhadap RPM" melewati kelompok RPM tanpa data, sumbu X bukan skala linear bila ada celah | Dicatat di layar |
| 10 | Peringatan build yang diperkirakan muncul | `kotlinOptions` usang, `android:statusBarColor`/`navigationBarColor` diabaikan pada Android 15+. Tidak menggagalkan build |

## C. Fitur yang belum selesai atau terkunci (sengaja)

| Fitur | Status | Syarat untuk dikerjakan |
|---|---|---|
| ECU Identification / ECU Scanner asli | HARDWARE PENDING | Profil `Baca hardware terverifikasi` + protocol adapter terverifikasi |
| Live data ECU asli, DTC Scanner | HARDWARE PENDING | Sama seperti di atas; Diagnostic Engine belum ada |
| IACV/ISC, Injector, TPS, RPM Limiter, Accel Enrichment, Decel Fuel Cut, Temperature Correction, Sensor Calibration | HARDWARE PENDING | Definisi parameter ECU terverifikasi (alamat, satuan) |
| AFR Monitoring dari ECU asli | Belum | Live data asli (sekarang hanya SIMULASI) |
| ECU Flashing | Dinonaktifkan di kode | Protokol, checksum, dan uji ECU bench terverifikasi |
| Driver BLE | UNSUPPORTED | UUID layanan tiap adapter harus diketahui; tidak boleh diasumsikan |
| Adapter FTDI / CH34x / CP210x | UNSUPPORTED | Driver khusus |
| Peta 1D umum berbasis TPS/RPM (selain kurva idle) | Belum | Generalisasi `CurveEditorSession` |
| Bandingkan dua file ECU biner (diff) | Belum | Dua file ECU nyata |
| Bidang "dukungan hardware" per profil | Belum | Rancangan data profil |
| Tes UI otomatis | Belum | Kompilasi `:app` yang berhasil + emulator |
| Layar catatan verifikasi | Belum | Rancangan antarmuka dan proses bukti |
| Fase 2: analisis dump (entropi, tabel kandidat, diff antar dump) | Belum | Dump ECU nyata |
| Profil Vario dengan data teknis | Belum | Semua 9 profil masih `Belum didukung`, field teknis `null` |

## D. Yang tetap ada (tidak dihapus pada pembaruan ini)

Profil Vario 125 LED Old Non-ISS, 125 LED Old ISS, 150 LED Old, 110 FI, 125 FI, 150, 125/150 generasi berikutnya, 160;
Idle Tuning; mapping Fuel/Ignition/AFR dengan 2D/3D, bandingkan, dan riwayat; USB OTG (CDC-ACM) dan Bluetooth Classic;
ECU Database; file manager dengan backup; simulator dan logger CSV. Pada 0.2.0 tidak ada fitur yang dihapus; Idle dan File hanya pindah dari bilah bawah ke ubin Dasbor.
