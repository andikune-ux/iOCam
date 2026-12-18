# MotionCam upstream attribution and integration status

## Existing UI provenance

The iOCam camera UI and resource assets are derived from the public MotionCam Android project by f0enix:
https://github.com/f0enix/motioncam

The original UI/assets are distributed under GNU GPL-3.0. The corresponding license and attribution are retained in this repository.

## Native engine source pinned for integration

The selected native engine is MotionCam Newlife:
https://github.com/Stanislav-Povolotsky/motioncam-newlife

- Upstream ref: `main`
- Pinned commit: `93b529b554a09e8bc366b19711aee3905cb5346a`
- License: GNU GPL-3.0 (see `third_party/motioncam-newlife/LICENSE`)
- Android native build: CMake + NDK
- Upstream configured ABI: `arm64-v8a`
- Source location: `third_party/motioncam-newlife/`

The source is pinned as a Git submodule so builds use a reproducible upstream revision rather than a moving branch.

## Integration status

This commit only establishes the pinned upstream source and CI checkout/licence verification. It does **not** yet compile or load the MotionCam native engine. The active camera remains the existing Kotlin Camera2 implementation until the iOCam JNI adapter, native build integration, and device validation are complete.

Planned integration:
1. Port/adapt the native build to the current Android Gradle Plugin, NDK, and CMake toolchain.
2. Keep the existing iOCam Activity, layouts, resources, application ID, and signing configuration.
3. Add a narrow Kotlin/JNI engine adapter and capability checks.
4. Keep Camera2 as a runtime fallback when RAW_SENSOR, native ABI, or engine initialization is unavailable.
5. Validate capture, processing, lifecycle, memory, thermal behavior, and output files on real devices.

## License compliance

MotionCam Newlife is GPL-3.0. Any distributed build containing this engine or derivative code must satisfy GPL-3.0 requirements, including providing the corresponding source and required notices to recipients. Preserve upstream copyright and license files and document modifications. Do not represent the combined application as closed-source/proprietary while distributing GPL-covered engine code.

Open Camera is used as a feature/behavior reference only in this integration stage; no Open Camera source code is copied into iOCam.

## Application identity

- Namespace: `dev.andikune.iocams`
- Application ID: `dev.andikune.iocams`
- UI: iOCam-owned integration surface; do not replace it with upstream MotionCam UI.
- Signing: preserve the existing iOCam signing identity; do not generate a replacement key as part of engine integration.
