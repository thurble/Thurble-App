# thurble — Video & Motion Editor

Aplikasi editor video & motion untuk Android (Kotlin + Jetpack Compose) dengan tampilan iOS Liquid Glass (glassmorphism, glossy, flat modern) berwarna mint `#34D1B3`. Package: `com.thurble.editor`.

## Setup

1. Buka folder ini di Android Studio (JDK 17), atau build via terminal.
2. Build APK rilis (ditandatangani dengan debug keystore agar langsung bisa di-install):
   - Universal: `./gradlew :app:assembleRelease`
   - Split per ABI: `./gradlew :app:assembleRelease -PsplitApk=true`
3. Install: `adb install -r app/build/outputs/apk/release/thurble-v1.0.0-arm64-v8a-release.apk`
4. **Build di GitHub**: unggah isi folder ini ke repo, lalu jalankan workflow *Build thurble APK* (tab Actions). APK ada di artifact `thurble-apk`.

Versi: Kotlin 2.0.21, AGP 8.5.2, Gradle 8.7, JVM 17, compileSdk/targetSdk 35, minSdk 26, Compose BOM 2024.12.01, Material3 1.3.1, Navigation 2.8.5, Hilt 2.52, Room 2.6.1, WorkManager 2.10.0, DataStore 1.1.1, Coil 2.7.0, Media3 1.4.1, Accompanist System UI 0.36.0.

### Penyimpangan dari spesifikasi (disengaja)
- **FFmpeg Kit**: `com.arthenica:ffmpeg-kit-full:6.0-2.LTS` sudah dihapus dari Maven Central (proyek resmi dihentikan April 2025), sehingga build akan gagal resolve. Dipakai pengganti drop-in `dev.ffmpegkit-maintained:ffmpeg-kit-full:6.0.4` (API `com.arthenica.ffmpegkit` sama, LGPL, tanpa x264/x265).
- `android.suppressUnsupportedCompileSdk=35` di `gradle.properties`: AGP 8.5.2 diuji hingga compileSdk 34 tetapi AndroidX terbaru mewajibkan 35.
- Compose 1.7.5 tidak dipatok sendiri; versi Compose mengikuti BOM 2024.12.01.
- Logo memakai PNG logo burung mint Anda (`res/drawable-nodpi/thurble_logo.png`), bukan vector.

## Arsitektur
- `domain/` — murni Kotlin: `ThurbleProject`, `Layer`, `Keyframe`, `Easing`, katalog efek, transisi, template, geometri, pengaturan ekspor. Dites dengan `KeyframeInterpolatorTest` (15 tes).
- `data/` — Room (`AppDatabase`), `ProjectRepository`, kodek JSON/XML, DataStore, cache shader `filesDir/shaders`.
- `render/` — `GlRenderEngine` (EGL + GLES 3.0 di thread sendiri, FBO per layer, rantai efek GLSL), `ShaderProgram`, `PreviewMediaController` (ExoPlayer per klip → SurfaceTexture), `TextRaster`, `Waveform`. Preview 480p@30fps.
- `export/` — `FfmpegCommandBuilder` (graf filter FFmpeg dari proyek), `ExportEngine`, `ExportService` (foreground service), `ExportWorker` (cadangan WorkManager), notifikasi.
- `ui/` — Compose: splash, beranda, editor (preview + seleksi 8 handle + rotasi, timeline), sheet efek, panel kurva keyframe.

## Fitur yang ada
- 5 layar: splash, beranda, editor timeline, daftar efek, edit kurva/frame/audio.
- Timeline: 12 track visual + 4 audio (satu klip = satu baris), drag, trim, split, ripple delete, snap 6dp (playhead, tepi klip, beat), zoom 0.25x–8x (pinch/tombol), undo/redo 50, urutkan layer, kunci, sembunyikan, waveform audio, autosave 30 dtk.
- Keyframe: Position X/Y, Scale X/Y, Rotation, Opacity, Corner Radius, Blur, Anchor X/Y, Volume; easing Linear, Ease In/Out/In-Out, Overshoot, Cubic Bezier (handle drag), Spring (damping 0.15–1, stiffness 80–400); salin/tempel kurva.
- 15 efek visual GLSL dalam 3 shader (`res/raw/blur.frag`, `glitch.frag`, `color_grade.frag`): Gaussian Blur, Motion Blur, Glow, Bloom, Sharpen, Glitch, RGB Split, Chromatic Aberration, Pixelate, Oscillate, Tiles, Exposure/Gamma, Vignette, Grain, LUT `.cube`; plus Ducking audio.
- 10 transisi masuk berbasis keyframe: Cross Dissolve, Slide ×4, Zoom In/Out, Spin, Pop, Whip Pan.
- Teks: font `.ttf/.otf`, stroke, shadow, gradient, preset Typewriter/Bounce/Wave. Bentuk: persegi, lingkaran.
- Audio: kecepatan 0.25x–4x, volume (keyframe), fade in/out, tandai beat, ekstrak audio dari video.
- Ekspor: 480p/720p/1080p/1440p/4K, 24/30/60 fps, bitrate 2–50 Mbps, H.264/H.265/VP9, MP4/MOV/WebM/GIF, foreground service + notifikasi, hasil ke `Movies/thurble`.
- Proyek `.thurble` (ZIP: `project.json`, `assets/`, `shaders/`, `curves/`), impor/ekspor XML, 30 template preset + template buatan sendiri.

## Batasan yang diketahui
- Efek tidak sama persis antara preview (GLSL) dan ekspor (filter FFmpeg); hasilnya serupa, bukan identik.
- Ekspor: `Corner Radius` tidak diterapkan; keyframe `Blur` memakai nilai awal; Typewriter menampilkan teks penuh; Motion Blur memakai sudut bebas via `dblur`.
- H.264/H.265 memakai encoder hardware `*_mediacodec` (build FFmpeg Kit non-GPL tidak memuat x264/x265): satu pass. Dua pass hanya untuk VP9.
- Blur "kaca" adalah translusen + gloss; Compose tidak menyediakan backdrop blur.
- XML hanya membawa struktur proyek; gunakan `.thurble` untuk membawa media.
- Kode Android belum pernah dikompilasi di lingkungan pembuatnya (tanpa Android SDK). Logika domain & builder FFmpeg sudah diuji di JVM/ffmpeg desktop.

## Roadmap
Masking (rectangle/ellipse/polygon/freehand), transisi berbasis shader (wipe, glitch, morph), Google Fonts, ducking per-keyframe, multi-klip per track, rekam voice-over, LUT di ekspor via preset bawaan.
