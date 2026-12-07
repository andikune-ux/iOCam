package dev.andikune.iocams

import android.app.Application
import android.util.Log
import java.io.File

class IocamApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        val crashStore = CrashLogStore(File(filesDir, CRASH_LOG_FILE))
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                crashStore.save(throwable)
            } catch (storageError: Exception) {
                Log.e(TAG, "Unable to persist crash log", storageError)
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    companion object {
        const val CRASH_LOG_FILE = "crashlogs/last-crash.txt"
        private const val TAG = "iOCamCrashHandler"
    }
}
