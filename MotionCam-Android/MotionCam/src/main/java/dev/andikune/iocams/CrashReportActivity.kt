package dev.andikune.iocams

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File

/** Displays the previous process failure without initializing the camera. */
class CrashReportActivity : AppCompatActivity() {
    private lateinit var crashLogStore: CrashLogStore
    private var report: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        crashLogStore = CrashLogStore(File(filesDir, IocamApplication.CRASH_LOG_FILE))
        report = crashLogStore.read().orEmpty()
        if (report.isBlank()) {
            openCamera()
            return
        }

        AlertDialog.Builder(this, R.style.BasicDialog)
            .setTitle(R.string.crash_log_title)
            .setMessage(report)
            .setCancelable(false)
            .setPositiveButton(R.string.crash_log_copy) { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(
                        ClipData.newPlainText(getString(R.string.crash_log_title), report)
                    )
                    Toast.makeText(this, R.string.crash_log_copied, Toast.LENGTH_SHORT).show()
                }
                openCamera()
            }
            .setNeutralButton(R.string.crash_log_delete) { _, _ ->
                if (!crashLogStore.delete()) {
                    Toast.makeText(this, R.string.crash_log_delete_failed, Toast.LENGTH_SHORT).show()
                }
                openCamera()
            }
            .setNegativeButton(R.string.crash_log_back) { _, _ -> finish() }
            .show()
    }

    private fun openCamera() {
        startActivity(Intent(this, CameraActivity::class.java).putExtra(EXTRA_SKIP_REPORT, true))
        finish()
    }

    companion object {
        const val EXTRA_SKIP_REPORT = "dev.andikune.iocams.EXTRA_SKIP_CRASH_REPORT"
    }
}
