# Thurble for Android

This is the Kotlin/Jetpack Compose Android port of the original SwiftUI Thurble editor.

## Build
Requires JDK 17 and Gradle 8.9.

```bash
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

The initial Android port includes a 9:16 editing canvas, text and basic shape layers, draggable positioning, timeline playback, keyframe creation, duration controls, effect toggles, image/audio document pickers, and local project JSON saving. MP4 rendering, full effect parity, and restoring multiple saved projects are follow-up work; the current export control is a placeholder.
