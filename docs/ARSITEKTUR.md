# Arsitektur ECU Studio Mobile

Dokumen ini menjelaskan bagaimana aplikasi disusun, aturan yang ditegakkan oleh kode, dan di mana
fitur baru boleh ditambahkan. Status uji ada di [VERIFIKASI.md](VERIFIKASI.md).

## 1. Prinsip

1. **Jujur terhadap data.** Tidak ada protokol ECU, checksum, alamat memori, atau ukuran file yang dikarang.
   Semua field teknis profil (`ecuType`, `protocol`, `fileFormat`, `expectedFileSize`, `checksum`, parameter)
   bernilai `null` / kosong sampai ada bukti.
2. **Simulasi dan ECU asli dipisahkan oleh kode**, bukan hanya oleh label. Data berlabel SIMULASI tidak pernah
   masuk jalur ECU asli.
3. **Logika terpisah dari Android.** Semua aturan penting ada di `:core` (Kotlin/JVM murni) agar bisa diuji
   tanpa perangkat. `:app` hanya menampilkan dan menghubungkan.
4. **Fitur yang belum ada tidak diberi tombol.** Statusnya ditampilkan di layar *Status Fitur* sebagai
   *Terkunci* atau *Belum diimplementasikan*.
5. **Offline.** Manifest tidak meminta izin `INTERNET`. Seluruh fitur lokal berjalan tanpa jaringan.

## 2. Modul dan lapisan

```
┌──────────────────────────── :app (Android) ────────────────────────────┐
│  ui/  (Compose, 10 layar)                                                │
│    │                                                                    │
│  AppViewModel  ──►  data/ (Room: profil, verifikasi, mapping tersimpan) │
│    │           ──►  comm/ (driver USB CDC-ACM, Bluetooth SPP, pemindai) │
└────┼────────────────────────────────────────────────────────────────────┘
     │ hanya bergantung ke
┌────▼──────────────────────── :core (Kotlin/JVM) ────────────────────────┐
│ profile  table  history  codec  session  files  checksum  comm  sim  log │
└─────────────────────────────────────────────────────────────────────────┘
```

Pemetaan ke pemisahan komponen pada spesifikasi proyek:

| Komponen spesifikasi | Lokasi |
|---|---|
| Frontend | `app/.../ui` |
| Backend (orkestrasi) | `app/.../AppViewModel.kt` |
| ECU Database | `core/.../profile` + `app/.../data` (Room) |
| Mapping Engine | `core/.../table`, `history`, `session`, `codec` |
| Communication Engine | `core/.../comm` + `app/.../comm` |
| File Management | `core/.../files`, `checksum` |
| Diagnostic Engine | **Sebagian.** Log komunikasi jalur adapter (`CommLog`) dan kewajaran sensor (`SensorCheck`) ada; DTC Scanner dan identifikasi ECU belum punya kode (butuh protokol terverifikasi). |

### Paket `:core`

| Paket | Isi |
|---|---|
| `profile` | `EcuProfile`, `ParameterDef`, `VerificationRecord`, `CompatibilityStatus`, `Feature`, `FeatureGate`, `BuildPolicy`, `ProfileRegistry`, `VarioCatalog` (9 profil), `FeatureBoard` |
| `table` | `MapTable` (tak-berubah, validasi batas, interpolasi bilinear, `setCells`, `interpolate`), `SafetyAdvisor`, `MapDiff`, `Curve1D`, `GridGeometry`/`GridHit` (pemetaan sentuhan ke sel) |
| `history` | `MapHistory`: undo/redo dan daftar versi |
| `codec` | `MapCodec`: format `.ecumap` milik aplikasi |
| `session` | `MapEditorSession` (pilihan blok, salin/tempel, reset sel, interpolasi), `CurveEditorSession`, `LiveBuffer` |
| `files` | `EcuFileManager`, `FileCompatibility`, `EcuFileEditor`, `HexDump` |
| `checksum` | `Checksums` (SUM8, SUM16, XOR8, CRC16-CCITT-FALSE, CRC32), `Hashing` (SHA-256) |
| `comm` | `Transport`, `AdapterDriver`, `ProtocolAdapter`, `ConnectionManager`, `SessionMode`, `CommLog` |
| `sim` | `Simulation` (tabel dan file SIMULASI), `SimLive` (11 kanal), `SensorCheck`/`SensorStatus` |
| `rpm` | `RpmTester` (penguji RPM SIMULASI), `ActualRpm` (RPM ECU: selalu tidak tersedia), `RpmSource` |
| `log` | `LiveDataLogger`/`LiveDataLogReader` (CSV dengan header mode), `LogAnalysis` (statistik, perbandingan, nilai-terhadap-RPM), `LogPlayer` (putar ulang), `AnalysisReport` |

Algoritma checksum di atas adalah algoritma generik. Aplikasi **tidak** mengklaim ECU Honda memakai salah satunya;
pemilihan algoritma, rentang, dan lokasi penyimpanan baru berlaku bila sebuah profil memuat `ChecksumSpec`
terverifikasi.

## 3. Tangga kompatibilitas dan gerbang fitur

```
UNSUPPORTED → IDENTIFIED → FILE_VERIFIED → HW_READ_VERIFIED → HW_WRITE_VERIFIED
   (0)           (1)           (2)               (3)                (4)
```

Status **dihitung** dari daftar `VerificationRecord` milik profil, bukan disimpan sebagai nilai bebas:

- Rantai harus tanpa celah. `withVerification` menolak lompat level.
- Setiap catatan wajib berisi `note`, `verifiedBy`, `dateIso`. Dari `FILE_VERIFIED` ke atas wajib ada
  `evidenceSha256` (SHA-256 dari berkas bukti, misalnya dump hasil baca) berformat valid.
- Prasyarat data profil per level:

| Level | Prasyarat pada profil |
|---|---|
| IDENTIFIED | `ecuType` atau `partNumber` terisi |
| FILE_VERIFIED | `fileFormat` dan `expectedFileSize` terisi |
| HW_READ_VERIFIED | `protocol` terisi |
| HW_WRITE_VERIFIED | `protocol` dan `checksum` terisi |

**Batas yang harus dipahami:** kode memastikan bukti *ada dan berformat benar*. Kode tidak bisa menilai apakah
bukti itu benar. Kejujuran isi catatan menjadi tanggung jawab orang yang memasukkannya.

`FeatureGate.check(profile, feature)` mengembalikan `GateResult(allowed, reason)`:

| Fitur | Level minimum |
|---|---|
| `FILE_MAP_EDIT` (edit biner) | FILE_VERIFIED |
| `HW_READ`, `LIVE_DATA_REAL`, `DTC_REAL` | HW_READ_VERIFIED |
| `FLASH` | HW_WRITE_VERIFIED **dan** `BuildPolicy.FLASHING_IMPLEMENTED == true` |

`BuildPolicy.FLASHING_IMPLEMENTED` bernilai `false` dan tidak ada kode flashing. Flashing tetap ditolak pada
profil mana pun.

## 4. Koneksi

```
NONE ──startSimulation()──────────────────────► SIMULATION ──disconnect()──► NONE
NONE ──connectAdapter(driver cocok, izin ok)──► ADAPTER_LINK_ONLY ──disconnect()──► NONE
ADAPTER_LINK_ONLY ──attachEcu()──► ECU_REAL
        syarat: FeatureGate HW_READ lolos  DAN  ada ProtocolAdapter terverifikasi
                DAN  handshake() = Ok
```

- Simulasi dan adapter saling eksklusif: sesi aktif harus diputus dulu.
- `ConnectionManager` dibuat dengan daftar `ProtocolAdapter` **kosong**, sehingga `ECU_REAL` tidak dapat dicapai
  pada versi ini. Itu disengaja.
- `ADAPTER_LINK_ONLY` hanya berarti jalur byte ke adapter terbuka. Tidak ada komunikasi ECU.
- Driver aplikasi: `UsbCdcAcmDriver` (hanya CDC-ACM standar; baud adalah pengaturan jalur, bukan klaim tentang ECU)
  dan `BluetoothSppDriver` (Bluetooth Classic SPP, UUID `00001101-0000-1000-8000-00805F9B34FB`).
- Antarmuka `Transport.write` ada untuk protocol adapter di masa depan, tetapi **tidak ada kode UI atau ViewModel
  yang memanggilnya**. Layar Koneksi hanya membaca byte masuk (pemantau hanya-baca).
- Belum ada: BLE, adapter berchip FTDI / CH34x / CP210x. Adapter itu tampil di daftar dengan catatan
  "driver belum tersedia".

## 5. Keamanan file ECU

`EcuFileManager` menyimpan berkas di `filesDir/ecu/` dengan tiga folder: `originals/`, `working/`, `meta/`.

- Impor menolak file kosong dan file di atas 64 MiB. Duplikat (hash sama) dikenali, bukan ditimpa.
  Original ditulis lewat berkas sementara; hash dihitung ulang setelah menulis dan baru dipindahkan ke nama akhir.
- **Original** disimpan sekali, hanya-baca, bernama `<sha256>.bin`. `verify` menghitung ulang hash;
  `readOriginalVerified` hanya mengembalikan byte bila hash masih cocok.
- **Salinan kerja** dibuat dari original. Ukurannya harus sama dengan original. Bisa dipulihkan ke original kapan saja.
- **Editor biner** (`EcuFileEditor.patch`) hanya berjalan bila `FileCompatibility` menyatakan `Compatible`:
  profil ≥ FILE_VERIFIED, ukuran file sama dengan `expectedFileSize`, dan checksum profil valid. Wilayah penyimpanan
  checksum tidak boleh diedit manual; checksum dihitung ulang otomatis. Input tidak pernah diubah (hasil adalah salinan).
- Pada versi ini tidak ada profil terverifikasi, jadi editor biner selalu terkunci. Kodenya sudah diuji
  dengan profil uji di `:core`, bukan dengan data ECU nyata.

## 6. Mapping engine

- `MapTable` tak-berubah. Setiap edit menghasilkan tabel baru. Nilai di luar `[minValue, maxValue]` **ditolak**
  dengan pesan, tidak dipotong diam-diam. `valueAt(rpm, beban)` memakai interpolasi bilinear.
- `SafetyAdvisor` memberi peringatan heuristik: avans pengapian tinggi, campuran kurus, lompatan tajam antar sel,
  lompatan pada kurva idle. Ini heuristik umum, **bukan batas pabrikan**, dan tidak menjamin keamanan mesin.
- `MapHistory` menyimpan undo/redo dan daftar versi. `MapDiff` membandingkan dengan original.
- `.ecumap` adalah format teks milik aplikasi (bukan format ECU):

```
ECUSTUDIO-MAP 1
origin: SIMULASI | USER
name / kind / unit / load_label / decimals / min / max
rpm: ...      load: ...      row: ... (satu baris per beban)
sha256: <SHA-256 dari semua baris sebelumnya>
```

  Saat impor, hash, header, field, dan angka divalidasi. File rusak atau diubah di luar aplikasi ditolak
  dengan `MapFormatException`.

## 7. Lapisan aplikasi

- **State:** `AppViewModel` (AndroidViewModel) memegang state Compose. Sesi yang dapat berubah (mapping, idle, live)
  memakai penghitung revisi (`mapRev`, `idleRev`, `liveRev`) agar tampilan ter-update.
- **Thread:** operasi berat berjalan di `Dispatchers.IO` lewat `io {}` / `busyIo {}`; hasil kembali ke Main.
- **Penyimpanan:**
  - Room `ecu_studio.db` versi 1: tabel `profiles`, `verifications` (kunci `profileId`+`level`), `saved_maps`.
    Skema belum diekspor (`exportSchema = false`); perubahan skema berikutnya wajib disertai migrasi.
  - Berkas: `filesDir/ecu/` (file ECU) dan `filesDir/logs/` (log CSV).
  - `SharedPreferences` `ecu_studio`: `disclaimer_ok`, `selected_profile`, `idle_values`.
- **Impor/ekspor** memakai Storage Access Framework (`OpenDocument` / `CreateDocument`), tanpa izin penyimpanan.
- **Izin:** `BLUETOOTH_CONNECT` diminta saat dibutuhkan (Android 12+), izin USB lewat dialog sistem.
- **Navigasi:** state-based (`Route`), 10 layar: Dasbor, Mapping, Idle, File, Koneksi, ECU, Live, Status Fitur,
  RPM Tester, Analisis Log. Bilah bawah memuat 5 tab (Dasbor, Mapping, RPM, Live, Koneksi); Idle, File, Database ECU,
  Status Fitur, dan Analisis Log dibuka dari ubin Dasbor (Analisis Log juga dari layar Live).
- **Grafik:** heatmap, grafik 2D, dan permukaan 3D digambar dengan `Canvas` Compose (tanpa library 3D).

### Pemilihan sel di layar HP (0.2.0)

Tiga mode di `TableTab`: **Ketuk** (toggle per sel), **Rentang** (dua ketukan sudut; tabel boleh digulir di antaranya),
dan **Geser blok** (`BlockGrid`). `BlockGrid` memaskan tabel ke lebar layar (tanpa gulir mendatar, karena gulir
berebut gerakan dengan geser) dan memegang satu penangan sentuhan (`awaitEachGesture`) yang membaca posisi sentuh-awal
sebenarnya (tanpa "slop" sentuh-geser, sehingga sel awal tidak meleset). Pemetaan piksel → sel dihitung `GridGeometry`
di `:core` (diuji). Logika "dasar blok" (`beginBlock`/`dragBlock`) juga di `:core`, sehingga menggeser balik
mengecilkan blok dan mode "tambah" mempertahankan pilihan lama. `GridGeometry` diingat (`remember`) agar tidak
memulai ulang penangan sentuhan di tengah geseran.

### RPM Tester dan RPM ECU

`RpmTester` deterministik (`step(dtMs)`); `AppViewModel` menjalankan perulangan 50 ms saat Start dan menghentikannya
saat Stop, Reset, atau meninggalkan layar. RPM ECU asli ditangani terpisah oleh `ActualRpm.status(profil)` yang saat ini
**selalu** `Unavailable` (`BuildPolicy.ECU_LIVE_READ_IMPLEMENTED = false`). Tidak ada jalur kode yang menaruh angka
simulasi ke panel RPM ECU.

## 8. Titik perluasan

| Kebutuhan | Caranya |
|---|---|
| Profil ECU baru | Tambah di `VarioCatalog` / `ProfileRegistry` (mulai `UNSUPPORTED`), atau lewat layar ECU ("Tambah") untuk profil pengguna. |
| Driver adapter baru (BLE, FTDI, CH34x, CP210x) | Implementasikan `AdapterDriver` + `Transport`, daftarkan di daftar driver `AppViewModel`. Jangan mengasumsikan protokol sama antar adapter. |
| Protokol ECU baru | Implementasikan `ProtocolAdapter` **hanya setelah** protokol itu terverifikasi pada hardware asli dan profilnya mencapai HW_READ_VERIFIED. Daftarkan ke `ConnectionManager`. |
| Parameter terverifikasi (IACV/ISC, injektor, TPS, RPM limiter) | Isi `readableParams` / `writableParams` pada profil terverifikasi, lalu bangun layar yang memakainya. Jangan menebak alamat. |
| Flashing | Ubah `BuildPolicy.FLASHING_IMPLEMENTED` hanya dalam perubahan kode yang ditinjau, setelah HW_WRITE_VERIFIED dengan bukti, checksum terverifikasi, dan uji pada ECU bench. |
| Menaikkan status sebuah profil | Saat ini lewat perubahan kode (tambah `VerificationRecord`). Belum ada layar untuk menambah catatan verifikasi. |

## 9. Keputusan desain dan batasan

- **Rust JNI belum dipakai.** Pemrosesan file saat ini ringan dan sudah ditangani Kotlin; JNI akan menambah beban build
  tanpa manfaat terukur. Bisa dipertimbangkan bila analisis dump (Fase 2) terbukti lambat.
- **Format `.ecumap` milik aplikasi** dipilih agar tabel bisa disimpan dan dibagikan tanpa mengklaim format ECU.
- **Grafik 3D dengan Canvas** menghindari dependensi berat dan berjalan offline.
- **Batasan yang diketahui:** `:app` belum pernah dikompilasi dengan Android SDK asli; heuristik keselamatan bukan
  batas pabrikan; tampilan belum diuji pada tablet atau orientasi landscape; belum ada layar catatan verifikasi.
