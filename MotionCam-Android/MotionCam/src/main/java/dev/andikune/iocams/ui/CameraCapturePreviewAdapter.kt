package dev.andikune.iocams.ui

import android.content.Context
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.github.chrisbanes.photoview.PhotoView
import dev.andikune.iocams.R
import java.io.File

class CameraCapturePreviewAdapter(context: Context) :
    RecyclerView.Adapter<CameraCapturePreviewAdapter.ViewHolder>() {

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val bitmapView: PhotoView

        init {
            val container = itemView.findViewById<ViewGroup>(R.id.container)
            bitmapView = PhotoView(container.context)

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )

            bitmapView.layoutParams = params
            bitmapView.setScaleLevels(1f, 2f, 4f)
            container.addView(bitmapView)
        }

        fun imageView(): PhotoView = bitmapView
    }

    private class Item(val preview: File) {
        var output: Uri? = null
    }

    private val appContext = context
    private val inflater = LayoutInflater.from(context)
    private val items = ArrayList<Item>()

    init {
        setHasStableIds(true)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = inflater.inflate(R.layout.preview, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        var glideBuilder: RequestBuilder<Drawable>? = null

        item.output?.let {
            glideBuilder = Glide.with(appContext).load(it)
        } ?: item.preview.let {
            glideBuilder = Glide.with(appContext).load(it)
        }

        glideBuilder
            ?.diskCacheStrategy(DiskCacheStrategy.NONE)
            ?.into(holder.imageView())
    }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].preview.hashCode().toLong()

    fun add(previewPath: File) {
        items.add(0, Item(previewPath))
        notifyItemInserted(0)
    }

    fun complete(internalPath: File, output: Uri) {
        val position = items.indexOfFirst {
            it.preview.name.endsWith(internalPath.name)
        }

        if (position >= 0) {
            items[position].output = output
            notifyItemChanged(position)
        }
    }

    fun getUri(position: Int): Uri? {
        if (position < 0 || position >= items.size) return null
        return items[position].output
    }

    fun isProcessing(position: Int): Boolean {
        if (position < 0 || position >= items.size) return false
        return items[position].output == null
    }

    fun getOutput(position: Int): Uri? {
        if (position < 0 || position >= items.size) return null
        return items[position].output
    }
}
