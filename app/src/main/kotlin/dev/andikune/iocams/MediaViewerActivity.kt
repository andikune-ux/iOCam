package dev.andikune.iocams

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MediaViewerActivity : AppCompatActivity() {
    private lateinit var mediaUri: Uri
    private var isVideo = false
    private var mediaItems = arrayListOf<String>()
    private var currentIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val suppliedItems = intent.getStringArrayListExtra(EXTRA_ITEMS)
        val rawUri = intent.getStringExtra(EXTRA_URI)
        mediaItems = suppliedItems ?: arrayListOfNotNull(rawUri)
        if (mediaItems.isEmpty()) { finish(); return }
        currentIndex = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, mediaItems.lastIndex)
        mediaUri = Uri.parse(mediaItems[currentIndex])
        isVideo = contentResolver.getType(mediaUri)?.startsWith("video/") == true || intent.getBooleanExtra(EXTRA_VIDEO, false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF080808.toInt())
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(-1)
            gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))
        header.addView(TextView(this).apply {
            text = if (isVideo) "Video" else "Foto"
            textSize = 17f
            setTextColor(-1)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)

        val frame = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        if (isVideo) {
            val player = VideoView(this).apply {
                setVideoURI(mediaUri)
                setOnPreparedListener { it.isLooping = false; start() }
                setOnErrorListener { _, _, _ ->
                    Toast.makeText(this@MediaViewerActivity, "Video tidak dapat diputar.", Toast.LENGTH_SHORT).show()
                    true
                }
            }
            frame.addView(player, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        } else {
            frame.addView(ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageURI(mediaUri)
            }, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        val swipeDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                val start = e1 ?: return false
                val dx = e2.x - start.x
                if (kotlin.math.abs(dx) < dp(64) || kotlin.math.abs(velocityX) < 350f) return false
                val next = if (dx < 0) currentIndex + 1 else currentIndex - 1
                if (next !in mediaItems.indices) return false
                currentIndex = next
                mediaUri = Uri.parse(mediaItems[currentIndex])
                isVideo = contentResolver.getType(mediaUri)?.startsWith("video/") == true
                intent.putExtra(EXTRA_INDEX, currentIndex)
                intent.putExtra(EXTRA_VIDEO, isVideo)
                recreate()
                return true
            }
        })
        frame.setOnTouchListener { _, event -> swipeDetector.onTouchEvent(event) }

        val actions = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(16))
        }
        actions.addView(action("Bagikan") { share() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(action("Detail") { showDetails() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(action("Hapus") { confirmDelete() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(actions)
        setContentView(root)
    }

    private fun action(label: String, callback: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { callback() }
    }

    private fun share() {
        val mime = if (isVideo) "video/*" else "image/*"
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, mediaUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Bagikan media"))
    }

    private fun showDetails() {
        val columns = arrayOf(
            android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
            android.provider.MediaStore.MediaColumns.SIZE,
            android.provider.MediaStore.MediaColumns.DATE_ADDED
        )
        val message = contentResolver.query(mediaUri, columns, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.DISPLAY_NAME))
                val size = cursor.getLong(cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.SIZE))
                val date = cursor.getLong(cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.DATE_ADDED))
                "Nama: $name\nUkuran: ${android.text.format.Formatter.formatShortFileSize(this, size)}\nTanggal: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(date * 1000L))}"
            } else mediaUri.toString()
        } ?: mediaUri.toString()
        AlertDialog.Builder(this).setTitle("Detail media").setMessage(message).setPositiveButton("Tutup", null).show()
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this).setTitle("Hapus media?")
            .setMessage("File ini akan dihapus dari perangkat.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus") { _, _ ->
                try {
                    if (contentResolver.delete(mediaUri, null, null) > 0) {
                        Toast.makeText(this, "Media dihapus.", Toast.LENGTH_SHORT).show()
                        finish()
                    } else Toast.makeText(this, "Media tidak dapat dihapus.", Toast.LENGTH_SHORT).show()
                } catch (_: SecurityException) {
                    Toast.makeText(this, "Izin menghapus media ditolak.", Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_URI = "media_uri"
        const val EXTRA_VIDEO = "media_video"
        const val EXTRA_ITEMS = "media_items"
        const val EXTRA_INDEX = "media_index"
    }
}
