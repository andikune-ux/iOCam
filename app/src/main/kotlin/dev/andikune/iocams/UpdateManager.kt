package dev.andikune.iocams

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import android.view.ContextThemeWrapper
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
                if (!Regex("^\\d+\\.\\d+\\.\\d+$").matches(tag)) {
                    throw IllegalStateException("Tag versi release tidak valid.")
                }
                val assetList = release.optJSONArray("assets") ?: throw IllegalStateException("APK release tidak ditemukan.")
                var downloadUrl: String? = null
                for (i in 0 until assetList.length()) {
                    val asset = assetList.getJSONObject(i)
                    if (asset.optString("name") == APK_ASSET) {
                        downloadUrl = asset.optString("browser_download_url")
                        break
                    }
                }
                val apkUrl = downloadUrl?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("File APK belum tersedia pada GitHub Release.")

                val installed = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                val latestParts = tag.split(".").map { it.toInt() }
                val installedParts = installed.versionName.orEmpty().removePrefix("v")
                    .split(".").map { it.toIntOrNull() ?: 0 }
                val newer = compareVersions(latestParts, installedParts) > 0
                mainHandler.post {
                    if (!isActivityUsable(context)) return@post
                    if (newer) showUpdateDialog(context, tag, apkUrl)
                    else Toast.makeText(context, "iOCam sudah menggunakan versi terbaru.", Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                mainHandler.post {
                    if (!isActivityUsable(context)) return@post
                    AlertDialog.Builder(ContextThemeWrapper(context, R.style.DarkDialog))
                        .setTitle("Pemeriksaan update gagal")
                        .setMessage(error.message ?: "Tidak dapat menghubungi GitHub. Periksa koneksi internet.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    private fun isActivityUsable(context: Context): Boolean =
        context !is android.app.Activity || (!context.isFinishing && !context.isDestroyed)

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
        AlertDialog.Builder(ContextThemeWrapper(context, R.style.DarkDialog))
            .setTitle("Pembaruan tersedia")
            .setMessage("iOCam versi $version tersedia. Unduh APK resmi dari GitHub Releases?")
            .setNeutralButton("Skip") { _, _ -> prefs.edit().putString(SKIPPED_VERSION, version).apply() }
            .setNegativeButton("Nanti", null)
            .setPositiveButton("Update") { _, _ -> downloadAndInstall(context, url) }
            .show()
    }

    private fun downloadAndInstall(context: Context, url: String) {
        Toast.makeText(context, "Mengunduh pembaruan…", Toast.LENGTH_LONG).show()
        executor.execute {
            val folder = IocamStorage.updateDirectory()
            val apk = File(folder, APK_ASSET)
            val partFile = File(folder, "$APK_ASSET.part")
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                    throw IllegalStateException("Aktifkan izin Akses semua file untuk menyimpan APK di Penyimpanan Internal/iOCam/Pembaruan Aplikasi.")
                }
                if (!folder.exists() && !folder.mkdirs()) throw IllegalStateException("Folder update tidak dapat dibuat.")
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "iOCam-Android")
                }
                try {
                    val status = connection.responseCode
                    if (status !in 200..299) throw IllegalStateException("Unduhan gagal: HTTP $status.")
                    val length = connection.contentLengthLong
                    if (length > 250L * 1024L * 1024L) throw IllegalStateException("Ukuran APK tidak wajar.")
                    connection.inputStream.use { input ->
                        partFile.outputStream().buffered().use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var total = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                total += read
                                if (total > 250L * 1024L * 1024L) {
                                    throw IllegalStateException("Unduhan melebihi batas ukuran APK.")
                                }
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    if (!partFile.isFile || partFile.length() < 1L || (length > 0 && partFile.length() != length)) {
                        throw IllegalStateException("Unduhan APK tidak lengkap.")
                    }
                } finally {
                    connection.disconnect()
                }
                verifyApk(context, partFile)
                if (apk.exists() && !apk.delete()) throw IllegalStateException("APK lama tidak dapat diganti.")
                if (!partFile.renameTo(apk)) throw IllegalStateException("APK tidak dapat disimpan.")
                mainHandler.post {
                    if (isActivityUsable(context)) install(context, apk)
                }
            } catch (error: Exception) {
                partFile.delete()
                mainHandler.post {
                    if (!isActivityUsable(context)) return@post
                    AlertDialog.Builder(ContextThemeWrapper(context, R.style.DarkDialog))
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

    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): Set<String> {
        val values = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        }
        return values?.map { android.util.Base64.encodeToString(it.toByteArray(), android.util.Base64.NO_WRAP) }?.toSet() ?: emptySet()
    }

    private fun install(context: Context, apk: File) {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(ContextThemeWrapper(context, R.style.DarkDialog))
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
