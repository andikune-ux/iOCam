package dev.andikune.iocams

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Lightweight in-app gallery limited to media created in DCIM/iOCam.
 * It uses MediaStore thumbnails and does not request broad media access on
 * Android 10+, where the app can access media it owns.
 */
class GalleryActivity : AppCompatActivity() {
    private data class MediaItem(val uri: Uri, val isVideo: Boolean, val id: Long)
    private val items = mutableListOf<MediaItem>()
    private lateinit var adapter: GalleryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 41)
            showShell()
            return
        }
        showShell()
        loadMedia()
    }

    private fun showShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF101010.toInt())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(-1)
            gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(44), dp(48)))
        val title = TextView(this).apply {
            text = "Galeri iOCam"
            textSize = 19f
            setTextColor(-1)
            setPadding(dp(8), 0, 0, 0)
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(48), 1f))
        val refresh = TextView(this).apply {
            text = "⟳"
            textSize = 27f
            setTextColor(-1)
            gravity = Gravity.CENTER
            setOnClickListener { loadMedia() }
        }
        header.addView(refresh, LinearLayout.LayoutParams(dp(44), dp(48)))
        root.addView(header)
        val tabs = TextView(this).apply {
            text = "Semua     Foto     Video"
            textSize = 13f
            setTextColor(0xFFCCCCCC.toInt())
            setPadding(dp(18), dp(4), dp(18), dp(12))
        }
        root.addView(tabs)
        val grid = GridView(this).apply {
            numColumns = 3
            verticalSpacing = dp(2)
            horizontalSpacing = dp(2)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            setPadding(dp(2), 0, dp(2), dp(2))
        }
        adapter = GalleryAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ -> openItem(items[position]) }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun loadMedia() {
        items.clear()
        queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false)
        queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
        items.sortByDescending { item ->
            runCatching {
                contentResolver.query(item.uri, arrayOf(MediaStore.MediaColumns.DATE_ADDED), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
            }.getOrDefault(0L)
        }
        if (::adapter.isInitialized) adapter.notifyDataSetChanged()
    }

    private fun queryCollection(collection: Uri, isVideo: Boolean) {
        val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATA)
        val selection: String
        val args: Array<String>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            args = arrayOf("%DCIM/iOCam%")
        } else {
            selection = "${MediaStore.MediaColumns.DATA} LIKE ?"
            args = arrayOf("%/DCIM/iOCam/%")
        }
        val sort = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        contentResolver.query(collection, projection, selection, args, sort)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                items.add(MediaItem(ContentUris.withAppendedId(collection, id), isVideo, id))
            }
        }
    }

    private fun openItem(item: MediaItem) {
        val mime = if (item.isVideo) "video/*" else "image/*"
        try {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(item.uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka media ini.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) loadMedia()
        else if (requestCode == 41) Toast.makeText(this, "Izin penyimpanan diperlukan untuk galeri pada Android lama.", Toast.LENGTH_LONG).show()
    }

    private inner class GalleryAdapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = items[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val frame = (convertView as? FrameLayout) ?: FrameLayout(this@GalleryActivity).apply {
                layoutParams = AbsListViewLayout()
            }
            val image = (frame.getChildAt(0) as? ImageView) ?: ImageView(this@GalleryActivity).also {
                it.scaleType = ImageView.ScaleType.CENTER_CROP
                frame.addView(it, FrameLayout.LayoutParams(-1, -1))
            }
            val item = items[position]
            image.setImageBitmap(loadThumbnail(item))
            return frame
        }
    }

    private fun loadThumbnail(item: MediaItem): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentResolver.loadThumbnail(item.uri, android.util.Size(320, 320), null)
            } else if (item.isVideo) {
                MediaStore.Video.Thumbnails.getThumbnail(contentResolver, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
            } else {
                MediaStore.Images.Thumbnails.getThumbnail(contentResolver, item.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
            }
        } catch (_: Exception) { null }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun AbsListViewLayout() = android.widget.AbsListView.LayoutParams(-1, dp(132))
}
