package dev.andikune.iocams

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.util.LruCache
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.AbsListView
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
    private data class MediaItem(val uri: Uri, val isVideo: Boolean, val id: Long, val dateAdded: Long)
    private val items = mutableListOf<MediaItem>()
    private val thumbnailExecutor = Executors.newFixedThreadPool(3)
    private val queryExecutor = Executors.newSingleThreadExecutor()
    private val displayedItems = mutableListOf<MediaItem>()
    private var loadingMedia = false
    private var loadGeneration = 0
    private val pageSize = 60
    private val mainHandler = Handler(Looper.getMainLooper())
    private val thumbnailCache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private var filter = 0
    private lateinit var adapter: GalleryAdapter
    private val filterViews = mutableListOf<TextView>()
    private val favorites by lazy { getSharedPreferences("iocam_gallery", MODE_PRIVATE) }
    private fun isFavorite(item: MediaItem) = favorites.getStringSet("favorites", emptySet())?.contains(item.uri.toString()) == true
    private fun toggleFavorite(item: MediaItem) {
        val updated = favorites.getStringSet("favorites", emptySet())?.toMutableSet() ?: mutableSetOf()
        val key = item.uri.toString()
        val added = if (updated.contains(key)) { updated.remove(key); false } else { updated.add(key); true }
        favorites.edit().putStringSet("favorites", updated).apply()
        adapter.notifyDataSetChanged()
        Toast.makeText(this, if (added) "Ditambahkan ke Favorit." else "Dihapus dari Favorit.", Toast.LENGTH_SHORT).show()
    }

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
        val filters = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        listOf("Semua", "Foto", "Video", "Favorit").forEachIndexed { index, label ->
            val chip = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 13f
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setOnClickListener { filter = index; updateFilters(); resetVisiblePage() }
            }
            filterViews.add(chip)
            filters.addView(chip, LinearLayout.LayoutParams(0, dp(38), 1f))
        }
        root.addView(filters)
        val grid = GridView(this).apply {
            numColumns = 3
            verticalSpacing = dp(2)
            horizontalSpacing = dp(2)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            setPadding(dp(2), 0, dp(2), dp(2))
        }
        adapter = GalleryAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ -> openItem(displayedItems[position]) }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            showActions(displayedItems[position])
            true
        }
        grid.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) = Unit
            override fun onScroll(view: AbsListView?, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) {
                if (totalItemCount > 0 && firstVisibleItem + visibleItemCount >= totalItemCount - 12) appendVisiblePage()
            }
        })
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        updateFilters()
        setContentView(root)
    }

    private fun loadMedia() {
        val generation = ++loadGeneration
        loadingMedia = true
        queryExecutor.execute {
            val result = mutableListOf<MediaItem>()
            queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, result)
            queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, result)
            result.sortByDescending { it.dateAdded }
            mainHandler.post {
                if (isFinishing || generation != loadGeneration) return@post
                items.clear()
                items.addAll(result)
                loadingMedia = false
                resetVisiblePage()
            }
        }
    }

    private fun resetVisiblePage() {
        displayedItems.clear()
        appendVisiblePage()
        if (::adapter.isInitialized) adapter.notifyDataSetChanged()
    }

    private fun appendVisiblePage() {
        if (loadingMedia) return
        val source = visibleItems()
        val start = displayedItems.size
        if (start >= source.size) return
        val end = (start + pageSize).coerceAtMost(source.size)
        displayedItems.addAll(source.subList(start, end))
        if (::adapter.isInitialized) adapter.notifyDataSetChanged()
    }

    private fun queryCollection(collection: Uri, isVideo: Boolean, destination: MutableList<MediaItem>) {
        val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATE_ADDED)
        } else {
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DATE_ADDED)
        }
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
            val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                destination.add(MediaItem(ContentUris.withAppendedId(collection, id), isVideo, id, cursor.getLong(dateColumn)))
            }
        }
    }

    private fun visibleItems(): List<MediaItem> = when (filter) {
        1 -> items.filter { !it.isVideo }
        2 -> items.filter { it.isVideo }
        3 -> items.filter { isFavorite(it) }
        else -> items
    }

    private fun updateFilters() {
        filterViews.forEachIndexed { index, view ->
            val selected = index == filter
            view.setTextColor(if (selected) 0xFF101010.toInt() else -1)
            view.setBackgroundColor(if (selected) -1 else 0xFF303030.toInt())
        }
    }

    private fun showActions(item: MediaItem) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setItems(arrayOf(if (isFavorite(item)) "Hapus dari Favorit" else "Tambahkan ke Favorit", "Bagikan", "Detail", "Hapus")) { _, choice ->
                when (choice) {
                    0 -> toggleFavorite(item)
                    1 -> shareItem(item)
                    2 -> showDetails(item)
                    3 -> androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Hapus media?")
                        .setMessage("File akan dihapus dari DCIM/iOCam.")
                        .setNegativeButton("Batal", null)
                        .setPositiveButton("Hapus") { _, _ ->
                            try {
                                if (contentResolver.delete(item.uri, null, null) > 0) {
                                    loadMedia()
                                    Toast.makeText(this, "Media dihapus.", Toast.LENGTH_SHORT).show()
                                }
                            } catch (_: SecurityException) {
                                Toast.makeText(this, "Izin menghapus media ditolak.", Toast.LENGTH_LONG).show()
                            }
                        }.show()
                }
            }.show()
    }

    private fun shareItem(item: MediaItem) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = if (item.isVideo) "video/*" else "image/*"
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Bagikan media"))
    }

    private fun showDetails(item: MediaItem) {
        val columns = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE)
        val message = contentResolver.query(item.uri, columns, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME))
                val size = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE))
                "Nama: $name\nUkuran: ${android.text.format.Formatter.formatShortFileSize(this, size)}"
            } else item.uri.toString()
        } ?: item.uri.toString()
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Detail media").setMessage(message).setPositiveButton("Tutup", null).show()
    }

    private fun openItem(item: MediaItem) {
        val list = displayedItems.toList()
        val index = list.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
        startActivity(Intent(this, MediaViewerActivity::class.java).apply {
            putStringArrayListExtra(MediaViewerActivity.EXTRA_ITEMS, ArrayList(list.map { it.uri.toString() }))
            putExtra(MediaViewerActivity.EXTRA_INDEX, index)
            putExtra(MediaViewerActivity.EXTRA_VIDEO, item.isVideo)
        })
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) loadMedia()
        else if (requestCode == 41) Toast.makeText(this, "Izin penyimpanan diperlukan untuk galeri pada Android lama.", Toast.LENGTH_LONG).show()
    }

    private inner class GalleryAdapter : BaseAdapter() {
        override fun getCount() = displayedItems.size
        override fun getItem(position: Int) = displayedItems[position]
        override fun getItemId(position: Int) = displayedItems[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val frame = (convertView as? FrameLayout) ?: FrameLayout(this@GalleryActivity).apply {
                layoutParams = AbsListViewLayout()
            }
            val image = (frame.getChildAt(0) as? ImageView) ?: ImageView(this@GalleryActivity).also {
                it.scaleType = ImageView.ScaleType.CENTER_CROP
                frame.addView(it, FrameLayout.LayoutParams(-1, -1))
            }
            val item = displayedItems[position]
            val cacheKey = item.uri.toString()
            image.tag = cacheKey
            image.setImageBitmap(thumbnailCache.get(cacheKey))
            if (thumbnailCache.get(cacheKey) == null) {
                thumbnailExecutor.execute {
                    val bitmap = loadThumbnail(item)
                    if (bitmap != null) thumbnailCache.put(cacheKey, bitmap)
                    mainHandler.post {
                        if (!isFinishing && image.tag == cacheKey) image.setImageBitmap(bitmap)
                    }
                }
            }
            var favoriteMark = frame.findViewWithTag<TextView>("favorite_mark")
            if (favoriteMark == null) {
                favoriteMark = TextView(this@GalleryActivity).apply {
                    tag = "favorite_mark"
                    text = "★"
                    textSize = 20f
                    setTextColor(0xFFFFD54F.toInt())
                    setShadowLayer(4f, 1f, 1f, 0xFF000000.toInt())
                    gravity = Gravity.TOP or Gravity.END
                    setPadding(0, dp(4), dp(6), 0)
                }
                frame.addView(favoriteMark, FrameLayout.LayoutParams(-1, -1))
            }
            favoriteMark.visibility = if (isFavorite(item)) View.VISIBLE else View.GONE
            frame.contentDescription = if (isFavorite(item)) "Favorit" else if (item.isVideo) "Video" else "Foto"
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

    override fun onDestroy() {
        loadGeneration++
        thumbnailExecutor.shutdownNow()
        queryExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun AbsListViewLayout() = android.widget.AbsListView.LayoutParams(-1, dp(132))
}
