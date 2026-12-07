package dev.andikune.iocams

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Stores the last uncaught crash in app-private storage for the next launch. */
class CrashLogStore(private val logFile: File) {
    @Synchronized
    fun save(throwable: Throwable, timestampMillis: Long = System.currentTimeMillis()) {
        val writer = StringWriter()
        throwable.printStackTrace(PrintWriter(writer))
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
            .format(Date(timestampMillis))
        logFile.parentFile?.mkdirs()
        logFile.writeText("iOCam crash - $timestamp\n\n${writer}\n")
    }

    @Synchronized fun read(): String? = if (logFile.isFile) logFile.readText() else null
    @Synchronized fun hasLog(): Boolean = logFile.isFile && logFile.length() > 0
    @Synchronized fun delete(): Boolean = !logFile.exists() || logFile.delete()
}
