# iOCam

iOCam is a lightweight Android camera application built from a clean foundation.

## Current scope

- Standard photo camera using the Android Camera2 platform API.
- Live camera preview.
- Photo capture and save to the device gallery.
- Back/front camera switching.
- Basic flash toggle.
- Minimum Android version: Android 7.0 (API 24).

## Architecture

- Kotlin for all application source code.
- Android platform APIs only.
- No C++, JNI, MotionCam engine, CameraX, AndroidX UI toolkit, or third-party runtime libraries.
- Application ID and namespace: `dev.andikune.iocams`.

The interface is a lightweight first version. Advanced camera controls and visual refinements will be added after the standard camera foundation is verified on devices.

## Build

Build a debug APK with:

```bash
./gradlew :app:assembleDebug
```

The GitHub Actions workflow installs the Android SDK platform and build tools directly with `sdkmanager`, then uploads the debug APK as the `iOCam-debug` artifact.
