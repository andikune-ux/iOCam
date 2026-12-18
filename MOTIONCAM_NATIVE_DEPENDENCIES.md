# MotionCam Newlife native dependency audit

This audit applies to the pinned upstream revision
`93b529b554a09e8bc366b19711aee3905cb5346a` in
`third_party/motioncam-newlife`.

## Findings

The native engine is not a self-contained CMake target in the pinned Git tree.
The Android CMake project imports Halide-generated static archives from
`libMotionCam/libMotionCam/halide/arm64-v8a`. The generator source and
`generate.sh` are present, but the generated Android archive directory is
not committed. The generator script itself also creates host archives.

The upstream `setupenv.sh` describes the dependency build pipeline:

- OpenCV 4.5.5 (Android static libraries)
- Expat 2.4.4
- Exiv2 0.27.5
- Zstandard v1.5.2
- Halide from the `mirsadm/Halide` repository
- TurboPFor from `mirsadm/TurboPFor-Integer-Compression`
- Halide-generated host and Android static archives

The versioned dependencies above are specified in the script. However, the
Halide and TurboPFor repositories are cloned and updated from moving default
branches (`git clone` followed by `git pull`); no immutable commit is pinned.
The setup script also performs a large native toolchain build and is not
suitable for being invoked blindly inside the app build job.

## JNI surface

The upstream Java camera API is not just a thin library loader. Its native
surface includes camera-manager creation/destruction, camera enumeration and
metadata, camera session lifecycle, RAW preview callbacks, exposure/focus/OIS
controls, ZSL/HDR capture, image processing, memory adjustment, and video
streaming. The upstream Java package is `com.motioncam.camera` and the
upstream application module uses application ID `com.motioncam`.

A safe iOCam integration therefore needs an adapter around the exact JNI
contract and a deliberate choice about whether to retain upstream package
names for JNI symbol compatibility or rename both Java declarations and
native bindings consistently. Copying only `NativeCamera.java` is not enough.

## Integration gates

Do not enable native loading or switch the active camera path until all gates
below are satisfied:

1. Reproducibly pin Halide and TurboPFor source revisions and record archive
   hashes for downloaded/generated artifacts.
2. Build every required Android static archive for `arm64-v8a` with the
   selected NDK and verify that every CMake imported target resolves.
3. Build the native shared library and verify its exported JNI symbols match
   the Java declarations.
4. Integrate the minimum Java model/listener classes and Moshi serialization
   contract required by the native API, without importing upstream UI or
   replacing iOCam's application ID.
5. Add a capability gate for RAW_SENSOR, supported camera metadata, ABI, and
   native initialization. Fall back to the existing Camera2 implementation
   on unsupported devices or native failures.
6. Run unit/build checks and then validate camera open/close, capture, DNG
   output, lifecycle, memory pressure, and thermal behavior on physical
   arm64 devices.

## Current status

- Pinned upstream source and license verification: complete.
- Dependency and JNI surface audit: complete.
- Reproducible native dependency artifacts: not yet available.
- Native library compilation/loading in iOCam: not enabled.
- Active camera path: existing Kotlin Camera2 implementation.

This file documents verified integration constraints; it does not claim that
MotionCam is already running inside iOCam.
