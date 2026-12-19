# Dukungan hardware

**Tidak ada adapter atau ECU yang sudah diuji.** Dokumen ini mencatat apa yang ada di kode, bukan apa yang terbukti
bekerja. Aplikasi tidak mengklaim kompatibilitas dengan adapter atau ECU mana pun.

## Adapter

| Jalur | Di kode | Diuji pada hardware | Catatan |
|---|---|---|---|
| USB OTG, kelas CDC-ACM standar | Ada (`UsbCdcAcmDriver`) | **Belum** | Izin lewat dialog sistem. Baud rate dapat diatur (300–4.000.000). Setup gagal melepas interface yang sudah diklaim; `SET_LINE_CODING` harus menerima 7 byte; kirim bulk berhenti bila tidak ada kemajuan. |
| Bluetooth Classic SPP (UUID `00001101-0000-1000-8000-00805F9B34FB`) | Ada (`BluetoothSppDriver`) | **Belum** | Perangkat harus sudah dipasangkan. Android 12+: izin `BLUETOOTH_CONNECT`. `BLUETOOTH_SCAN` tidak diminta (tidak ada pemindaian). |
| Bluetooth Low Energy | **Tidak ada** | - | Tiap adapter BLE memakai UUID layanan sendiri; tidak boleh diasumsikan. |
| FTDI (FT232) | **Tidak ada** | - | Butuh driver khusus. Tampil di daftar dengan catatan "driver belum tersedia". |
| CH340 / CH341 | **Tidak ada** | - | Sama. |
| CP210x | **Tidak ada** | - | Sama. |

Driver FTDI/CH34x/CP210x sengaja **tidak dikirim**: kode transfer USB yang tidak bisa diuji pada chip aslinya adalah
risiko, dan bagian terpenting (urutan perintah inisialisasi per chip) tidak boleh ditebak.

## Batas yang ditegakkan kode

- Tidak ada fungsi kirim data bebas ke adapter; layar Koneksi hanya memantau byte masuk (hanya-baca).
- Mode `ECU_REAL` tidak dapat dicapai: daftar `ProtocolAdapter` kosong. `attachEcu` selalu ditolak dengan alasan.
- RPM, sensor, dan DTC dari ECU **tidak tersedia**; layar menampilkan "tidak tersedia", bukan angka.
- Status "terhubung ke adapter" (`ADAPTER`) tidak pernah ditampilkan sebagai "terhubung ke ECU".
- Log komunikasi hanya memuat kejadian jalur adapter (izin, koneksi, putus, error baca).

## Android

| Hal | Nilai |
|---|---|
| minSdk / compileSdk / targetSdk | 26 / 36 / 36 (Android 16) |
| Izin manifes | `BLUETOOTH` dan `BLUETOOTH_ADMIN` (maks API 30), `BLUETOOTH_CONNECT`. Tidak ada `INTERNET`. USB tidak butuh izin manifes. |
| Fitur | `android.hardware.usb.host` dan `android.hardware.bluetooth` bersifat opsional (aplikasi tetap terpasang tanpa keduanya) |

## Cara menaikkan dukungan sebuah ECU (ringkas)

Lihat bagian 6 di [VERIFIKASI.md](VERIFIKASI.md): bukti (dump asli, hash, bench) → catatan verifikasi → level
kompatibilitas naik satu per satu. Tanpa itu, profil tetap hanya-simulasi.

## Yang dibutuhkan untuk menguji hardware

1. HP Android dengan USB host (OTG) dan kabel OTG, atau adapter Bluetooth Classic yang sudah dipasangkan.
2. Adapter yang kelasnya CDC-ACM standar (cek lewat log komunikasi: bila driver tidak ada, aplikasi menyebut alasannya).
3. Untuk ECU: dump ECU asli, ECU di meja uji (bench), spesifikasi protokol terverifikasi. Belum ada satu pun.
