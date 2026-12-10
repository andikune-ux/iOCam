# iOCam

iOCam is a standard Android camera application using the Android Camera2 API.

## Current implementation

- Original MotionCam camera-screen layout, visual resources, and launcher artwork are restored as the UI foundation.
- Camera preview and JPEG capture run through Android Camera2.
- Photos are saved to `DCIM/iOCam` and can be opened from the latest-photo thumbnail.
- Camera switching and continuous torch control are supported when the device exposes those capabilities.
- Minimum Android version: Android 7.0 (API 24).
- Application ID: `dev.andikune.iocams`.

## Removed from this build

The MotionCam C/C++ engine, CMake/NDK build, RAW/DNG pipeline, HDR/night computational processing, and native processor integration are not part of the current Camera2 build. Their former controls are hidden rather than presenting non-functional features.

## License and attribution

The restored interface and assets originate from the GPL-3.0-licensed MotionCam Android project. See [LICENSE](LICENSE) and [MOTIONCAM_UPSTREAM.md](MOTIONCAM_UPSTREAM.md). The current Camera2 capture Activity is a separate Kotlin implementation.