package dev.andikune.iocams

import android.content.Context
import java.io.File

/**
 * App-private storage required by AI Rulebook V3.
 * No broad/shared-storage permission is needed for these directories.
 */
object IocamStorage {
    private fun rootDirectory(context: Context): File =
        File(context.filesDir, "iOCam")

    fun updateDirectory(context: Context): File =
        File(rootDirectory(context), "Pembaruan Aplikasi")

    fun crashDirectory(context: Context): File =
        File(rootDirectory(context), "Log Crash")

    fun ensureDirectories(context: Context): Boolean {
        val root = rootDirectory(context)
        val updates = updateDirectory(context)
        val crashes = crashDirectory(context)
        return (root.isDirectory || root.mkdirs()) &&
            (updates.isDirectory || updates.mkdirs()) &&
            (crashes.isDirectory || crashes.mkdirs())
    }
}
