# Audit kode (Fase 1 dari prompt master) — sebelum perubahan 0.2.0

Audit dilakukan dengan membaca kode sumber proyek yang ada (bukan dengan menjalankan aplikasi). Status memakai skema
IMPLEMENTED / SIMULASI / HARDWARE PENDING / UNSUPPORTED.

## Yang sudah jalan (dipertahankan, tidak dihapus)

Profil Vario (125 LED Old ISS dan Non-ISS, 150 LED Old, 110 FI, dan lainnya), Idle Tuning, mapping Fuel/Ignition/AFR
dengan 2D/3D/bandingkan/riwayat, USB OTG (CDC-ACM), Bluetooth SPP, ECU Database (Room), file manager + backup, hex
reader, editor biner terkunci, logger CSV, Live SIMULASI 5 kanal, peringatan keselamatan, `FeatureBoard`.

## Masalah dan celah yang ditemukan

| # | Temuan | Akibat | Penanganan di 0.2.0 |
|---|---|---|---|
| 1 | Hanya bisa memilih **satu sel per ketukan**, atau satu baris/kolom penuh | Pengguna tidak bisa memilih blok sel; ini masalah yang dilaporkan | Mode Rentang, Geser blok, `selectRect`, `dragBlock` |
| 2 | Tidak ada salin/tempel, reset sel terpilih, interpolasi, balik pilihan | Penyuntingan banyak sel lambat | Ditambahkan di `MapEditorSession` + tes |
| 3 | Tidak ada RPM tester/tachometer; tidak ada pemisahan RPM simulasi vs RPM ECU | Permintaan fitur | `RpmTester`, `ActualRpm`, layar RPM |
| 4 | Live SIMULASI hanya 5 kanal (tanpa MAP, IAT, injector, pengapian, beban, status sensor) | Kurang dari daftar parameter | 11 kanal + `SensorCheck` |
| 5 | Log hanya bisa direkam, diekspor, dihapus; tidak ada putar ulang atau bandingkan | Analisis tidak mungkin | `LogPlayer`, `LogAnalysis`, layar Analisis Log |
| 6 | `FeatureState` (AVAILABLE/LOCKED/NOT_IMPLEMENTED) tidak sama dengan skema 4 status yang diminta | Label tidak seragam | `FeatureBoard` 4 status + baris fondasi tuning |
| 7 | Tidak ada log komunikasi, tidak ada sambung ulang; pembacaan adapter berhenti tanpa pemberitahuan | Sulit mendiagnosis koneksi | `CommLog`, panel log, tombol sambung ulang, pesan saat baca berhenti |
| 8 | Bilah bawah memuat Idle dan File, tidak ada tempat untuk RPM/Live | Navigasi satu tangan | Bilah: Dasbor, Mapping, RPM, Live, Koneksi; Idle/File/ECU/Fitur dari Dasbor |
| 9 | `MiniRunner` tidak menegakkan aturan JUnit 4 (`void`) | Tes lulus lokal tetapi gagal di Gradle | Ditegakkan; tes yang melanggar diperbaiki |
| 10 | `setHexSource` bentrok dengan setter properti (JVM platform declaration clash) | Galat build di CI | Diganti `updateHexSource` (dari perbaikan pengguna) |
| 11 | Driver USB: loop bisa macet pada transfer 0 byte; interface tidak dilepas bila setup gagal | Risiko macet/bocor sumber daya | Perbaikan pengguna diadopsi |

## Belum ada (tidak dikerjakan pada 0.2.0, dengan alasan)

- Driver BLE, FTDI, CH34x, CP210x: tidak dikirim tanpa hardware untuk menguji.
- Peta 1D umum berbasis TPS/RPM selain kurva idle; bandingkan dua file ECU biner; bidang "dukungan hardware" per profil.
- Semua jalur ECU asli (identifikasi, live, DTC, tulis, flashing): butuh protokol dan ECU terverifikasi.
- Tes UI otomatis.
