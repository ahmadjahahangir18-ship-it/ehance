# CineFrame

A native Android still camera with CameraX quality priority capture and adjustable cinematic photo processing.

## Open on Android

1. Install Android Studio, JDK 17, and Android SDK 35.
2. Open this directory in Android Studio. Configure Gradle 8.9 as the local Gradle distribution if Studio asks for one, then sync.
3. Connect an Android phone with USB debugging enabled, select it, and press Run. Grant camera permission.

The project requires Android 10 (API 29) or newer. An Android Studio installation with network access is needed to download build dependencies. The project contains source, not a prebuilt APK.

## Camera controls

- Choose Natural, Cinema, Golden, or Mono. Intensity controls the strength of the effect.
- Tap the preview to focus. Tap the zoom indicator to cycle through supported zoom levels.
- Use Flash, Timer, and Flip above or below the preview. Flash is disabled on cameras without a flash unit.
- Press the gold shutter to save a JPEG to Pictures/CineFrame. Gallery opens the most recent photo from the current session.

## Image processing

CameraX requests its quality-priority still capture mode. Cinema applies a contrast and color adjustment with a subtle vignette; Golden warms colors; Mono reduces saturation. Effects are applied to the saved photo at its captured dimensions. The live preview remains natural. Actual resolution, stabilization, low light performance, and zoom depend on the phone's camera hardware. Processing full-size images uses memory and can take a few seconds.
