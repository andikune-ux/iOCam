package dev.andikune.iocams

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.util.concurrent.atomic.AtomicBoolean
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class IocamApplication : Application(), Application.ActivityLifecycleCallbacks {
    private val crashDialogShown = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        IocamStorage.ensureDirectories(this)
        registerActivityLifecycleCallbacks(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                CrashLogStore.write(this, thread, error)
            } catch (_: Throwable) {
                // Never let crash logging replace the original exception.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    override fun onActivityResumed(activity: Activity) {
        if (crashDialogShown.compareAndSet(false, true)) {
            activity.window.decorView.post { CrashLogStore.showIfPresent(activity) }
        }
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

object CrashLogStore {
    private const val FILE_NAME = "crash_latest.txt"

    private fun directory(context: Context) = IocamStorage.crashDirectory(context)

    fun write(context: Context, thread: Thread, error: Throwable) {
        val dir = directory(context)
        if (!dir.exists() && !dir.mkdirs()) return
        val writer = StringWriter()
        error.printStackTrace(PrintWriter(writer))
        val report = buildString {
            appendLine("iOCam crash report")
            appendLine("Waktu: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
            appendLine("Thread: ${thread.name}")
            appendLine("Package: ${context.packageName}")
            appendLine()
            append(writer.toString().take(256_000))
        }
        val temp = File(dir, "$FILE_NAME.tmp")
        temp.writeText(report, Charsets.UTF_8)
        val target = File(dir, FILE_NAME)
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            target.writeText(report, Charsets.UTF_8)
            temp.delete()
        }
    }

    fun showIfPresent(activity: android.app.Activity) {
        val reportFile = File(directory(activity), FILE_NAME)
        if (!reportFile.isFile || activity.isFinishing || activity.isDestroyed) return
        val report = try { reportFile.readText(Charsets.UTF_8) } catch (_: Exception) { return }
        AlertDialog.Builder(activity)
            .setTitle("Log crash sebelumnya")
            .setMessage("iOCam mendeteksi aplikasi pernah berhenti secara tidak normal. Log berada di penyimpanan internal privat iOCam.")
            .setNeutralButton("Kembali", null)
            .setNegativeButton("Hapus") { _, _ ->
                if (!reportFile.delete()) {
                    Toast.makeText(activity, "Gagal menghapus log crash", Toast.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton("Salin") { _, _ ->
                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("iOCam crash log", report))
                Toast.makeText(activity, "Log crash disalin", Toast.LENGTH_SHORT).show()
            }
            .show()
    }
}
