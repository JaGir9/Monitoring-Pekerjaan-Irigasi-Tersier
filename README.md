# Monitoring Pekerjaan Irigasi Tersier

<p align="center">
  <img src="docs/logo-jagir9.svg" alt="Logo JaGir9" width="220">
</p>

<p align="center"><strong>Powered by JaGir9</strong><br>
Develop • Innovate • Build</p>

[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Platform: Android](https://img.shields.io/badge/Platform-Android%207.0%2B-brightgreen.svg)](#instalasi)
[![Offline](https://img.shields.io/badge/Offline-tanpa%20internet-blue.svg)](#fitur)

Aplikasi Android untuk memantau progres pekerjaan rehabilitasi jaringan
irigasi tersier per STA (stationing), sisi kiri dan kanan saluran, lengkap
dengan strip map, rekap progres, dan ekspor laporan.

Semua data diisi manual oleh pengguna dan tersimpan lokal di HP.
Aplikasi bekerja **sepenuhnya offline** dan **tidak meminta permission
apa pun** — tidak ada GPS, kamera, internet, atau akun.

Logo JaGir9 tampil besar di halaman GitHub ini dan kecil di bagian bawah aplikasi dengan tulisan **Powered by JaGir9**, tanpa mengganggu strip map maupun laporan.

Instalasi baru mulai dari **kosong/0**: belum ada nama pekerjaan, lokasi,
CPCL, maupun segmen. Pengguna mengisi sendiri sesuai pekerjaan di lapangan.
Memperbarui aplikasi (install menimpa versi lama) tidak menghapus data yang
sudah tersimpan.

## Fitur

- **Banyak Pekerjaan/PokTan** tersimpan sekaligus tanpa batas buatan
  (Pekerjaan 1, 2, 3, dan seterusnya). Di dalam satu PokTan bisa ada
  **banyak lokasi** (Lokasi A, B, C, D, E, dan seterusnya) tanpa ganti
  pekerjaan: ketuk tombol lokasi untuk pindah, tombol **+ LOKASI** untuk
  menambah nama lokasi, CPCL, dan STA awal (STA akhir otomatis), tahan
  tombol lokasi untuk edit/hapus. Tiap lokasi mempunyai strip map,
  segmen, pengecualian, titik ukur, dan volume sendiri, jadi STA yang
  sama-sama mulai 0+000 tidak tercampur. Bila lokasinya lebih dari satu,
  tombol **SEMUA** menampilkan total gabungan PokTan, hasil akhir
  material gabungan, lalu kartu rincian tiap lokasi; ketuk kartu lokasi
  untuk mengisi lokasi itu. Satu lokasi tampilannya tetap seperti
  sebelumnya tanpa halaman gabungan. Data lama otomatis menjadi Lokasi A.
- **Data lokasi per pekerjaan**: Nama Pekerjaan, Kabupaten, Kecamatan,
  Desa, D.I., PokTan, CPCL (meter), dan STA awal. CPCL adalah panjang
  saluran satu sisi, jadi target kiri = CPCL, target kanan = CPCL, dan
  **total m lari = 2 × CPCL** dihitung otomatis. STA akhir otomatis
  STA awal + CPCL. **STA minus/ke belakang** didukung penuh, misalnya
  STA awal `-0+100`, CPCL 300 m, STA akhir `0+200`; segmen,
  pengecualian, titik ukur (`-0` + `050` = STA `-0+050`), strip map,
  Detail Per 5 m, dan ekspor berjalan melewati 0+000 tanpa mengubah
  rumus panjang/volume/material.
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
- **Volume terpasang dari titik ukur STA** (di bawah rekap): tambah /
  edit / hapus titik ukur per pekerjaan, tersimpan lokal dan bisa
  dilanjutkan kapan pun. Tiap titik berisi STA titik dua kotak angka
  depan + belakang dengan tanda `+` default di tengah (form dibuka
  `0 + 000`, tanpa nama bebas; kotak boleh kosong atau `0`/`00`/`000`
  yang semuanya dianggap nol, belakang `50` tersimpan `STA 0+050` dan
  `69,8` menjadi `STA 0+069,8`; penjelasan cara isi tertutup secara
  default dan diklik baru muncul ke bawah), tanggal ukur yang dipilih
  lewat klik kalender tahun/bulan/tanggal (titik baru default tanggal
  sekarang dari HP, edit titik lama tetap tanggal tersimpan), sket
  tipikal penampang sebagai patokan posisi dimensi di form titik ukur
  dengan angka label terisi otomatis mengikuti isian (mis. b1 0,527
  langsung tampil pada label b1), dan sket yang sama tampil di halaman
  Volume Terpasang terisi rata-rata hasil akhir semua titik
  (garis plesteran/acian menyambung dari atas a1/a2 ke dinding dalam H,
  warnanya mengikuti warna jenis Plesteran/Acian pada pekerjaan aktif;
  default biru `#1E88E5` dan hijau `#43A047`), dan dimensi penampang
  meter koma desimal: a1, a2
  (lebar atas pasangan kiri/kanan), b1, b2 (lebar bawah pasangan
  kiri/kanan), H, t, serta B1 (lebar bukaan atas saluran) dan B2
  (lebar dasar saluran) yang opsional. B1/B2 hanya dimensi tercatat:
  tersimpan, dirata-rata, dan ditampilkan, **tidak dipakai hitungan**
  volume, plesteran, acian, maupun material. Titik baru **digabung**
  dengan titik
  lama: rata-rata tiap dimensi dihitung dari semua titik, dan jumlah
  titik + rata-ratanya ditampilkan. Hanya **volume terpasang** yang
  dihitung — tanpa material masuk / sisa stok:
  - Pasangan batu (m³): kiri = (rata a1 + rata b1) / 2 x (rata H +
    rata t) x panjang pasangan kiri; kanan memakai a2/b2.
  - Plesteran dan acian (m², hanya dalam + atas): lebar sisi = tinggi
    terpilih + lebar atas pasangan rata-rata sisi itu, selalu rata a1
    (kiri) / rata a2 (kanan). Tinggi dipilih terpisah untuk plesteran
    dan acian: H saja (default), H + t, atau manual.
  - Panjang tiap pekerjaan per sisi otomatis dari segmen jenis itu
    (digabung, pengecualian yang mengenai jenis itu mengurangi,
    dipotong rentang STA), dan bisa dioverride manual per sisi
    (kosong = otomatis). Jenis dicari dari id bawaan Pasangan Batu /
    Plesteran / Acian sehingga tahan diganti nama, dengan fallback nama
    bawaan bila id-nya sudah tidak ada.
  - Material terpakai: pasangan batu 1:4 per m³ = batu 1,200 m³,
    semen 163 kg, pasir 0,520 m³; plesteran 1:3 tebal 1,5 cm per m² =
    semen 7,776 kg, pasir 0,023 m³; acian per m² = semen 3,25 kg.
    Total batu, pasir, dan semen (kg dan zak utuh dibulatkan ke atas) ditampilkan.
    Sumber koefisien: AHSP Kementerian PUPR / SNI.
  - Tampilan hasil rapi: di ekspor PDF/PNG daftar titik menjadi
    **tabel titik STA** (kolom STA titik, baris a1/a2/b1/b2/H/t/B1/B2,
    maksimal 10 titik per tabel dan lanjut tabel berikutnya, kolom
    terakhir **Rata-rata** dari semua titik), lalu **sket tipikal
    potongan melintang** dinding bertitik memanjang ke atas dengan
    panah dimensi dan label terisi rata-rata otomatis (1 titik =
    angka titik itu, 3 titik = rata-rata 3 titik, dst.; B1/B2 kosong
    tampil `-` dan dirata-rata hanya dari yang terisi) serta kolom
    Rata-rata Dimensi Penampang. Garis plesteran/acian sket
    menyambung dari atas a1/a2 ke dinding dalam H dan warnanya
    mengikuti warna jenis Plesteran/Acian yang sedang dipakai di
    strip map, jadi ikut berubah bila warna jenisnya diubah.
    Sesudahnya tabel hasil kolom **Kiri | Kanan | Total** (angka
    sejajar kanan, pemisah ribuan Indonesia), lalu kotak kesimpulan
    **HASIL AKHIR** tanpa Volume Pasangan Batu, berisi urutan
    Volume Batu, Volume Pasir, Volume Semen, Volume Plesteran, dan
    Volume Acian dengan rincian terpakai terpisah jelas (pasir:
    pasangan + plesteran, acian tanpa pasir; semen: pasangan +
    plesteran + acian). Semen zak dibulatkan **ke atas** zak utuh
    (mis. 283,125 zak menjadi 284 zak). Di bawahnya ada
    **Detail Rumus & Koefisien** numerik: rincian pasangan batu,
    plesteran, dan acian kiri/kanan dengan rata-rata dimensi, panjang
    otomatis strip map (atau override manual), koefisien, hasil tiap
    material, total material, sumber, dan pembulatan semen paling
    bawah. Di aplikasi bisa dilipat; di PDF detailnya mulai halaman
    volume berikutnya sebelum Detail Strip Map Per 5 m. Berlaku sama
    di PNG Volume/Lengkap, teks/CSV, dan sheet Volume Excel sebagai
    teks berumus hidup yang ikut berubah bila input diedit.
    Satuan selalu ditulis m³ / m² pada angka hasil (label baris tanpa
    satuan dobel), dan warna pengecualian satu abu gelap kebiruan
    (#37474F, isian transparan + arsir silang) yang sama persis di
    pita strip map, legenda, swatch penjelasan pengecualian, daftar
    sisa, dan semua ekspor.
  - Belum ada titik ukur: kartu volume menampilkan keterangan sopan
    dan volume 0, tanpa error.
### Sket dimensi otomatis

![Sket dimensi otomatis pada form titik ukur dan rata-rata Volume Terpasang](docs/sket-dimensi-otomatis.svg)

Sket yang sama dipakai di dua tempat agar posisi dimensi tidak tertukar:

- **Form Tambah/Edit Titik Ukur:** label `a1`, `a2`, `b1`, `b2`, `H`, `t`,
  `B1`, dan `B2` terisi **langsung saat angka diketik**, sebelum tombol
  Simpan ditekan. Contoh pada gambar kiri: `b1` diisi `0,527`, label
  bawah kiri langsung menampilkan `b1 0,527`. Mengosongkan isian juga
  mengosongkan angka pada labelnya.
- **Halaman Volume Terpasang:** sket di bawah kotak rata-rata terisi
  **rata-rata hasil akhir semua titik**, sebelum tabel hasil. Contoh
  pada gambar kanan memakai rata-rata 10 titik: a1 0,312; a2 0,303;
  b1 0,413; b2 0,389; H 0,500; t 0,129; B1 0,655; B2 0,481.
- Arti label: `a1/a2` lebar atas pasangan kiri/kanan, `b1/b2` lebar
  bawah pasangan kiri/kanan, `H` tinggi dinding saluran, `t` tinggi
  pondasi, `B1` lebar bukaan atas saluran, dan `B2` lebar dasar saluran.
- Garis plesteran dan acian menyambung dari permukaan atas `a1/a2`,
  membelok ke dinding dalam setinggi `H`, sampai dasar saluran. Warna
  garis mengikuti warna jenis Plesteran/Acian yang sedang dipakai di
  strip map, bukan terkunci biru/hijau.
- `B1/B2` hanya dimensi tercatat dan dirata-rata dari titik yang
  mengisinya; keduanya tidak dipakai hitungan volume, plesteran, acian,
  maupun material.

- **Ekspor lengkap**, judulnya langsung nama pekerjaan:
  - **Gambar PNG** — pilihan Monitoring (kepala lokasi, strip map,
    legenda warna, penjelasan pengecualian bernomor, ringkasan rekap
    visual), Volume (detail volume terpasang saja), atau Lengkap
    (keduanya).
  - **PDF A4 landscape** — bila satu PokTan berisi lebih dari satu
    lokasi, dua halaman depan adalah ringkasan gabungan dan total
    volume/material per Lokasi A/B/C/D/E yang dijumlahkan ke TOTAL
    POKTAN (zak dari total kg), lalu detail tiap lokasi. Satu lokasi
    langsung halaman strip map + legenda + penjelasan
    pengecualian, halaman rekap berkartu, halaman detail volume
    terpasang (tabel titik STA + sket tipikal rata-rata, hasil,
    material), halaman **Detail Rumus & Koefisien** numerik, lalu
    **Detail Strip Map
    Per 5 m di paling akhir**: strip map yang sama diperbesar maksimum
    50 m per halaman dengan penggaris STA tiap 5 m, label segmen
    lengkap STA potongan halaman + panjang (tidak disingkat menjadi
    total), dan pita pengecualian sempit seperti eksisting lama cukup
    lebar untuk nama + STA + jarak di dalamnya. Untuk CPCL 200 m
    detailnya 4 halaman (0+000–0+050, 0+050–0+100, 0+100–0+150,
    0+150–0+200); daftar pengecualian/titik yang sangat banyak lanjut
    ke halaman tersendiri.
  - **Excel (.xlsx) berumus menyeluruh** — satu lokasi 9 sheet
    (Lokasi, Segmen,
    Pengecualian, Strip Map, Rekap, Volume, Sisa & Celah, Legenda & Warna,
    Petunjuk); multi-lokasi diawali sheet **Gabungan** berumus, lalu
    9 sheet per lokasi berawalan A/B/C dan seterusnya. Di semua sheet **sel kuning tinggal isi** menyesuaikan
    lapangan (dengan daftar turun Sisi/Jenis/tinggi plester-acian
    H saja / H + t / Manual) dan **sel hijau rumus hidup jangan
    ditimpa**, lengkap dengan baris kosong berumus siap tambah data:
    Lokasi (CPCL/STA → STA akhir, target, total m lari), Segmen
    (panjang + teks STA + peringatan tumpang tindih + ringkasan),
    Pengecualian (panjang + penanda kena per jenis + ringkasan),
    Strip Map per 5 m (pita Kiri/Kanan tiap jenis berwarna langsung terlihat
    dan berumus dari Segmen/Pengecualian; merah celah tengah, abu gelap
    pengecualian, abu terang belum diisi), Rekap (SUMIFS selesai, SUMPRODUCT pengecualian, target bersih,
    sisa, progres per sisi dan total m lari), Volume (titik ukur dengan
    kolom STA otomatis berumus, rata-rata AVERAGE, panjang dari
    Rekap/override, volume pasangan/plester/acian, material dari
    koefisien kuning yang bisa diedit, detail rumus/koefisien numerik
    berumus hidup + sumber AHSP PUPR/SNI), Sisa & Celah (panjang +
    rentang + total daftar berumus dan baris catatan manual; daftar
    celahnya sendiri catatan saat ekspor, tidak terbentuk ulang
    otomatis dari Segmen), Legenda (nama jenis berumus dari Rekap).
    Mengedit CPCL, STA segmen, atau dimensi titik di Excel langsung
    mengubah rekap, rata-rata, volume, dan material, jadi pekerjaan
    bisa dilanjutkan manual di komputer. Batasan jujur: segmen
    tumpang tindih sisi+jenis sama terhitung dobel di Excel (di
    aplikasi digabung) dan ditandai kolom Peringatan.
  - **CSV** dan **bagikan rekap teks** siap kirim, termasuk ringkasan
    volume terpasang, rumus, koefisien, dan sumbernya.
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
  Model.java                 Model data pekerjaan/segmen/pengecualian/titik ukur
  Volume.java                Volume terpasang + material terpakai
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
