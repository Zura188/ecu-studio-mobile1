# Pengujian

## 1. Tes otomatis `:core` (tanpa Android)

Dua cara menjalankan, dengan kode tes yang sama:

**Gradle (dipakai GitHub Actions, JUnit 4 asli):**
```
./gradlew :core:test --no-daemon --stacktrace
```

**Lokal tanpa Gradle (kompilator Kotlin + runner sederhana):**
```
KOTLINC=/jalur/ke/kotlinc ./tools/local-test/run-core-tests.sh
```
Skrip ini: gagal bila kompilasi gagal (tidak ada `|| true`), menghitung `PASS`/`FAIL` dari keluaran mentah, dan
mewajibkan jumlah lulus sama dengan jumlah `@Test` di sumber. `MiniRunner` meniru aturan JUnit 4 (kelas dan method
`@Test` harus `public`, tanpa parameter, tipe kembalian `void`) agar kegagalan "method tes tidak `void`" ketahuan lokal.

Hasil 0.2.0-fase2: **174 lulus, 0 gagal, 13 kelas** (Kotlin 2.0.21 dan 1.9.25, JDK 21). Rincian per kelas di
[VERIFIKASI.md](VERIFIKASI.md). Ingat: Gradle belum pernah dijalankan di lingkungan pengembangan.

### Menulis tes baru

- Method tes **harus berbadan blok dan tidak mengembalikan nilai**. Jangan menulis `fun uji() = assertFailsWith<...> { }`
  atau `fun uji() = TestData.withTempDir { ...; assertFailsWith(...) }`: tipe kembaliannya bukan `Unit`, dan JUnit 4
  menolaknya ("Method ... should be void"). Tutup dengan pernyataan yang menghasilkan `Unit`, atau tulis `{ ... }`.
- Tes memakai data buatan sendiri; tidak boleh menyiratkan fakta tentang ECU Honda.

## 2. Tes UI

**Belum ada tes UI otomatis (Compose/instrumented).** Alasannya: kode `:app` belum pernah dikompilasi di lingkungan
pengembangan, dan tes instrumented butuh emulator/perangkat. Gantinya ada daftar uji manual terperinci di
[VERIFIKASI.md](VERIFIKASI.md) bagian 5 (termasuk pilihan blok, RPM Tester, analisis log, log komunikasi).

Logika yang dulu mudah salah di UI sudah dipindahkan ke `:core` agar teruji: pemetaan sentuhan ke sel (`GridGeometry`),
dasar blok geser (`beginBlock`/`dragBlock`), papan klip, penguji RPM, pemutar log.

## 3. Build APK dan CI

Workflow `.github/workflows/build-apk.yml` punya dua pekerjaan terpisah: `core-test` (`:core:test`) dan `apk`
(`:app:assembleDebug`, langkah *Periksa APK*, unggah `app-debug.apk`). Cara lengkap: [INSTALASI.md](INSTALASI.md).
**APK belum pernah dibuat oleh saya; klaim hanya sah bila artifact benar-benar ada.**

## 4. Yang belum diuji (jujur)

Kompilasi `:app`; jalan di HP/Android 16; gestur geser blok; tachometer dan perulangan 20 Hz; USB/Bluetooth dengan
adapter nyata; apa pun tentang ECU asli; persistensi Room antar-restart; kinerja pada HP kelas bawah.
