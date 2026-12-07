package dev.andikune.iocams

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.os.Build
import android.util.Log
import java.io.File
import java.io.InputStreamReader

class IocamApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        val crashStore = CrashLogStore(File(filesDir, CRASH_LOG_FILE))
        // Install the handler before doing any recovery work, so recovery itself
        // cannot fail without leaving a report for the next launch.
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                crashStore.save(throwable)
            } catch (storageError: Throwable) {
                Log.e(TAG, "Unable to persist crash log", storageError)
            } finally {
                if (previousHandler != null) {
                    previousHandler.uncaughtException(thread, throwable)
                } else {
                    android.os.Process.killProcess(android.os.Process.myPid())
                    kotlin.system.exitProcess(10)
                }
            }
        }

        capturePreviousProcessCrash(crashStore)
    }

    private fun capturePreviousProcessCrash(crashStore: CrashLogStore) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || crashStore.hasLog()) return
        try {
            val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val previousExit = activityManager.getHistoricalProcessExitReasons(packageName, 0, 8)
                .firstOrNull { info ->
                    info.timestamp < System.currentTimeMillis() &&
                        (info.reason == ApplicationExitInfo.REASON_CRASH ||
                         info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                         info.reason == ApplicationExitInfo.REASON_ANR ||
                         info.reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE)
                } ?: return

            val reason = when (previousExit.reason) {
                ApplicationExitInfo.REASON_CRASH -> "Java/Kotlin crash"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
                ApplicationExitInfo.REASON_ANR -> "Application not responding (ANR)"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Startup initialization failure"
                else -> "Process exit"
            }
            val trace = try {
                previousExit.traceInputStream?.use { stream -> InputStreamReader(stream).readText() }.orEmpty()
            } catch (traceError: Exception) {
                Log.w(TAG, "Unable to read previous process trace", traceError)
                ""
            }
            val report = buildString {
                append("iOCam previous process failure")
                append("\nReason: ").append(reason)
                append("\nTimestamp: ").append(previousExit.timestamp)
                previousExit.description?.let { append("\nDescription: ").append(it) }
                if (trace.isNotBlank()) append("\n\n").append(trace)
            }
            crashStore.save(IllegalStateException(report), previousExit.timestamp)
        } catch (error: Exception) {
            Log.e(TAG, "Unable to inspect previous process exit", error)
        }
    }

    companion object {
        const val CRASH_LOG_FILE = "crashlogs/last-crash.txt"
        private const val TAG = "iOCamCrashHandler"
    }
}
