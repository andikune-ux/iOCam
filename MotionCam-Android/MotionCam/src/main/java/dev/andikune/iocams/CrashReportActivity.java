package dev.andikune.iocams;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

/** Displays the previous process failure without initializing the camera. */
public class CrashReportActivity extends AppCompatActivity {
    public static final String EXTRA_SKIP_REPORT = "dev.andikune.iocams.EXTRA_SKIP_CRASH_REPORT";

    private CrashLogStore crashLogStore;
    private String report;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        crashLogStore = new CrashLogStore(new File(getFilesDir(), IocamApplication.CRASH_LOG_FILE));
        report = crashLogStore.read();
        if (report == null || report.trim().isEmpty()) {
            openCamera();
            return;
        }

        new AlertDialog.Builder(this, R.style.BasicDialog)
                .setTitle(R.string.crash_log_title)
                .setMessage(report)
                .setCancelable(false)
                .setPositiveButton(R.string.crash_log_copy, (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.crash_log_title), report));
                        Toast.makeText(this, R.string.crash_log_copied, Toast.LENGTH_SHORT).show();
                    }
                    openCamera();
                })
                .setNeutralButton(R.string.crash_log_delete, (dialog, which) -> {
                    if (!crashLogStore.delete()) {
                        Toast.makeText(this, R.string.crash_log_delete_failed, Toast.LENGTH_SHORT).show();
                    }
                    openCamera();
                })
                .setNegativeButton(R.string.crash_log_back, (dialog, which) -> finish())
                .show();
    }

    private void openCamera() {
        Intent intent = new Intent(this, CameraActivity.class);
        intent.putExtra(EXTRA_SKIP_REPORT, true);
        startActivity(intent);
        finish();
    }
}
