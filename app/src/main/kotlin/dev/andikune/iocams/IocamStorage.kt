package dev.andikune.iocams

import android.os.Environment
import java.io.File

/**
 * Shared public storage layout for iOCam.
 * Android 11+ requires the user-granted MANAGE_EXTERNAL_STORAGE special access
 * before direct filesystem access to this app-owned folder.
 */
object IocamStorage {
    private fun rootDirectory(): File =
        File(Environment.getExternalStorageDirectory(), "iOCam")

    fun updateDirectory(): File = File(rootDirectory(), "Pembaruan Aplikasi")

    fun crashDirectory(): File = File(rootDirectory(), "Log Crash")

    fun ensureDirectories(): Boolean {
        val root = rootDirectory()
        val updates = updateDirectory()
        val crashes = crashDirectory()
        return (root.isDirectory || root.mkdirs()) &&
            (updates.isDirectory || updates.mkdirs()) &&
            (crashes.isDirectory || crashes.mkdirs())
    }
}
