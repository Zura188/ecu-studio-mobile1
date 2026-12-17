# Daftar bug, risiko, dan fitur yang belum selesai

Diperbarui untuk versi `0.1.1-fase1`. Ini daftar yang saya ketahui; bukan jaminan bahwa tidak ada masalah lain.

## A. Yang belum terbukti (bukan bug yang diketahui, tetapi belum diuji)

| Hal | Status |
|---|---|
| Kompilasi `:app` dengan Android SDK dan Compose asli | **Belum pernah** |
| `./gradlew :core:test` dan `./gradlew :app:assembleDebug` | **Belum pernah dijalankan.** Di lingkungan pengembangan, `services.gradle.org` ditolak proxy (HTTP 403) |
| APK | **Belum ada** sampai workflow GitHub Actions berhasil |
| Jalan di Android 16 / perangkat apa pun | **Belum diuji** (hanya konfigurasi `compileSdk`/`targetSdk` 36 yang disiapkan) |
| USB OTG dan Bluetooth dengan adapter nyata | Belum diuji |
| Tes `:core` dengan JUnit 4 asli | Belum; yang sudah: runner sederhana dengan Kotlin 1.9.25, 2.0.21, dan 2.5.0 (110 tes) |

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
| 10 | Peringatan build yang diperkirakan muncul | `kotlinOptions` usang, `android:statusBarColor`/`navigationBarColor` diabaikan pada Android 15+. Tidak menggagalkan build |

## C. Fitur yang belum selesai atau terkunci (sengaja)

| Fitur | Status | Syarat untuk dikerjakan |
|---|---|---|
| ECU Identification / ECU Scanner asli | Terkunci | Profil `Baca hardware terverifikasi` + protocol adapter terverifikasi |
| Live data ECU asli, DTC Scanner | Terkunci | Sama seperti di atas; Diagnostic Engine belum ada |
| IACV/ISC, Injector, TPS, RPM Limiter | Belum diimplementasikan | Definisi parameter ECU terverifikasi (alamat, satuan) |
| AFR Monitoring dari ECU asli | Belum | Live data asli (sekarang hanya SIMULASI) |
| ECU Flashing | Dinonaktifkan di kode | Protokol, checksum, dan uji ECU bench terverifikasi |
| Driver BLE | Belum | UUID layanan tiap adapter harus diketahui; tidak boleh diasumsikan |
| Adapter FTDI / CH34x / CP210x | Belum | Driver khusus |
| Layar catatan verifikasi | Belum | Rancangan antarmuka dan proses bukti |
| Fase 2: analisis dump (entropi, tabel kandidat, diff antar dump) | Belum | Dump ECU nyata |
| Profil Vario dengan data teknis | Belum | Semua 9 profil masih `Belum didukung`, field teknis `null` |

## D. Yang tetap ada (tidak dihapus pada pembaruan ini)

Profil Vario 125 LED Old Non-ISS, 125 LED Old ISS, 150 LED Old, 110 FI, 125 FI, 150, 125/150 generasi berikutnya, 160;
Idle Tuning; mapping Fuel/Ignition/AFR dengan 2D/3D, bandingkan, dan riwayat; USB OTG (CDC-ACM) dan Bluetooth Classic;
ECU Database; file manager dengan backup; simulator dan logger CSV.
