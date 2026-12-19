# ECU Studio Mobile

Aplikasi Android **native** (Kotlin, Jetpack Compose, Room) untuk menganalisis dan menyetel ECU motor injeksi,
dimulai dari Honda Vario. Dirancang agar kelak bisa terhubung ke ECU asli lewat USB OTG atau Bluetooth.

> **Status: 0.2.0-fase2 (fondasi + alat analisis). Versi ini BELUM bisa membaca atau menulis ECU asli.**
>
> - Belum ada satu pun ECU yang terverifikasi, jadi semua profil Honda Vario berstatus **"Belum didukung"**.
> - Flashing dinonaktifkan di level kode (`BuildPolicy.FLASHING_IMPLEMENTED = false`).
> - Data berlabel **SIMULASI** adalah data buatan, bukan data ECU. Jangan dipakai untuk menyetel motor.
> - Kode aplikasi Android (`:app`) **belum pernah dikompilasi di lingkungan pengembangnya** (SDK Android tidak
>   bisa diunduh di sana). Lihat [docs/VERIFIKASI.md](docs/VERIFIKASI.md) untuk apa yang sudah dan belum teruji.

## Yang sudah berfungsi (logika diuji di `:core`)

| Fitur | Keterangan |
|---|---|
| Database profil ECU | Room/SQLite. 9 profil Vario (110 FI, 125 LED Old Non-ISS/ISS, 125 FI, 150, 150 LED Old, 125/150 LED generasi berikutnya, 160), semuanya `Belum didukung`. Bisa menambah profil sendiri (juga `Belum didukung`). |
| Tangga kompatibilitas | `Belum didukung → Teridentifikasi → File terverifikasi → Baca hardware terverifikasi → Tulis hardware terverifikasi`. Naik hanya dengan bukti, tidak bisa melompat level. Fitur dikunci menurut level. |
| File manager | Impor file ECU, simpan **original hanya-baca bernama SHA-256**, salinan kerja, pulihkan, verifikasi integritas, ekspor. |
| ECU File Reader | Tampilan hex + ASCII dengan navigasi offset. |
| ECU File Editor | Edit byte pada salinan kerja, checksum dihitung ulang otomatis. **Terkunci** sampai profil `File terverifikasi`. |
| Mapping editor | Tabel RPM × beban: pilih sel (ketuk), **blok dengan dua ketukan (Rentang) atau geser jari (Geser blok)**, baris/kolom/semua/balik pilihan; tambah/kurangi/persen/angka pasti, haluskan, **interpolasi**, **salin/tempel blok**, **reset sel terpilih**; batas nilai (di luar batas ditolak, tidak dipotong diam-diam), undo/redo, riwayat, bandingkan before/after, ekspor/impor `.ecumap`, simpan di perangkat. |
| RPM Tester + Tachometer | Tachometer melingkar, angka digital, Start/Stop/Reset, target, laju naik/turun, limiter penahan, uji sapuan, riwayat. **Semua SIMULASI**; panel RPM ECU terpisah dan selalu "tidak tersedia". |
| Analisis Log | Putar ulang log berskala waktu, statistik kanal, nilai terhadap RPM, bandingkan dua log, catatan uji, ekspor laporan teks. Bukan dyno; tidak ada klaim daya. |
| Peringatan keselamatan | Heuristik umum: avans pengapian tinggi, campuran kurus, lompatan tajam antar sel (risiko knocking/overheating/kerusakan mesin). Ini bukan batas pabrikan. |
| Visualisasi | Heatmap interaktif, grafik 2D, permukaan 3D (digambar dengan Canvas, tanpa library 3D). |
| Idle tuning | Kurva target RPM idle terhadap suhu mesin, dengan peringatan lompatan. |
| Simulator | Live data SIMULASI 11 kanal (RPM, TPS, MAP, IAT, ECT, AFR, aki, injector PW/duty, pengapian, beban) + status kewajaran sensor + logger CSV. Header setiap log mencatat mode (`SIMULASI`/`ECU`). |
| Koneksi | USB OTG (CDC-ACM standar) dan Bluetooth Classic SPP, lewat sistem driver modular. Hanya **jalur adapter** + pemantau byte masuk hanya-baca + log komunikasi + sambung ulang. Tidak ada fungsi kirim data bebas. Belum diuji pada adapter fisik. |
| Status fitur | Layar yang menampilkan jujur status tiap fitur: IMPLEMENTED / SIMULASI / HARDWARE PENDING / UNSUPPORTED ([docs/FITUR.md](docs/FITUR.md)). |

## Yang terkunci atau belum ada

| Fitur | Status | Alasan |
|---|---|---|
| ECU Identification / Scanner, Live Data ECU asli, DTC Scanner, RPM ECU | HARDWARE PENDING | Butuh profil `Baca hardware terverifikasi` **dan** protocol adapter terverifikasi (saat ini 0). |
| IACV/ISC, Injector, TPS, RPM Limiter, Acceleration Enrichment, Decel Fuel Cut, Temperature Correction, Sensor Calibration | HARDWARE PENDING | Butuh definisi parameter ECU terverifikasi (alamat, satuan). Belum ada untuk profil mana pun. |
| ECU Flashing | UNSUPPORTED (dinonaktifkan) | Menunggu protokol, checksum, dan uji hardware terverifikasi. |
| Bluetooth LE | UNSUPPORTED (belum ada driver) | Tiap adapter BLE memakai UUID layanan sendiri; tidak boleh diasumsikan. |
| Adapter berchip FTDI / CH34x / CP210x | UNSUPPORTED (belum ada driver) | Butuh driver khusus. Adapter ini tampil di daftar dengan catatan "driver belum tersedia". |

## Membangun APK

Prasyarat: JDK 17, Android SDK platform 36, Gradle 8.11.1 (lewat wrapper), AGP 8.9.1. Berjalan di Android 8.0 (API 26)
sampai Android 16 (API 36). **Belum ada APK sampai build di bawah benar-benar berhasil.** Panduan lengkap termasuk
cara memasang di HP: [docs/INSTALASI.md](docs/INSTALASI.md).

**A. GitHub Actions (tanpa memasang apa pun)**
1. Buat repositori GitHub kosong, lalu unggah **seluruh isi** folder ini. Pastikan folder tersembunyi `.github/` dan
   `gradle/wrapper/gradle-wrapper.jar` ikut terunggah (unggahan lewat browser sering melewatkan folder berawalan titik;
   cara `git push` di bawah aman).
2. Buka tab **Actions → Build APK → Run workflow** (juga jalan otomatis tiap push).
3. Setelah selesai, unduh artifact **ecu-studio-mobile-debug-apk** dan ekstrak `app-debug.apk`. Workflow punya dua
   pekerjaan terpisah (tes `:core` dan build APK), dan langkah *Periksa APK* gagal bila `app-debug.apk` tidak ada.
   Bila build gagal, buka langkah yang berwarna merah, salin log galatnya, lalu kirimkan agar bisa diperbaiki
   (kode `:app` belum pernah dikompilasi dengan SDK asli, jadi satu-dua perbaikan kecil di build pertama wajar).

Dari HP dengan Termux:
```
pkg install git unzip
unzip ECU-Studio-Mobile-Fase2.zip && cd ecu-studio-mobile
git config --global user.name "Nama Anda" && git config --global user.email "email@anda"
git init -b main && git add . && git commit -m "ECU Studio Mobile 0.2.0"
git remote add origin https://github.com/AKUN/REPO.git
git push -u origin main        # kata sandi = Personal Access Token GitHub
```

**B. Android Studio**
`File → Open` pilih folder ini → tunggu Gradle sync → `Build → Build Bundle(s) / APK(s) → Build APK(s)`.

**C. Terminal**
```
./gradlew :core:test            # uji unit logika inti
./gradlew :app:assembleDebug    # hasil: app/build/outputs/apk/debug/app-debug.apk
```

Pasang di HP: salin APK ke HP lalu buka (izinkan instal dari sumber ini), atau `adb install -r app-debug.apk`.
APK debug memakai kunci debug dan hanya untuk pengujian.

## Menjalankan tes logika inti tanpa Gradle

```
export PATH=/jalur/ke/kotlin-compiler/bin:$PATH
./tools/local-test/run-core-tests.sh
```
Skrip ini mengompilasi `:core` dengan `kotlinc` dan menjalankan semua tes dengan runner sederhana
(untuk lingkungan tanpa akses Maven/Google). Di mesin biasa cukup `./gradlew :core:test`.

Perilakunya: galat kompilasi **langsung menghentikan** skrip (kode keluar 1, galat ditampilkan penuh); tidak ada
perintah yang menelan kode keluar kompilator; jumlah tes yang dilaporkan dihitung dari baris `PASS`/`FAIL` yang
benar-benar dicetak runner dan harus sama dengan jumlah `@Test` di sumber, bila tidak skrip gagal.
Untuk memakai kompilator tertentu: `KOTLINC=/jalur/ke/kotlinc ./tools/local-test/run-core-tests.sh`.

## Alur uji pertama di HP

1. Buka aplikasi dan baca peringatan keselamatan, lalu **Saya mengerti**.
2. **Koneksi → Mulai SIMULASI**. Banner kuning "SIMULASI" harus tampil.
3. Tab **Live**: lihat 11 gauge, status sensor, dan grafik. Tekan *Mulai merekam (SIMULASI)*, tunggu beberapa detik, *Berhenti merekam*, lalu *Ekspor* CSV atau buka **Analisis, putar ulang & bandingkan log**.
4. **Mapping → Buka tabel SIMULASI → Fuel**: coba tiga mode pilihan (Ketuk, Rentang, Geser blok), ubah nilai blok, salin/tempel, interpolasi. Titik amber menandai sel yang berubah dan peringatan keselamatan muncul untuk perubahan ekstrem. Coba tab 2D, 3D, Bandingkan, Riwayat, lalu *Simpan*.
4b. Tab **RPM**: Start, atur target dan limiter, coba uji sapuan; perhatikan panel RPM ECU "tidak tersedia".
5. **Dasbor → Idle**: ubah satu titik kurva, lalu coba undo.
6. **Dasbor → File → Buat file SIMULASI**: lihat hex, buat salinan kerja. Edit byte akan **terkunci** karena profil belum terverifikasi; itu perilaku yang benar.
7. **Koneksi** dengan adapter USB OTG CDC-ACM atau Bluetooth yang sudah dipasangkan: minta izin, hubungkan, lihat byte masuk. "Hubungkan ke ECU" akan menolak karena belum ada protokol terverifikasi.

Daftar periksa lengkap ada di [docs/VERIFIKASI.md](docs/VERIFIKASI.md); cara menjalankan tes di [docs/TESTING.md](docs/TESTING.md); dukungan hardware di [docs/HARDWARE_SUPPORT.md](docs/HARDWARE_SUPPORT.md).

## Struktur proyek

```
ecu-studio-mobile/
├─ core/                   Kotlin/JVM murni (tanpa Android): semua logika yang bisa diuji tanpa perangkat
│  └─ src/main, src/test   checksum, profile, table, history, codec, files, comm, sim, log, session, rpm
├─ app/                    Aplikasi Android (Compose, Room, USB/Bluetooth)
│  └─ src/main/kotlin/com/ecustudio/mobile/
│     ├─ AppViewModel.kt   state + operasi (IO di thread terpisah)
│     ├─ data/             Room: entitas, DAO, repositori profil
│     ├─ comm/             driver USB CDC-ACM, Bluetooth SPP, pemindai adapter
│     └─ ui/               tema, komponen, grafik, dan 10 layar
├─ docs/                   ARSITEKTUR, FITUR, HARDWARE_SUPPORT, TESTING, VERIFIKASI, INSTALASI, AUDIT_FASE1, DAFTAR_BUG_DAN_FITUR (.md)
├─ CHANGELOG.md            riwayat perubahan
├─ tools/local-test/       runner tes tanpa Gradle
└─ .github/workflows/      CI: tes core + APK debug
```

Penjelasan lapisan ada di [docs/ARSITEKTUR.md](docs/ARSITEKTUR.md).

## Aturan proyek

- Tidak mengarang protokol ECU, checksum, atau alamat memori. Semua field teknis profil bernilai `null` sampai terverifikasi.
- Status kompatibilitas **dihitung** dari catatan bukti (dengan SHA-256 dari level `File terverifikasi` ke atas), bukan nilai bebas.
- Mode SIMULASI dan ECU asli terpisah dan tidak bisa aktif bersamaan; data simulasi tidak pernah diperlakukan sebagai data ECU.
- Tidak ada tombol tanpa fungsi. Yang belum ada ditandai terkunci atau belum diimplementasikan.
- Flashing tetap nonaktif sampai protokol, checksum, dan uji hardware terverifikasi, dan hanya lewat perubahan kode yang ditinjau.
- Semua fitur lokal berjalan offline.

## Peringatan

Mengubah pemetaan ECU secara keliru dapat menyebabkan knocking/detonasi, overheating, dan kerusakan mesin, serta
dapat memengaruhi emisi dan garansi. Aplikasi ini adalah alat bantu, bukan jaminan keamanan mesin. Gunakan hanya
pada kendaraan milik sendiri, simpan backup original, dan uji perubahan secara bertahap di lingkungan terkendali.

## Lisensi

Belum ditentukan.
