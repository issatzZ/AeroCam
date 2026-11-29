# AeroCam
Capture Beyond Limits.

Versi 0.3.2: **kamera normal, galeri internal, dan Live Photo**.

> Status verifikasi: proyek ini **belum pernah di-compile menjadi APK dan belum diuji di HP**.
> Lingkungan tempat kode ditulis tidak bisa mengakses server dependensi Android. Yang sudah
> dicek: tidak ada error sintaks Kotlin yang terdeteksi, XML valid, dan referensi resource
> lengkap. Error tipe/API baru bisa terlihat saat build pertama.

## Cara build APK

### A. GitHub Actions (tanpa Android Studio)
1. Buat repository GitHub baru, lalu upload **isi** folder `AeroCam` (termasuk folder
   tersembunyi `.github`) ke root repository. Paling aman memakai git:

       git init && git add . && git commit -m "AeroCam 0.3.2"
       git branch -M main
       git remote add origin <URL-repo>
       git push -u origin main

2. Buka tab **Actions**, pilih **Build APK**, tunggu selesai.
3. Unduh artifact **AeroCam-debug-apk**, ekstrak, pasang `app-debug.apk` di HP
   (izinkan instalasi dari sumber tidak dikenal).

Jika build gagal, salin baris yang diawali `e:` atau `error:` dari log.

### B. Android Studio
1. Pakai Android Studio versi terbaru (harus mendukung AGP 9.2) dengan JDK 17+.
2. Open folder `AeroCam`, tunggu Gradle sync, pasang SDK Platform 37 jika diminta.
3. Run ke HP, atau **Build > Build APK(s)**.

### C. Command line (Android SDK sudah terpasang, `ANDROID_HOME` sudah diset)

    ./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug

Hasil: `app/build/outputs/apk/debug/app-debug.apk`

APK release (`assembleRelease`) harus ditandatangani dengan keystore milik sendiri
(**Build > Generate Signed App Bundle / APK**). Jangan commit file keystore.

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
  panel kaca berupa warna transparan tanpa blur, tanpa izin internet.

## Live Photo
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

## Belum ada (sengaja tidak diberi tombol)
| Tahap | Isi |
|---|---|
| 4 | Stabilisasi: deteksi OIS/EIS, mode sesuai kemampuan |
| 5 | HDR (CameraX Extensions), akses lensa fisik terpisah, glass UI final, pengaturan tampilan, Lightweight Mode |

Catatan:
- Galeri tidak meminta izin membaca seluruh media. Di Android 10+, setelah aplikasi
  di-uninstall lalu dipasang lagi, file lama tidak tampil di galeri AeroCam. File tetap ada
  di galeri bawaan dan bisa dibuka lewat **Pilih media**.
- Setiap build GitHub Actions bisa memakai kunci debug berbeda. Jika update ditolak saat
  dipasang, uninstall versi lama dulu. Foto dan video di DCIM tidak ikut terhapus.
- Ultrawide hanya muncul jika sistem memberikannya lewat rasio zoom di bawah 1x. Sebagian HP
  memisahkannya sebagai kamera lain atau menutupnya dari aplikasi pihak ketiga.
- FPS adalah target; di kondisi gelap atau kombinasi tertentu hasil aktual bisa berbeda.
- Kualitas foto bisa berbeda dari kamera bawaan karena pemrosesan khusus pabrikan
  tidak selalu tersedia untuk aplikasi pihak ketiga.
- Foto kamera depan disimpan mirror, sama seperti preview.

## Checklist uji di HP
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
      camera/       mesin CameraX dan deteksi kemampuan
      gallery/      grid, viewer, zoom, pemutar video
      livephoto/    buffer, encoder, penyimpanan, database, pilih frame
      settings/     preferensi dan dialog pengaturan
      storage/      tujuan simpan MediaStore
      permissions/  izin per versi Android
      ui/           layar kamera dan grid
      utils/        format teks

Folder `stabilization/` dibuat saat tahapnya dikerjakan. Tes logika buffer dan format Motion Photo ada di `tools/`.
