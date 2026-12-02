# AeroCam
Capture Beyond Limits.

Versi 0.6.4: **tampilan kamera disusun ulang dengan ciri khas AeroCam**, ikon baru, popup kecil,
rasio foto, galeri internal, Live Photo, stabilisasi video, deteksi lensa, dan laporan perangkat.

> Status verifikasi: v0.4.1 sudah di-build di GitHub, terpasang di HP, dan dilaporkan aman.
> v0.6.0 berhasil di-build; v0.6.1 dan v0.6.2 sudah dilihat di HP lewat screenshot (tampilan
> dinilai masih terlalu klasik, terlalu ke bawah, dan popup terlalu besar). Fungsi 0.5.0-0.6.x
> belum ada laporan uji lengkap.
> v0.6.3 terpasang di HP tetapi layar preview hitam (sudut bulat menutupi gambar); diperbaiki di 0.6.4.
> v0.6.4 lolos tes logika, pemeriksaan resource, dan pemeriksaan tipe dengan stub AndroidX,
> tetapi **belum ada laporan build maupun uji di HP**. Tampilan barunya baru dilihat lewat simulasi.

## Tampilan dan pengaturan
- **Bar kaca ringkas** di atas berisi Flash, Live, Rasio, Alat, dan Pengaturan. Lebarnya mengikuti
  tombol yang tersedia. Putih = mati, lingkaran biru lembut = aktif, lencana = otomatis atau angka timer.
- **Preview bersudut bulat** yang naik ke bawah bar atas, tidak lagi turun ke dekat shutter.
  Bingkainya mengikuti rasio. Gambar tinggi (16:9, Video) boleh berlanjut ke belakang kontrol.
- **Popup kecil** (satu baris, titik biru jika aktif) muncul berjarak di dalam bagian atas gambar,
  tidak menempel pada tombol, hilang sendiri sekitar satu detik.
- Tombol **Alat** membuka baris Timer, Grid, Cahaya, Fokus, dan Stabil (Video) di bawah bar atas.
  Mengetuk preview menutupnya.
- **Kapsul zoom** melayang di dalam tepi bawah gambar; yang aktif berisi biru. Penggeser muncul saat
  angka yang sudah aktif diketuk lagi. Pinch tetap berfungsi.
- **Pemilih Video/Foto** ringkas dengan gelembung biru yang bergeser. Geser preview ke kiri atau kanan
  juga mengganti mode.
- **Shutter "Lensa Angin"**: cincin terbuka dengan satu titik, senada dengan ikon aplikasi, dan berputar
  sekali saat foto diambil (jika animasi aktif). Tombol ganti kamera ikut berputar.
- Jarak kontrol bawah menyesuaikan tinggi layar: lega di layar tinggi, rapat di layar pendek.
- Kaca dibuat dari gradien dan tepi berkilau. **Tidak ada blur langsung** di atas preview agar ringan.
- Pengaturan berupa lembar kaca berisi Foto, Video, Live Photo, Tampilan, Penyimpanan, dan Tentang.
  Latarnya satu cuplikan preview yang diburamkan sekali saat panel dibuka.
- Tampilan: intensitas kaca, Mode ringan (kaca datar, tanpa blur dan animasi, termasuk animasi
  popup), animasi, grid, getaran. HP ber-RAM rendah memakai Mode ringan sejak awal.
- Opsi yang tidak didukung kamera tidak ditampilkan.
- Galeri dan viewer susunannya tetap.

## Rasio foto
- **4:3** dan **16:9** memakai ukuran dari kamera. 16:9 hanya muncul jika kamera punya ukurannya.
- **1:1** dipotong CameraX dari sumber 4:3 saat disimpan. Preview, foto, dan klip Live memakai
  area potong yang sama. Foto dikompres ulang saat dipotong.
- Agar tidak kehabisan memori, sumber 1:1 dibatasi sekitar 17 MP.
- Jika kamera menolak 1:1, AeroCam kembali ke 4:3.
- Pilihan resolusi disimpan terpisah untuk 4:3 dan 16:9; 1:1 memakai pilihan 4:3.
- Rasio hanya untuk Foto. Video tetap 16:9.

## Cara build APK

### A. GitHub Actions (tanpa Android Studio)
1. Buat repository GitHub baru, lalu upload **isi** folder `AeroCam` (termasuk folder
   tersembunyi `.github`) ke root repository. Paling aman memakai git:

       git init && git add . && git commit -m "AeroCam 0.6.4"
       git branch -M main
       git remote add origin <URL-repo>
       git push -u origin main

2. Buka tab **Actions**, pilih **Build APK**, tunggu selesai.
3. Unduh artifact, ekstrak, lalu pasang APK-nya di HP (izinkan instalasi dari sumber
   tidak dikenal). Dengan secret kunci: **AeroCam-release-apk** (`AeroCam.apk`).
   Tanpa secret: **AeroCam-debug-apk** (`app-debug.apk`).

Jika build gagal, salin baris yang diawali `e:` atau `error:` dari log.

### B. Android Studio
1. Pakai Android Studio versi terbaru (harus mendukung AGP 9.2) dengan JDK 17+.
2. Open folder `AeroCam`, tunggu Gradle sync, pasang SDK Platform 37 jika diminta.
3. Run ke HP, atau **Build > Build APK(s)**.

### C. Command line (Android SDK sudah terpasang, `ANDROID_HOME` sudah diset)

    ./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug

Hasil: `app/build/outputs/apk/debug/app-debug.apk`

## Kunci tanda tangan rilis
Update hanya bisa dipasang di atas versi lama jika ditandatangani kunci yang sama, nama paket
sama, dan nomor versinya tidak turun. Pindah dari APK debug ke APK rilis perlu uninstall sekali.

1. Buat keystore **di luar folder proyek**:

       keytool -genkeypair -v -keystore aerocam.keystore -storetype PKCS12 \
         -alias aerocam -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=isscdev"

2. Backup file dan password-nya. Jika hilang, kunci tidak bisa dibuat ulang.
3. Isi dua repository secret: `AEROCAM_KEYSTORE_BASE64` (hasil `base64 -w 0 aerocam.keystore`)
   dan `AEROCAM_KEYSTORE_PASSWORD`. Alias harus `aerocam`.
4. Push. Workflow membuat APK rilis dan mencetak sidik jari sertifikatnya. Sidik jari itu
   harus sama di setiap build.

Jangan commit keystore atau membagikannya. Siapa pun yang punya akses tulis ke repository bisa
mengubah workflow yang memakai secret.

## R8 (ukuran APK)
- APK rilis memakai R8 untuk membuang kode dan resource yang tidak terpakai. Nama class tidak
  diacak. R8 tidak otomatis menghilangkan lag.
- Ukuran APK muncul di ringkasan run GitHub Actions.
- Artifact **AeroCam-mapping** diperlukan untuk membaca nomor baris di laporan error. Unduh dan
  simpan untuk setiap versi yang dibagikan, karena artifact GitHub tidak disimpan selamanya.
- Jika APK rilis bermasalah, ubah `aerocam.r8=false` di `gradle.properties`, lalu build ulang.

## Yang sudah ditulis di Tahap 1
- Foto: resolusi sesuai hardware, ketuk untuk fokus, fokus manual (jika didukung),
  exposure, flash Off/Auto/On, timer 3/10 detik, grid, animasi shutter, kamera depan/belakang.
- Video: 720p/1080p/4K dan target 24/30/60 fps yang dilaporkan perangkat, audio,
  jeda/lanjut, indikator dan durasi, simpan otomatis, senter.
- Zoom: tombol sesuai rentang hardware, slider, pinch.
- Simpan ke `DCIM/AeroCam/Photos` dan `DCIM/AeroCam/Videos` lewat MediaStore.
- Tombol volume sebagai shutter, thumbnail media terbaru.
- Galeri internal: grid foto dan video, urut terbaru/terlama, geser antar media, pinch dan
  ketuk dua kali untuk zoom, pemutar video, hapus dengan konfirmasi, bagikan, export
  (salinan file asli ke lokasi pilihan), dan Android Photo Picker.
- Penanganan izin ditolak, kamera dipakai aplikasi lain, penyimpanan hampir penuh,
  konfigurasi tidak didukung.
- Ringan: hanya use case mode aktif yang berjalan, kamera dilepas saat aplikasi tidak aktif,
  panel kaca tanpa blur langsung di atas preview, tanpa izin internet.

## Live Photo
- **Prioritas** (Pengaturan > Live Photo): "Gerakan mulus" (bawaan) memakai mode jepret latensi
  rendah dengan JPEG 97 selama Live aktif. "Kualitas foto" memakai mode kualitas maksimum, yang
  di sebagian HP menahan frame saat memotret. Saat Live mati, foto selalu memakai kualitas maksimum.
- **Klip terakhir** menampilkan fps dan jeda terpanjang antar frame, untuk membandingkan setelan.
- APK dari `assembleDebug` dibuat tidak debuggable agar pemrosesan frame tidak diperlambat.
- Mati secara default. Saat mati, mikrofon, buffer, dan encoder tidak berjalan.
- Tombol **Live**: Off, On, Auto. Di Pengaturan: durasi (1,5 / 3 / 4 detik), resolusi klip, suara.
- **Format:** Android Motion Photo 1.0, satu file `..._MP.jpg` berisi foto asli, metadata XMP,
  dan klip MP4 (H.264 + AAC). Data gambar foto utama tidak dikompres ulang.
  Galeri yang mendukung Motion Photo bisa memutarnya; yang lain menampilkannya sebagai foto.
  Dukungan tiap galeri **belum diuji**. Ini bukan format Live Photo Apple.
- Aplikasi chat atau media sosial sering membuang klipnya. Untuk mengirim gerakan, bagikan
  sebagai **Klip video (MP4)**.
- **Suara:** selama Live aktif dan AeroCam terlihat di layar, mikrofon menyimpan beberapa detik
  terakhir di RAM agar suara sebelum shutter ikut. Indikator mikrofon Android akan menyala.
  Mikrofon berhenti saat aplikasi ke background atau Live dimatikan. Suara bisa dinonaktifkan.
- **Resolusi klip:** daftar diambil dari ukuran stream kamera yang juga didukung encoder, maksimal
  1080p. Otomatis memilih sekitar 720p (480p di HP bermemori kecil). Resolusi aktif ditampilkan
  di Pengaturan karena kamera bisa memberi ukuran terdekat. Tidak ada upscaling palsu.
- Jika kombinasi kamera ditolak, AeroCam mencoba 640x480. Jika tetap gagal, Live disembunyikan.
- Foto utama diambil terpisah pada resolusi foto yang dipilih.
- Posisi foto utama di klip adalah **perkiraan**, dan sinkron suara perlu diuji di HP.
- Auto memakai deteksi gerak sederhana; adegan diam disimpan sebagai foto biasa.
- AeroCam menyimpan salinan klip di penyimpanan privat untuk viewer. Jika aplikasi
  di-uninstall, salinan itu hilang, tetapi klip di dalam file Motion Photo tetap ada.
  AeroCam belum membaca ulang klip dari file Motion Photo.
- Foto dengan XMP bawaan atau format multi-gambar tidak diubah; Live-nya hanya di AeroCam.
- Viewer: putar gerakan, pilih frame (disimpan sebagai foto baru, foto utama tidak ditimpa),
  bagikan atau export sebagai foto biasa, Motion Photo, atau MP4.

## Stabilisasi video
- Memakai stabilisasi bawaan perangkat lewat CameraX. AeroCam tidak mengolah frame sendiri.
- Hanya berlaku di mode **Video**. Foto dan Live Photo tidak diberi pengaturan stabilisasi.
- Yang ditampilkan mengikuti laporan perangkat:
  - **Standar**: video stabilization bawaan. Sudut pandang preview dan hasil rekaman bisa berbeda.
  - **Enhanced**: preview stabilization (Android 13+); preview dan rekaman sama-sama distabilkan.
  - **Otomatis** (bawaan): Enhanced jika ada, jika tidak Standar.
- Jika tidak ada yang didukung, tombol **Stabil** disembunyikan dan Pengaturan > Video
  menulis "Tidak didukung kamera ini".
- Jika kamera menolak suatu mode, AeroCam mencoba mode berikutnya sampai tanpa stabilisasi.
- **Mode terpasang** berarti mode yang diminta dan diterima kamera. Itu bukan ukuran hasilnya;
  bandingkan rekaman sambil berjalan dengan Otomatis dan Mati.
- Stabilisasi elektronik bisa memotong tepi gambar.
- **OIS** hanya ditampilkan sebagai informasi ("Terdeteksi" atau "Tidak dilaporkan").
  AeroCam tidak mengatur dan tidak menirukan OIS.

## Lensa belakang
- Tombol zoom disusun dari data yang dilaporkan hardware.
- Ultrawide muncul jika kamera utama mendukung zoom di bawah 1x, atau jika perangkat membuka
  ultrawide sebagai kamera belakang tersendiri. Telephoto hanya muncul jika dibuka sebagai
  kamera tersendiri; telephoto yang digabung ke kamera utama diatur sistem lewat zoom.
- Rasio lensa tersendiri dihitung dari panjang fokal dan ukuran sensor, jadi angkanya perkiraan
  dan bisa beda dari label pabrikan. Kamera di bawah 4 MP diabaikan (umumnya makro atau depth).
- Pindah ke lensa tersendiri mengikat ulang kamera, jadi preview berkedip sebentar. Tidak bisa
  saat merekam, dan pinch tidak berpindah lensa otomatis.
- Jika kamera menolak suatu lensa, AeroCam kembali ke lensa utama dan menyembunyikan tombolnya
  sampai aplikasi dibuka ulang.
- Resolusi foto dan klip Live disimpan terpisah untuk tiap lensa tambahan.
- Pengaturan > Foto > **Lensa belakang** menampilkan lensa yang bisa dipakai AeroCam. Sebagian
  HP tidak membuka semua lensanya untuk aplikasi pihak ketiga.

## Tentang dan laporan perangkat
- Pengaturan > **Tentang** berisi versi aplikasi dan **Laporan perangkat**.
- Isi laporan: versi AeroCam, merek dan model HP, versi Android, RAM, ringkasan pengaturan,
  kemampuan tiap kamera, hingga 3 crash dan 5 masalah kamera terakhir, serta (Android 11+)
  catatan proses berhenti seperti ANR atau memori rendah.
- AeroCam tidak memasukkan nomor seri, ID perangkat, lokasi, akun, atau daftar file. URI dan
  path penyimpanan yang dikenali di pesan error disembunyikan. Tetap baca dulu sebelum
  membagikan.
- Tidak ada yang dikirim otomatis. **Bagikan** dan **Salin** hanya berjalan saat ditekan.
- Tidak semua crash atau macet pasti tercatat. Setelah crash yang tercatat, aplikasi
  memberi tahu satu kali saat dibuka lagi.

## Perbaikan performa dan bug di 0.4.0
- Saat merekam, layar tidak lagi diperbarui seluruhnya pada setiap laporan status.
- Thumbnail kamera hanya membaca media terbaru, bukan seluruh daftar.
- Pembersihan klip Live yang tertinggal berjalan sekali per sesi aplikasi, bukan tiap foto.
- Mematikan mikrofon Live tidak lagi menahan thread tampilan.
- Sensor orientasi hanya meneruskan perubahan arah ke kamera.
- Kemampuan kamera dibaca sekali per kamera.
- Galeri mendekode paling banyak tiga thumbnail bersamaan dan memakai cache langsung.
- Batas ukuran foto di viewer diturunkan dari 3072 ke 2560 piksel (hanya tampilan).
- Bug: ganti mode atau kamera saat foto masih diproses bisa membatalkan foto. Tombolnya
  sekarang diabaikan sampai foto selesai diproses.

Dampaknya terhadap kelancaran di HP belum diukur.

## Belum ada (sengaja tidak diberi tombol)
| Tahap | Isi |
|---|---|
| 0.7.0 | Filter foto, mode Sinematik (bingkai lebar dan warna film, tanpa blur latar tiruan) |
| 0.8.0 | Portrait, HDR, Malam hanya jika dibuka pabrikan lewat CameraX Extensions; autofokus; garis level |
| 0.9.0 | Tampilan baru galeri dan viewer, pengaturan intensitas animasi |
| 1.0.0 | Rilis gratis lewat GitHub Releases, panduan instalasi, uji di beberapa HP berbeda |

Catatan:
- Galeri tidak meminta izin membaca seluruh media. Di Android 10+, setelah aplikasi
  di-uninstall lalu dipasang lagi, file lama tidak tampil di galeri AeroCam. File tetap ada
  di galeri bawaan dan bisa dibuka lewat **Pilih media**.
- Setiap build debug di GitHub Actions bisa memakai kunci berbeda. Jika update ditolak saat
  dipasang, uninstall versi lama dulu. Foto dan video di DCIM tidak ikut terhapus.
- Kunci rilis tidak menjamin peringatan Play Protect hilang.
- Ultrawide dan telephoto hanya muncul jika sistem memberikannya ke aplikasi pihak ketiga.
- FPS adalah target; di kondisi gelap atau kombinasi tertentu hasil aktual bisa berbeda.
- Kualitas foto bisa berbeda dari kamera bawaan karena pemrosesan khusus pabrikan
  tidak selalu tersedia untuk aplikasi pihak ketiga.
- Foto kamera depan disimpan mirror, sama seperti preview.

## Checklist uji di HP
Baru di 0.6.4:
- [ ] Preview tampil (tidak hitam) di 4:3, 16:9, 1:1, Video; hanya empat sudutnya yang bulat.
- [ ] Angka zoom muncul setelah kamera siap.

Baru di 0.6.3:
- [ ] Ikon aplikasi baru tampil di layar utama dan daftar aplikasi.
- [ ] Bar atas, preview, dan kontrol bawah tidak saling menimpa di layar tinggi maupun kecil.
- [ ] Popup kecil, berjarak dari tombol, tidak menutupi badge Live atau waktu rekam.
- [ ] Sudut bulat preview tidak memotong grid atau lingkaran fokus; foto yang tersimpan tetap persegi panjang penuh.
- [ ] Geser preview ke kiri atau kanan mengganti Video dan Foto; ketuk tetap memfokus.
- [ ] Shutter berputar sekali saat foto; Mode ringan mematikan putarannya.
- [ ] Merekam video: tombol Jeda muat, waktu rekam terlihat.
- [ ] Mode ringan: kaca datar tetap terbaca.

Baru di 0.6.0:
- [ ] Preview tidak gepeng atau terpotong di 4:3, 16:9, 1:1, dan mode Video; kembali dari galeri
      dan dari background tetap benar.
- [ ] Garis grid dan lingkaran fokus pas dengan gambar; ketuk fokus di tiap rasio.
- [ ] Tiap rasio: hasil foto sesuai dengan yang terlihat di preview (kamera belakang dan depan,
      potret dan mendatar). Cek ukuran file foto 1:1.
- [ ] Live Photo di tiap rasio: klip persegi untuk 1:1, warna normal, arah benar.
- [ ] Foto 1:1 beberapa kali beruntun: tidak crash dan tidak terasa macet.
- [ ] Baris Alat: Timer, Grid, Cahaya, Fokus, Stabil; tombol Back menutupnya.
- [ ] Ketuk angka zoom aktif: penggeser muncul dan tertutup.
- [ ] HP berlayar kecil: tombol atas, zoom, dan dok bawah tidak saling menimpa.

Baru di 0.5.0 (karena R8, ulangi juga fungsi utama):
- [ ] v0.5.0 terpasang di atas v0.4.1 tanpa uninstall; pengaturan lama tetap ada.
- [ ] Kamera terbuka; foto, Live Photo bersuara, dan video tersimpan serta bisa diputar.
- [ ] Semua kategori pengaturan, galeri, viewer, pemutar video, pilih frame, bagikan, export.
- [ ] Tentang > Laporan perangkat: tampil, Bagikan, Salin, Hapus catatan, Tutup.
- [ ] Pengaturan > Foto > Lensa belakang sesuai dengan tombol zoom.
- [ ] HP berlensa tambahan: pindah antar lensa, ambil foto dan video di tiap lensa, ganti
      kamera depan lalu kembali, coba ganti lensa saat merekam.

Fungsi umum:
- [ ] Pengaturan > Video: catat isi Stabilisasi, Mode terpasang, dan OIS.
- [ ] Jika tombol Stabil ada: ganti tiap pilihan; preview kembali normal setiap kali.
- [ ] Rekam sambil berjalan dengan Otomatis lalu Mati, bandingkan hasil dan sudut pandang.
- [ ] Stabilisasi pada 720p dan 1080p, 30 fps, kamera depan dan belakang.
- [ ] Mode Foto tidak menampilkan tombol Stabil.
- [ ] Rekam lebih dari 1 menit: waktu berjalan, jeda/lanjut normal.
- [ ] Tekan ganti mode atau kamera tepat setelah shutter: foto tetap tersimpan.
- [ ] Live: matikan lalu nyalakan cepat beberapa kali, suara tetap terekam.
- [ ] Tombol atas, zoom, dan dok bawah tidak terpotong atau saling menimpa.
- [ ] Pengaturan: buka tiap kategori, ubah nilai, kembali lewat tombol panah dan tombol Back HP.
- [ ] Ubah resolusi dari panel, lalu ambil foto/video dan cek hasilnya.
- [ ] Intensitas kaca, Mode ringan, dan animasi langsung berubah.
- [ ] Izin: tolak lalu izinkan; aplikasi tidak crash.
- [ ] Foto belakang dan depan muncul di galeri bawaan, orientasi benar (potret dan landscape).
- [ ] Tiap pilihan resolusi: cek ukuran file hasil di info foto.
- [ ] Flash Off/Auto/On, timer (termasuk dibatalkan), exposure, AF/MF.
- [ ] Video tiap resolusi dan FPS: cek di info file; suara terdengar.
- [ ] Jeda/lanjut; tekan Home saat merekam, video tetap tersimpan.
- [ ] Mikrofon ditolak: video tetap bisa direkam tanpa suara.
- [ ] Zoom tombol, slider, pinch.
- [ ] Buka aplikasi kamera lain lalu kembali.
- [ ] Galeri: foto potret/landscape tampil tegak; urutan terbaru/terlama.
- [ ] Geser, pinch, ketuk dua kali; setelah zoom keluar, geser kembali berfungsi.
- [ ] Putar video, tekan Home, lalu kembali.
- [ ] Hapus (batal dan lanjut), termasuk item terakhir; thumbnail kamera ikut berubah.
- [ ] Live Off: kamera terasa sama ringannya dengan sebelumnya.
- [ ] Live On: klip berisi momen sebelum dan sesudah shutter; preview tidak patah-patah.
- [ ] Orientasi klip benar di kamera belakang dan depan, potret dan landscape; warna normal
      (tidak hijau, ungu, atau bergaris).
- [ ] Bandingkan resolusi dan sudut pandang foto dengan klip.
- [ ] Live Auto: adegan diam vs bergerak.
- [ ] Suara: tepuk tangan di depan kamera, cek sinkron; suara sebelum shutter ikut terekam.
- [ ] Indikator mikrofon mati setelah Home, buka galeri, mode video, dan Live Off.
- [ ] Izin mikrofon ditolak: Live tetap jalan tanpa suara.
- [ ] Tiap resolusi klip: cek ukuran asli dan kelancaran preview.
- [ ] Buka file _MP.jpg di Google Photos atau galeri bawaan: apakah bisa diputar.
- [ ] Merekam video biasa setelah memakai Live: suara video normal.
- [ ] Tekan Home tepat setelah shutter; ambil beberapa Live Photo beruntun; coba dengan flash.
- [ ] Viewer Live: putar, pilih frame, bagikan/export JPG dan MP4, hapus.
- [ ] Bagikan, export, dan Pilih media.

## Struktur
    app/src/main/java/com/isscdev/aerocam/
      camera/       mesin CameraX, deteksi kemampuan dan lensa, aturan stabilisasi
      diagnostics/  catatan error dan laporan perangkat
      gallery/      grid, viewer, zoom, pemutar video
      livephoto/    buffer, encoder, penyimpanan, database, pilih frame
      settings/     preferensi, isi menu, dan panel pengaturan
      storage/      tujuan simpan MediaStore
      permissions/  izin per versi Android
      ui/           layar kamera, komponen kaca, dan grid
      utils/        format teks

Tes logika (buffer Live, format Motion Photo, kelancaran, blur, stabilisasi, lensa, teks
laporan, serta bingkai, rasio, dan potongan klip) ada di `tools/`.
