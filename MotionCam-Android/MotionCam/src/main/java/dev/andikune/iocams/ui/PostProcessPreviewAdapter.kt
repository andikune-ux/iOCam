package dev.andikune.iocams.ui

import android.content.Context
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.github.chrisbanes.photoview.PhotoView
import dev.andikune.iocams.R
import dev.andikune.iocams.camera.AsyncNativeCameraOps
import dev.andikune.iocams.camera.NativeCameraBuffer
import dev.andikune.iocams.camera.PostProcessSettings

class PostProcessPreviewAdapter(
    context: Context,
    private val asyncNativeCameraOps: AsyncNativeCameraOps,
    buffers: List<NativeCameraBuffer>
) : RecyclerView.Adapter<PostProcessPreviewAdapter.ViewHolder>(),
    AsyncNativeCameraOps.PreviewListener {

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val bitmapView: PhotoView

        init {
            val container: ViewGroup = itemView.findViewById(R.id.container)
            bitmapView = PhotoView(container.context)

            bitmapView.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            bitmapView.setScaleLevels(1f, 2f, 4f)
            bitmapView.setOnScaleChangeListener { _, _, _ ->
                bitmapView.setAllowParentInterceptOnEdge(
                    bitmapView.scale <= 1.01f && bitmapView.scale >= 0.99f
                )
            }
            container.addView(bitmapView)
        }

        fun updateBitmap(item: Item?) {
            if (item != null) bitmapView.setImageBitmap(item.preview)
        }

        fun getBitmapView(): PhotoView = bitmapView
    }

    private class Item(val buffer: NativeCameraBuffer) {
        var preview: Bitmap? = null

        override fun equals(other: Any?): Boolean =
            other is Item && other.buffer.timestamp == buffer.timestamp

        override fun hashCode(): Int = buffer.timestamp.hashCode()

        fun setPreview(bitmap: Bitmap?) {
            preview = bitmap
        }
    }

    private val inflater: LayoutInflater = LayoutInflater.from(context)
    private val items: MutableList<Item> = buffers.mapTo(ArrayList()) { Item(it) }

    init {
        setHasStableIds(true)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = inflater.inflate(R.layout.preview, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.updateBitmap(item)
        holder.getBitmapView().tag = item.buffer.timestamp
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        recyclerView.itemAnimator = null
    }

    fun updatePreview(index: Int, bitmap: Bitmap?) {
        if (index !in items.indices) return
        items[index].preview = bitmap
    }

    fun updatePreview(
        index: Int,
        settings: PostProcessSettings,
        previewSize: AsyncNativeCameraOps.PreviewSize
    ) {
        if (index !in items.indices) return
        val item = items[index]
        asyncNativeCameraOps.generatePreview(
            item.buffer,
            settings,
            previewSize,
            item.preview,
            this,
            true
        )
    }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].buffer.timestamp

    override fun onPreviewAvailable(buffer: NativeCameraBuffer, image: Bitmap) {
        val index = items.indexOfFirst { it.buffer.timestamp == buffer.timestamp }
        if (index < 0) return

        items[index].setPreview(image)
        notifyItemChanged(index)
    }

    fun getBuffer(index: Int): NativeCameraBuffer? =
        items.getOrNull(index)?.buffer
}
