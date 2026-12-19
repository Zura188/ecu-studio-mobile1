# Panduan instalasi

> **Status jujur:** repositori ini belum menghasilkan APK di lingkungan pengembangnya (SDK Android, Gradle, dan Maven
> tidak bisa diunduh di sana). APK **baru ada** setelah langkah 2 di bawah berhasil dan artifact
> `ecu-studio-mobile-debug-apk` muncul di GitHub Actions. Sebelum itu, jangan menganggap APK sudah jadi.

Target: Android 8.0 (API 26) sampai Android 16 (API 36). `targetSdk` = 36.

## 1. Taruh kode di GitHub

Pilih satu.

**Dari komputer (git):**
```
unzip ECU-Studio-Mobile-Fase1.zip && cd ecu-studio-mobile
git init -b main && git add . && git commit -m "ECU Studio Mobile"
git remote add origin https://github.com/AKUN/REPO.git
git push -u origin main
```

**Dari HP (Termux):** sama seperti di atas, setelah `pkg install git unzip` dan
`git config --global user.name "Nama"` / `git config --global user.email "email"`.
Kata sandi saat `git push` adalah *Personal Access Token* GitHub.

**Unggah lewat browser:** bisa, tetapi folder berawalan titik `.github/` sering tidak ikut terunggah. Tanpa
`.github/workflows/build-apk.yml` tidak ada workflow yang berjalan. Periksa bahwa file itu terlihat di repositori.
`gradle/wrapper/gradle-wrapper.jar` juga harus ikut.

## 2. Bangun APK di GitHub Actions

1. Buka repositori → tab **Actions** → **Build APK** → **Run workflow** (juga jalan otomatis tiap push).
2. Tunggu dua pekerjaan selesai:
   - **Tes unit :core**: menjalankan `./gradlew :core:test`.
   - **Bangun APK debug**: menjalankan `./gradlew :app:assembleDebug`, lalu langkah **Periksa APK**
     (memastikan `app-debug.apk` ada, tidak kosong, berisi manifest dan dex, dan mencetak SHA-256 serta isi `aapt2 dump badging`).
3. Di bagian bawah halaman run, unduh artifact **ecu-studio-mobile-debug-apk**. Hasilnya berkas zip; ekstrak
   untuk mendapatkan `app-debug.apk`.

Kedua pekerjaan berdiri sendiri: APK tetap dibuat walau tes gagal, dan tes gagal tetap membuat run bertanda merah.

**Bila ada langkah merah:** buka langkah itu, salin sekitar 60 baris terakhir lognya (baris yang berisi `error:` atau
`What went wrong`), lalu kirimkan agar diperbaiki. Kode `:app` belum pernah dikompilasi dengan SDK asli, jadi satu-dua
perbaikan kecil pada build pertama wajar. Artifact `apk-build-reports` ikut diunggah saat build gagal.

**Bila gagal karena versi (compileSdk 36 / AGP 8.9.1 / Gradle 8.11.1):** turunkan ke kombinasi lama yang tetap
berjalan di Android 16 (aplikasi ber-target 35 tetap bisa dipasang dan dijalankan di Android 16). Ubah empat tempat:

| Berkas | Dari | Menjadi |
|---|---|---|
| `build.gradle.kts` | `com.android.application` `8.9.1` | `8.7.3` |
| `gradle/wrapper/gradle-wrapper.properties` | `gradle-8.11.1-bin.zip` | `gradle-8.10.2-bin.zip` |
| `app/build.gradle.kts` | `compileSdk = 36`, `targetSdk = 36` | `35`, `35` |
| `.github/workflows/build-apk.yml` | `platforms;android-36` | `platforms;android-35` |

## 3. Bangun sendiri (opsional)

**Android Studio** (Meerkat 2024.3.1 atau lebih baru, karena AGP 8.9.1): `File → Open` pilih folder proyek, pasang
**SDK Platform 36** bila diminta, tunggu sync, lalu `Build → Build APK(s)`.

**Terminal** (JDK 17 dan Android SDK dengan `ANDROID_HOME` terpasang):
```
./gradlew :core:test
./gradlew :app:assembleDebug     # hasil: app/build/outputs/apk/debug/app-debug.apk
```

## 4. Pasang di HP

1. Salin `app-debug.apk` ke HP (kabel, Drive, atau unduh langsung).
2. Buka berkasnya. Android akan meminta izin **Pasang aplikasi tidak dikenal** untuk aplikasi yang Anda pakai membuka
   berkas (Files/Chrome). Aktifkan di *Setelan → Aplikasi → Akses khusus → Pasang aplikasi tidak dikenal*.
3. Bila Play Protect memperingatkan, itu karena APK debug tidak berasal dari Play Store. Pilih **Tetap pasang** hanya
   untuk APK yang Anda bangun sendiri.
4. Alternatif lewat komputer: `adb install -r app-debug.apk`.

**Penting: tanda tangan debug berbeda di tiap build GitHub.** Runner GitHub membuat kunci debug baru setiap run, jadi
APK dari run yang lain tidak bisa menimpa versi lama ("paket bertentangan" / tanda tangan tidak cocok). Copot
aplikasi lama dulu. Data lokal ikut terhapus, jadi ekspor backup dan mapping yang penting sebelum mencopot.

## 5. Izin saat pertama dipakai

- **Bluetooth (Android 12+):** saat Anda membuka tab Koneksi dan menekan *Beri izin Bluetooth*, sistem meminta izin
  *Perangkat sekitar* (`BLUETOOTH_CONNECT`). Pasangkan adapter lebih dulu di Setelan Bluetooth HP; aplikasi hanya
  menampilkan perangkat yang sudah dipasangkan. Android 11 ke bawah memakai izin manifes biasa, tanpa dialog.
- **USB OTG:** colokkan adapter dengan kabel OTG, lalu tekan *Minta izin USB* pada perangkatnya. Dialog izin sistem
  muncul per perangkat. Hanya adapter CDC-ACM standar yang didukung.
- Aplikasi **tidak** meminta izin internet atau penyimpanan. Impor/ekspor memakai pemilih berkas sistem.

## 6. Memeriksa APK hasil build

Bila Anda punya Android SDK: `aapt2 dump badging app-debug.apk` harus menampilkan `package: name='com.ecustudio.mobile'`,
`versionName='0.2.0-fase2'`, `sdkVersion:'26'`, `targetSdkVersion:'36'`, dan izin `BLUETOOTH_CONNECT`
(plus `BLUETOOTH` dan `BLUETOOTH_ADMIN` yang hanya berlaku sampai Android 11). **Tidak boleh** ada izin `INTERNET`.

## 7. Setelah terpasang

1. Baca dan terima peringatan keselamatan.
2. Jalankan daftar uji di [VERIFIKASI.md](VERIFIKASI.md) bagian 5.
3. Ingat: versi ini **belum bisa membaca atau menulis ECU asli**. Mode SIMULASI memakai data buatan.
   Daftar keterbatasan ada di [DAFTAR_BUG_DAN_FITUR.md](DAFTAR_BUG_DAN_FITUR.md).
