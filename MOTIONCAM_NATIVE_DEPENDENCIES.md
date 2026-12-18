# MotionCam Newlife native dependency audit

This audit applies to the pinned upstream revision
`93b529b554a09e8bc366b19711aee3905cb5346a` in
`third_party/motioncam-newlife`.

## Findings

The native engine is not a self-contained CMake target in the pinned Git tree.
The Android CMake project declares 57 active imported static-library targets.
The Android ABI path is `arm64-v8a`. The Halide-generated archive directory
`libMotionCam/libMotionCam/halide/arm64-v8a` is not committed. The generator
source and `generate.sh` are present, but the generated Android archives are
not.

The upstream `setupenv.sh` describes this dependency pipeline:

- OpenCV 4.5.5 (Android static libraries)
- Expat 2.4.4
- Exiv2 0.27.5
- Zstandard v1.5.2
- Halide from `mirsadm/Halide`
- TurboPFor from `mirsadm/TurboPFor-Integer-Compression`
- Halide-generated host and Android static archives

The versioned dependencies above are specified in the script. The Halide and
TurboPFor dependencies are not pinned: the script clones and pulls moving
default branches.

## Dependency-source verification

A follow-up repository lookup could not resolve either exact fork URL used by
the pinned upstream setup script:

- `https://github.com/mirsadm/Halide`
- `https://github.com/mirsadm/TurboPFor-Integer-Compression`

A public repository named
`powturbo/TurboPFor-Integer-Compression` exists, but it is not proof of
equivalence to the MotionCam-specific fork. The setup script explicitly notes
that its fork removes an `-lrt` link flag for Android cross-compilation.
Substituting the public project without a source diff and Android link test
would therefore be unsafe.

The public `halide/Halide` repository is also not a verified substitute for
the missing `mirsadm/Halide` fork. The pinned MotionCam revision does not
record the expected fork commit or a tested compatibility range. Do not
silently replace it with the current Halide default branch.

The dependency versions and missing fork revisions are consequently not yet
sufficient to produce a reproducible native build. The native build should
remain gated until the exact fork sources are recovered or a documented,
tested compatibility patch is produced.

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

## Automated dependency preflight

The repository script `scripts/verify_motioncam_native_deps.sh` checks the
57 active imported archive paths required by the pinned Android CMake file
for `arm64-v8a`. It supports `--report-only` so normal Camera2 builds can
continue while the native engine remains unavailable.

The Android workflow runs this preflight before setting up the JDK. A
successful preflight step means the audit script executed correctly; it does
not mean the missing native archives are present. The script exits with a
failure in strict mode if any required archive is absent.

## Integration gates

Do not enable native loading or switch the active camera path until all gates
below are satisfied:

1. Recover or replace the exact Halide and TurboPFor fork sources. Pin
   immutable commits and document any compatibility patches.
2. Record SHA-256 hashes for downloaded source archives and generated static
   archives.
3. Build every required Android static archive for `arm64-v8a` with the
   selected NDK and verify that all 57 CMake imported targets resolve.
4. Build the native shared library and verify its exported JNI symbols match
   the Java declarations.
5. Integrate the minimum Java model/listener classes and Moshi serialization
   contract required by the native API, without importing upstream UI or
   replacing iOCam's application ID.
6. Add a capability gate for RAW_SENSOR, supported camera metadata, ABI, and
   native initialization. Fall back to the existing Camera2 implementation
   on unsupported devices or native failures.
7. Run unit/build checks and then validate camera open/close, capture, DNG
   output, lifecycle, memory pressure, and thermal behavior on physical
   arm64 devices.

## Current status

- Pinned upstream source and license verification: complete.
- Audit of all 57 imported native archive targets: complete.
- Dependency source lookup and compatibility risk assessment: complete.
- Reproducible native dependency artifacts: not yet available.
- Native library compilation/loading in iOCam: not enabled.
- Active camera path: existing Kotlin Camera2 implementation.

This file documents verified integration constraints; it does not claim that
MotionCam is already running inside iOCam.
