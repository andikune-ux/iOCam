package dev.andikune.iocams

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object UpdateManager {
    private const val RELEASE_API = "https://api.github.com/repos/andikune-ux/iOCam/releases/latest"
    private const val APK_ASSET = "app-release.apk"
    private const val PREFS = "iocam_update_preferences"
    private const val SKIPPED_VERSION = "skipped_version"
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun check(context: Context) {
        val appContext = context.applicationContext
        Toast.makeText(context, "Memeriksa pembaruan iOCam…", Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "iOCam-Android")
                }
                val status = connection.responseCode
                if (status == HttpURLConnection.HTTP_NOT_FOUND) {
                    connection.disconnect()
                    throw IllegalStateException("Belum ada release stabil iOCam yang dipublikasikan.")
                }
                if (status !in 200..299) {
                    connection.disconnect()
                    throw IllegalStateException("GitHub mengembalikan HTTP $status.")
                }
                val payload = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                connection.disconnect()
                val release = JSONObject(payload)
                if (release.optBoolean("draft", false) || release.optBoolean("prerelease", false)) {
                    throw IllegalStateException("Belum ada release stabil yang tersedia.")
                }
                val tag = release.optString("tag_name").removePrefix("v")
                val assetList = release.optJSONArray("assets") ?: throw IllegalStateException("APK release tidak ditemukan.")
                var downloadUrl: String? = null
                for (i in 0 until assetList.length()) {
                    val asset = assetList.getJSONObject(i)
                    if (asset.optString("name") == APK_ASSET) {
                        downloadUrl = asset.optString("browser_download_url")
                        break
                    }
                }
                if (downloadUrl.isNullOrBlank()) throw IllegalStateException("File APK belum tersedia pada GitHub Release.")

                val current = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                val currentCode = if (Build.VERSION.SDK_INT >= 28) current.longVersionCode else current.versionCode.toLong()
                val remoteCode = release.optLong("target_commitish_version_code", -1L)
                val releaseBody = release.optString("body")
                val versionCodeFromBody = Regex("(?im)^VersionCode:\\s*(\\d+)\\s*$").find(releaseBody)?.groupValues?.get(1)?.toLongOrNull()
                val latestCode = versionCodeFromBody ?: remoteCode
                if (latestCode <= 0L) {
                    // Fall back to the release tag when older release metadata has no version code.
                    val latest = tag.split(".").mapNotNull { it.toIntOrNull() }
                    val installed = current.versionName.orEmpty().removePrefix("v").split(".").mapNotNull { it.toIntOrNull() }
                    val newer = compareVersions(latest, installed) > 0
                    mainHandler.post {
                        if (newer) showUpdateDialog(context, tag, downloadUrl)
                        else Toast.makeText(context, "iOCam sudah menggunakan versi terbaru.", Toast.LENGTH_LONG).show()
                    }
                } else {
                    mainHandler.post {
                        if (latestCode > currentCode) showUpdateDialog(context, tag, downloadUrl)
                        else Toast.makeText(context, "iOCam sudah menggunakan versi terbaru.", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (error: Exception) {
                appContext.mainExecutor.execute {
                    AlertDialog.Builder(context)
                        .setTitle("Pemeriksaan update gagal")
                        .setMessage(error.message ?: "Tidak dapat menghubungi GitHub. Periksa koneksi internet.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    private fun compareVersions(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left.compareTo(right)
        }
        return 0
    }

    private fun showUpdateDialog(context: Context, version: String, url: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(SKIPPED_VERSION, null) == version) {
            Toast.makeText(context, "Versi $version dilewati.", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(context)
            .setTitle("Pembaruan tersedia")
            .setMessage("iOCam versi $version tersedia. Unduh APK resmi dari GitHub Releases?")
            .setNeutralButton("Skip") { _, _ -> prefs.edit().putString(SKIPPED_VERSION, version).apply() }
            .setNegativeButton("Nanti", null)
            .setPositiveButton("Update") { _, _ -> downloadAndInstall(context, url, version) }
            .show()
    }

    private fun downloadAndInstall(context: Context, url: String, version: String) {
        Toast.makeText(context, "Mengunduh pembaruan…", Toast.LENGTH_LONG).show()
        executor.execute {
            var partial: File? = null
            try {
                val folder = File(context.filesDir, "Pembaruan Aplikasi")
                if (!folder.exists() && !folder.mkdirs()) throw IllegalStateException("Folder update tidak dapat dibuat.")
                val apk = File(folder, APK_ASSET)
                partial = File(folder, "$APK_ASSET.part")
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "iOCam-Android")
                }
                if (connection.responseCode !in 200..299) throw IllegalStateException("Server mengembalikan HTTP ${connection.responseCode}.")
                val length = connection.contentLengthLong
                if (length > 250L * 1024L * 1024L) throw IllegalStateException("Ukuran APK tidak wajar.")
                connection.inputStream.use { input ->
                    partial.outputStream().buffered().use { output -> input.copyTo(output) }
                }
                connection.disconnect()
                if (!partial.isFile || partial.length() < 1L || (length > 0 && partial.length() != length)) {
                    throw IllegalStateException("Unduhan APK tidak lengkap.")
                }
                verifyApk(context, partial)
                if (apk.exists()) apk.delete()
                if (!partial.renameTo(apk)) throw IllegalStateException("APK tidak dapat disimpan.")
                mainHandler.post { install(context, apk) }
            } catch (error: Exception) {
                partial?.delete()
                mainHandler.post {
                    AlertDialog.Builder(context)
                        .setTitle("Update gagal")
                        .setMessage(error.message ?: "APK gagal diunduh atau diverifikasi.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    private fun verifyApk(context: Context, apk: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val candidate = pm.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw IllegalStateException("APK tidak valid.")
        if (candidate.packageName != context.packageName) throw IllegalStateException("Package APK tidak cocok dengan iOCam.")
        val installed = pm.getPackageInfo(context.packageName, flags)
        val candidateSignatures = signatures(candidate)
        val installedSignatures = signatures(installed)
        if (candidateSignatures.isEmpty() || installedSignatures.isEmpty() || candidateSignatures != installedSignatures) {
            throw IllegalStateException("Sertifikat APK berbeda. Instalasi dibatalkan demi keamanan.")
        }
        val newCode = if (Build.VERSION.SDK_INT >= 28) candidate.longVersionCode else candidate.versionCode.toLong()
        val oldCode = if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode else installed.versionCode.toLong()
        if (newCode <= oldCode) throw IllegalStateException("Versi APK bukan pembaruan yang lebih baru.")
    }

    private fun signatures(info: PackageInfo): Set<String> {
        val values = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return values?.map { android.util.Base64.encodeToString(it.toByteArray(), android.util.Base64.NO_WRAP) }?.toSet() ?: emptySet()
    }

    private fun install(context: Context, apk: File) {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(context)
                .setTitle("Izinkan instalasi iOCam")
                .setMessage("Android memerlukan izin khusus agar iOCam dapat membuka pemasang APK. Aktifkan izin untuk iOCam, lalu tekan Update lagi.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Buka pengaturan") { _, _ ->
                    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                .show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
