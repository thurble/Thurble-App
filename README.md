# Thurble

**Thurble** adalah aplikasi editor video dan motion sederhana dengan kanvas vertikal 9:16. Repository ini berisi proyek iOS berbasis SwiftUI dan port Android berbasis Kotlin + Jetpack Compose.

> **Status Android:** port Android masih dalam tahap awal. Beberapa fitur editor sudah tersedia, tetapi ekspor video MP4 dan sebagian fitur animasi belum selesai.

## Fitur

### Android (port awal)

- Kanvas komposisi vertikal dengan rasio 9:16.
- Menambahkan dan memilih layer teks.
- Layer bentuk dasar (lingkaran, persegi, dan bentuk dekoratif).
- Menggeser posisi layer langsung pada kanvas.
- Timeline dan kontrol durasi proyek.
- Preview pemutaran timeline.
- Menambahkan keyframe posisi, skala, rotasi, dan opacity.
- Tombol efek visual awal: Fade, Zoom, Blur, Glow, Spin, dan Pulse.
- Memilih gambar dan audio dari penyimpanan perangkat.
- Menyimpan data proyek secara lokal dalam format JSON.

### iOS

Versi iOS asli menggunakan SwiftUI dan menyediakan editor dengan layer, keyframe, panel efek/kurva, media, serta alur ekspor video.

## Status pengembangan Android

Fitur Android yang masih perlu dikembangkan agar setara dengan versi iOS:

- Rendering dan ekspor video MP4.
- Menggabungkan gambar/video latar dengan audio saat ekspor.
- Implementasi efek visual dan kurva animasi secara penuh.
- Evaluasi keyframe saat preview dan rendering.
- Membuka kembali serta mengelola beberapa proyek tersimpan.
- Pengujian pada berbagai ukuran layar dan versi Android.

Tombol **Ekspor MP4** pada port awal saat ini hanya placeholder dan belum menghasilkan file video.

## Teknologi

- Kotlin
- Jetpack Compose
- Material 3
- Android Gradle Plugin
- Gradle
- GitHub Actions untuk build APK otomatis

## Menjalankan proyek Android

Persyaratan:

- JDK 17
- Android SDK (API 35 untuk compile)
- Gradle 8.9

Build APK debug:

```bash
gradle --no-daemon assembleDebug
```

File APK akan dibuat di:

```
app/build/outputs/apk/debug/app-debug.apk
```

Buka folder proyek ini di Android Studio juga dapat digunakan untuk melakukan sinkronisasi Gradle, menjalankan aplikasi di emulator, atau memasangnya ke perangkat Android.

## Build APK melalui GitHub Actions

Workflow Android tersedia di `.github/workflows/android.yml`. Workflow berjalan saat ada push ke branch `main` atau `android-port`, dan dapat dijalankan manual melalui tab **Actions**.

Setelah workflow berhasil:

1. Buka tab **Actions** pada repository.
2. Pilih workflow **Build Thurble Android APK**.
3. Buka run yang berstatus berhasil.
4. Unduh artifact bernama `thurble-android-debug-apk`.
5. Ekstrak ZIP untuk mendapatkan `app-debug.apk`.

APK debug ditujukan untuk pengujian dan instalasi langsung. Untuk distribusi publik/Play Store, siapkan konfigurasi signing release terlebih dahulu.

## Struktur direktori Android

```
app/
  build.gradle.kts
  src/main/
    AndroidManifest.xml
    java/com/devnsepele/thurble/
      MainActivity.kt
build.gradle.kts
settings.gradle.kts
gradle.properties
.github/workflows/
  android.yml
```

## Kontribusi

Kontribusi, laporan bug, dan usulan fitur sangat diterima. Sertakan langkah reproduksi, perangkat/versi Android, serta log error jika melaporkan masalah build atau runtime.

## Lisensi

Tambahkan informasi lisensi di sini sebelum mendistribusikan atau menggunakan ulang kode secara publik.
