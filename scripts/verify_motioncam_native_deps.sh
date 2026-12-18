#!/usr/bin/env bash
set -euo pipefail

ROOT="${MOTIONCAM_ROOT:-third_party/motioncam-newlife}"
REPORT_ONLY=false
if [[ "${1:-}" == "--report-only" ]]; then REPORT_ONLY=true; fi

if [[ ! -d "$ROOT/libMotionCam" ]]; then
  echo "ERROR: MotionCam submodule not found at: $ROOT" >&2
  exit 2
fi

required=(
  libMotionCam/thirdparty/dlib/lib/libdlib.a
  libMotionCam/thirdparty/expat/lib/libexpat.a
  libMotionCam/thirdparty/exiv2/lib/libexiv2.a
  libMotionCam/thirdparty/exiv2/lib/libexiv2-xmp.a
  libMotionCam/thirdparty/zstd/lib/libzstd.a
  libMotionCam/thirdparty/pfor/arm64-v8a/lib/libic.a
  libMotionCam/libMotionCam/libs/libmotioncam-encoder.a
  libMotionCam/libMotionCam/halide/arm64-v8a/generate_stats.a
  libMotionCam/libMotionCam/halide/arm64-v8a/build_bayer.a
  libMotionCam/libMotionCam/halide/arm64-v8a/build_bayer2.a
  libMotionCam/libMotionCam/halide/arm64-v8a/measure_noise.a
  libMotionCam/libMotionCam/halide/arm64-v8a/fast_preview.a
  libMotionCam/libMotionCam/halide/arm64-v8a/fast_preview2.a
  libMotionCam/libMotionCam/halide/arm64-v8a/linear_image.a
  libMotionCam/libMotionCam/halide/arm64-v8a/hdr_mask.a
  libMotionCam/libMotionCam/halide/arm64-v8a/generate_edges.a
  libMotionCam/libMotionCam/halide/arm64-v8a/measure_image.a
  libMotionCam/libMotionCam/halide/arm64-v8a/deinterleave_raw.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_portrait2.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_landscape2.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_reverse_portrait2.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_reverse_landscape2.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_portrait4.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_landscape4.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_reverse_portrait4.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_reverse_landscape4.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_portrait8.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_landscape8.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_reverse_portrait8.a
  libMotionCam/libMotionCam/halide/arm64-v8a/preview_reverse_landscape8.a
  libMotionCam/libMotionCam/halide/arm64-v8a/postprocess.a
  libMotionCam/libMotionCam/halide/arm64-v8a/fuse_denoise_3x3.a
  libMotionCam/libMotionCam/halide/arm64-v8a/fuse_denoise_5x5.a
  libMotionCam/libMotionCam/halide/arm64-v8a/fuse_denoise_7x7.a
  libMotionCam/libMotionCam/halide/arm64-v8a/forward_transform.a
  libMotionCam/libMotionCam/halide/arm64-v8a/fuse_image.a
  libMotionCam/libMotionCam/halide/arm64-v8a/inverse_transform.a
  libMotionCam/libMotionCam/halide/arm64-v8a/halide_runtime_host.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/libtegra_hal.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/libtbb.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/liblibtiff.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/liblibjpeg-turbo.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/liblibpng.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/libcpufeatures.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/liblibwebp.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/liblibopenjp2.a
  libMotionCam/thirdparty/opencv/thirdparty/libs/arm64-v8a/libittnotify.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_flann.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_calib3d.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_features2d.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_xfeatures2d.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_video.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_imgproc.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_ximgproc.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_imgcodecs.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_photo.a
  libMotionCam/thirdparty/opencv/libs/arm64-v8a/libopencv_core.a
)

missing=()
for rel in "${required[@]}"; do
  [[ -f "$ROOT/$rel" ]] || missing+=("$rel")
done

echo "MotionCam arm64-v8a dependency preflight"
echo "Root: $ROOT"
echo "Present: $((${#required[@]} - ${#missing[@]}))/${#required[@]}"
echo "Missing: ${#missing[@]}"
if ((${#missing[@]})); then
  printf ' - %s\n' "${missing[@]}"
  if [[ "$REPORT_ONLY" == true ]]; then
    echo "REPORT ONLY: native integration remains disabled until all dependencies are supplied."
    exit 0
  fi
  exit 1
fi
echo "All declared native dependency archives are present."
