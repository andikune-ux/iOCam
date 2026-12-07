package dev.andikune.iocams;

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.graphics.ImageFormat;
import android.os.Build;
import android.os.Bundle;
import android.util.Range;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Read-only Camera2 capability diagnostics. Does not open or modify the camera. */
public class DeviceTestActivity extends AppCompatActivity {
    private LinearLayout content;
    private TextView summary;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Uji Perangkat");
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        content.setPadding(pad, pad, pad, pad);
        scroll.addView(content);
        setContentView(scroll);

        TextView title = text("DIAGNOSTIK KAMERA", 20, true);
        content.addView(title);
        content.addView(text(Build.MANUFACTURER + " " + Build.MODEL
                + "\nAndroid " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")",
                14, false));
        summary = text("", 15, true);
        summary.setPadding(0, dp(12), 0, dp(8));
        content.addView(summary);

        Button refresh = new Button(this);
        refresh.setText("UJI ULANG PERANGKAT");
        refresh.setOnClickListener(v -> runDiagnostics());
        content.addView(refresh);

        content.addView(text("Hasil pemeriksaan berasal dari metadata Camera2 yang dilaporkan oleh firmware. "
                + "Status tidak didukung berarti fitur tidak diumumkan oleh kamera; status info berarti "
                + "fitur perlu pengujian tambahan atau tidak dapat dipastikan hanya dari metadata.",
                13, false));
        runDiagnostics();
    }

    private void runDiagnostics() {
        content.removeViews(4, Math.max(0, content.getChildCount() - 4));
        int supported = 0, unsupported = 0, unknown = 0, cameras = 0;
        CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            String[] ids = manager.getCameraIdList();
            cameras = ids.length;
            if (ids.length == 0) {
                addLine("[TIDAK] Tidak ada kamera yang terdeteksi", true);
            }
            for (String id : ids) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                List<String> rows = new ArrayList<>();
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                Integer level = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
                int[] caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
                boolean backward = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE);
                boolean raw = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW);
                boolean manualSensor = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR);
                boolean manualPost = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING);
                boolean burst = has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE);

                String facingName = facing == null ? "Tidak diketahui" :
                        facing == CameraCharacteristics.LENS_FACING_FRONT ? "Depan" :
                        facing == CameraCharacteristics.LENS_FACING_BACK ? "Belakang" :
                        facing == CameraCharacteristics.LENS_FACING_EXTERNAL ? "Eksternal" : "Lainnya";
                rows.add("ID kamera: " + id + " • " + facingName);
                rows.add("Camera2 hardware level: " + hardwareLevel(level));
                rows.add(status("Camera2 / kontrol kamera standar", backward));
                rows.add(status("RAW sensor (DNG/RAW pipeline)", raw));
                rows.add(status("Manual sensor (ISO & shutter)", manualSensor));
                rows.add(status("Manual post-processing", manualPost));
                rows.add(status("Burst capture capability", burst));

                int[] af = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
                int[] ae = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES);
                int[] awb = c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES);
                rows.add(status("Autofocus", contains(af, CaptureRequest.CONTROL_AF_MODE_AUTO)
                        || contains(af, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)));
                rows.add(status("Continuous autofocus", contains(af, CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_PICTURE)));
                rows.add(status("Auto exposure", ae != null && ae.length > 0));
                rows.add(status("Auto white balance", awb != null && awb.length > 0));

                Boolean flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                rows.add(status("Flash", Boolean.TRUE.equals(flash)));
                int[] videoStab = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
                int[] opticalStab = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION);
                rows.add(status("Video stabilization", contains(videoStab, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)));
                rows.add(status("Optical stabilization (OIS)", contains(opticalStab, 1)));

                StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (map != null) {
                    Size[] jpeg = map.getOutputSizes(ImageFormat.JPEG);
                    Size[] rawSizes = raw ? map.getOutputSizes(ImageFormat.RAW_SENSOR) : null;
                    Size[] yuv = map.getOutputSizes(android.graphics.ImageFormat.YUV_420_888);
                    rows.add(status("Output JPEG", jpeg != null && jpeg.length > 0));
                    rows.add(status("Output YUV_420_888", yuv != null && yuv.length > 0));
                    rows.add(status("Output RAW_SENSOR", rawSizes != null && rawSizes.length > 0));
                    if (jpeg != null && jpeg.length > 0)
                        rows.add("Resolusi JPEG maksimum: " + largest(jpeg));
                    if (rawSizes != null && rawSizes.length > 0)
                        rows.add("Resolusi RAW maksimum: " + largest(rawSizes));
                    if (Build.VERSION.SDK_INT >= 23) {
                        Size[] highSpeed = map.getHighSpeedVideoSizes();
                        rows.add(status("High-speed video stream", highSpeed != null && highSpeed.length > 0));
                    }
                } else {
                    rows.add("[INFO] Stream configuration map tidak tersedia");
                }

                Range<Integer> iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
                Range<Long> exposure = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
                rows.add(iso == null ? "[TIDAK] Rentang ISO manual tidak tersedia" :
                        "[DIDUKUNG] Rentang ISO: " + iso.getLower() + "–" + iso.getUpper());
                rows.add(exposure == null ? "[TIDAK] Rentang shutter manual tidak tersedia" :
                        String.format(Locale.US, "[DIDUKUNG] Shutter: %.6f–%.3f detik",
                                exposure.getLower() / 1.0e9, exposure.getUpper() / 1.0e9));

                float[] focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                if (focal != null && focal.length > 0)
                    rows.add("Focal length: " + join(focal) + " mm");
                android.util.SizeF sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                android.util.Size pixels = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
                if (sensor != null) rows.add("Ukuran sensor: " + sensor.getWidth() + " × " + sensor.getHeight() + " mm");
                if (pixels != null) rows.add("Resolusi sensor: " + pixels.getWidth() + " × " + pixels.getHeight());

                if (Build.VERSION.SDK_INT >= 28) {
                    rows.add(status("Logical multi-camera", has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)));
                    rows.add(status("Depth output", has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)));
                    rows.add(status("YUV reprocessing", has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING)));
                    rows.add(status("Private reprocessing", has(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING)));
                    rows.add("Kamera fisik dalam logical camera: " + c.getPhysicalCameraIds().size());
                }

                boolean gcamIndicators = level != null
                        && (level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL
                        || level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3)
                        && raw && manualSensor && manualPost;
                rows.add("[INFO] Indikator kompatibilitas GCam: " +
                        (gcamIndicators ? "cukup lengkap (bukan jaminan semua port GCam berjalan)" :
                                "terbatas; kompatibilitas port GCam tidak bisa dipastikan dari API saja"));

                int cardStart = content.getChildCount();
                TextView header = text("KAMERA " + id.toUpperCase(Locale.US), 17, true);
                header.setPadding(0, dp(18), 0, dp(6));
                content.addView(header);
                for (String row : rows) {
                    content.addView(text(row, 14, row.startsWith("[TIDAK]")));
                    if (row.startsWith("[DIDUKUNG]")) supported++;
                    else if (row.startsWith("[TIDAK]")) unsupported++;
                    else if (row.startsWith("[INFO]")) unknown++;
                }
            }
        } catch (CameraAccessException | RuntimeException e) {
            addLine("[INFO] Pemeriksaan kamera gagal: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " — " + e.getMessage()), true);
            unknown++;
        }
        summary.setText("Kamera terdeteksi: " + cameras + " • Didukung: " + supported
                + " • Tidak didukung: " + unsupported + " • Info/perlu uji: " + unknown);
        addLine("Catatan: hasil ini menguji kemampuan yang diumumkan Camera2. "
                + "Dukungan GCam bergantung pada HAL, vendor extensions, pemrosesan ISP, dan port aplikasi; "
                + "tidak ada satu hasil API yang dapat menjamin semua fitur GCam.", false);
    }

    private String status(String label, boolean ok) {
        return (ok ? "[DIDUKUNG] " : "[TIDAK] ") + label;
    }

    private boolean has(int[] values, int target) {
        return contains(values, target);
    }

    private boolean contains(int[] values, int target) {
        if (values == null) return false;
        for (int value : values) if (value == target) return true;
        return false;
    }

    private String hardwareLevel(Integer level) {
        if (level == null) return "Tidak diketahui";
        switch (level) {
            case CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY: return "LEGACY";
            case CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED: return "LIMITED";
            case CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL: return "FULL";
            case CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3: return "LEVEL_3";
            default: return "EXTERNAL / lainnya (" + level + ")";
        }
    }

    private String largest(Size[] sizes) {
        Size best = sizes[0];
        long area = (long) best.getWidth() * best.getHeight();
        for (Size size : sizes) {
            long candidate = (long) size.getWidth() * size.getHeight();
            if (candidate > area) { best = size; area = candidate; }
        }
        return best.getWidth() + " × " + best.getHeight();
    }

    private String join(float[] values) {
        StringBuilder out = new StringBuilder();
        for (float value : values) {
            if (out.length() > 0) out.append(", ");
            out.append(String.format(Locale.US, "%.2f", value));
        }
        return out.toString();
    }

    private void addLine(String value, boolean warning) {
        TextView view = text(value, 14, warning);
        view.setPadding(0, dp(8), 0, dp(8));
        content.addView(view);
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(getColor(android.R.color.white));
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        view.setPadding(0, dp(4), 0, dp(4));
        return view;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
