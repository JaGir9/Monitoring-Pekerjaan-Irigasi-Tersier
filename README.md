# Monitoring Pekerjaan Irigasi Tersier

[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Platform: Android](https://img.shields.io/badge/Platform-Android%207.0%2B-brightgreen.svg)](#instalasi)
[![Offline](https://img.shields.io/badge/Offline-tanpa%20internet-blue.svg)](#fitur)

Aplikasi Android untuk memantau progres pekerjaan rehabilitasi jaringan
irigasi tersier per STA (stationing), sisi kiri dan kanan saluran, lengkap
dengan strip map, rekap progres, dan ekspor laporan.

Semua data diisi manual oleh pengguna dan tersimpan lokal di HP.
Aplikasi bekerja **sepenuhnya offline** dan **tidak meminta permission
apa pun** — tidak ada GPS, kamera, internet, atau akun.

Instalasi baru mulai dari **kosong/0**: belum ada nama pekerjaan, lokasi,
CPCL, maupun segmen. Pengguna mengisi sendiri sesuai pekerjaan di lapangan.
Memperbarui aplikasi (install menimpa versi lama) tidak menghapus data yang
sudah tersimpan.

## Fitur

- **Banyak pekerjaan/lokasi** tersimpan sekaligus tanpa batas buatan
  (Pekerjaan 1, 2, 3, dan seterusnya). Ketuk untuk membuka, tahan atau
  tombol ⋮ untuk ganti nama, duplikat, atau hapus. Pemilih pekerjaan
  berupa dialog dengan pencarian nama/PokTan/D.I./desa/CPCL, tampil
  maksimal 5 baris, sisanya di-scroll di dalam dialog.
- **Data lokasi per pekerjaan**: Nama Pekerjaan, Kabupaten, Kecamatan,
  Desa, D.I., PokTan, CPCL (meter), dan STA awal. CPCL adalah panjang
  saluran satu sisi, jadi target kiri = CPCL, target kanan = CPCL, dan
  **total m lari = 2 × CPCL** dihitung otomatis. STA akhir otomatis
  STA awal + CPCL.
- **Strip map kiri–kanan** per jenis pekerjaan dengan warna berbeda dan
  legenda otomatis. Jenis bawaan: **Galian Tanah** (cokelat),
  **Pasangan Batu** (oranye), **Plesteran** (biru), **Acian** (hijau).
  Jenis baru bisa ditambah dan warna tiap jenis bisa diedit manual
  (palet, slider RGB, input hex) dengan peringatan bila warna terlalu mirip.
- **Segmen pekerjaan** ditambah terpisah untuk sisi Kiri / Kanan /
  Keduanya, dengan STA awal–akhir atau STA awal + panjang, tanggal update,
  dan catatan. Setiap rentang STA ditampilkan bersama jaraknya, misalnya
  `STA 0+010 – 0+015 (5 m)`.
- **Bagian terlewat dibedakan**:
  - *Belum dikerjakan* — celah antar segmen terdeteksi otomatis, tampil
    arsir merah setelah ditandai, dan masuk daftar sisa pekerjaan.
  - *Pengecualian bukan pekerjaan* — misalnya jalan umum, jembatan,
    gorong-gorong, bangunan, pohon, atau alasan bebas seperti eksisting
    lama. Pita pengecualian hanya memotong baris jenis pekerjaan yang
    dicentang, mengurangi target bersih jenis itu, dan tidak dihitung
    belum selesai. STA berlanjut sesudahnya.
- **Penjelasan pengecualian** di bawah strip map hasil ekspor: daftar
  bernomor otomatis urut STA, satu baris per lokasi, tidak digabung
  walaupun namanya sama, misalnya
  `1. Eksisting Lama • Kanan • Galian Tanah • STA 0+010 - STA 0+015 (5 m)`.
- **Dua tampilan strip map**: *Per Tanggal Update* (segmen tampil apa
  adanya per tanggal) dan *Keseluruhan (kumulatif)* (segmen yang nyambung
  digabung; yang terpotong pengecualian atau terlewat tetap terpisah).
- **Rekap visual** seperti tampilan aplikasi: kartu Total m Lari
  (Kiri + Kanan), Sisi Kiri, dan Sisi Kanan, masing-masing per jenis
  pekerjaan dengan selesai, sisa, persen, target kotor vs bersih, dan
  progress bar berwarna.
- **Ekspor lengkap**, judulnya langsung nama pekerjaan:
  - **Gambar PNG** — kepala lokasi, strip map, legenda warna, penjelasan
    pengecualian bernomor, dan ringkasan rekap visual.
  - **PDF A4 landscape** — halaman strip map + legenda + penjelasan
    pengecualian, lalu halaman rekap berkartu; daftar pengecualian yang
    sangat banyak lanjut ke halaman tersendiri.
  - **Excel (.xlsx) berumus** — 7 sheet (Lokasi, Segmen, Pengecualian,
    Rekap, Sisa & Celah, Legenda & Warna, Petunjuk) dengan rumus hidup,
    baris kosong berumus siap isi manual, sel kuning untuk input dan
    hijau untuk rumus. Rekap berubah otomatis bila CPCL/segmen diedit
    di Excel, jadi pekerjaan bisa dilanjutkan manual di komputer.
  - **CSV** dan **bagikan rekap teks** siap kirim.
- **Responsif** untuk portrait, landscape, tablet, dan font sistem besar;
  dialog dan daftar menyesuaikan ukuran layar dan bisa di-scroll.
- **Offline dan privat**: data hanya tersimpan di perangkat, tidak ada
  permission, tidak ada iklan, tidak ada pelacakan.

## Instalasi

1. Unduh file APK dari halaman
   [Releases](https://github.com/JaGir9/Monitoring-Pekerjaan-Irigasi-Tersier/releases)
   repo ini (bila rilis sudah diterbitkan), atau build sendiri dari source
   seperti di bawah.
2. Buka file APK di HP Android (Android 7.0 / API 24 ke atas) dan izinkan
   instalasi dari sumber tersebut bila diminta.
3. Aplikasi mulai dari kosong/0 — isi lokasi pekerjaan pertama lewat
   tombol **Edit Lokasi**, lalu tambahkan segmen per sisi dan jenis.

> **Catatan tanda tangan:** APK rilis di repo ini ditandatangani dengan
> kunci debug (sideload manual), bukan kunci rilis Play Store. Bila
> sebelumnya memasang APK hasil build lokal dengan kunci berbeda, Android
> bisa menolak install menimpa; cadangkan data lebih dulu sebelum
> uninstall, karena uninstall menghapus data aplikasi.

## Build dari source

Prasyarat: JDK 17+ dan Android SDK platform 35 + build-tools 35.0.0.
Build manual tanpa Gradle (aapt2 → javac → d8 → zipalign → apksigner):

```bash
export JAVA_HOME=/path/ke/jdk
export ANDROID_HOME=/path/ke/android-sdk
./build.sh
```

Hasil APK ditulis ke `~/workspace/your_files/` secara default, atau ke
path yang diberikan sebagai argumen pertama `./build.sh /path/keluar.apk`.
`build.sh` menjalankan tes logika JVM lebih dulu, lalu membangun dan
memverifikasi APK (apksigner + badging). Kunci `debug.keystore` dibuat
lokal saat build pertama dan dipakai ulang agar update bisa install
menimpa; file itu tidak boleh dibagikan atau di-commit.

## Struktur proyek

```text
AndroidManifest.xml          Manifest aplikasi (tanpa permission)
build.sh                     Build manual + tes logika + verifikasi
res/                         Ikon dan tema
src/id/nexcore/stripmap/
  MainActivity.java          Antarmuka utama
  StripMapView.java          Gambar strip map
  Model.java                 Model data pekerjaan/segmen/pengecualian
  Workspace.java             Banyak pekerjaan + penyimpanan JSON lokal
  Logic.java                 Logika murni (STA, rekap, celah, warna)
  ExportPlan.java            Rencana tata letak ekspor
  ExportRenderer.java        Render ekspor PNG/PDF
  XlsxExport.java            Ekspor Excel .xlsx berumus
test/id/nexcore/stripmap/
  LogicTest.java             Tes logika JVM (kasus bernama)
tools/preview/               Harness pratinjau ekspor di JVM (bukan bagian APK)
```

Package aplikasi: `id.nexcore.stripmap`, minSdk 24, targetSdk 35.

## Lisensi

Proyek ini dirilis di bawah **MIT License** — lihat file [LICENSE](LICENSE).

Penjelasan sederhana: siapa pun boleh memakai, menyalin, mengubah,
menggabungkan, menerbitkan, membagikan, dan bahkan menjual salinan
perangkat lunak ini, termasuk untuk keperluan komersial, asalkan
pemberitahuan hak cipta dan teks lisensi MIT tetap disertakan dalam
salinan atau bagian substansial perangkat lunak tersebut.

Perangkat lunak ini disediakan **"apa adanya" (as is), tanpa garansi
apa pun**, tersurat maupun tersirat. Penulis/pemegang hak cipta tidak
bertanggung jawab atas klaim, kerusakan, atau kewajiban lain yang timbul
dari pemakaian perangkat lunak ini.
