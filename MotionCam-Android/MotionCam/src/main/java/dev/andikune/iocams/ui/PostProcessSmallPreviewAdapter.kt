package dev.andikune.iocams.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import dev.andikune.iocams.R
import dev.andikune.iocams.camera.AsyncNativeCameraOps
import dev.andikune.iocams.camera.NativeCameraBuffer
import dev.andikune.iocams.camera.PostProcessSettings
import java.util.Locale

class PostProcessSmallPreviewAdapter(
    context: Context,
    private val asyncNativeCameraOps: AsyncNativeCameraOps,
    private val postProcessSettings: PostProcessSettings,
    buffers: List<NativeCameraBuffer>
) : RecyclerView.Adapter<PostProcessSmallPreviewAdapter.ViewHolder>(),
    AsyncNativeCameraOps.PreviewListener {

    companion object {
        private const val PREVIEW_HEIGHT_DP = 80
    }

    interface OnSelectionChangedListner {
        fun onSelectionChanged(index: Int, buffer: NativeCameraBuffer, itemPreview: Bitmap?)
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val frame: ViewGroup = itemView.findViewById(R.id.previewFrame)
        val imageView: ImageView = itemView.findViewById(R.id.preview)
        val relativeTimeText: TextView = itemView.findViewById(R.id.relativeTimeText)
    }

    private class Item(val buffer: NativeCameraBuffer) {
        var preview: Bitmap? = null

        override fun equals(other: Any?): Boolean =
            other is Item && other.buffer.timestamp == buffer.timestamp

        override fun hashCode(): Int = buffer.timestamp.hashCode()
    }

    private val inflater: LayoutInflater = LayoutInflater.from(context)
    private val items = buffers.mapTo(ArrayList()) { Item(it) }
    private var selectedIndex = 0
    private var selectionListener: OnSelectionChangedListner? = null

    init {
        setHasStableIds(true)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = inflater.inflate(R.layout.preview_list_item, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, index: Int) {
        val item = items[index]
        if (item.preview == null) {
            asyncNativeCameraOps.generatePreview(
                item.buffer,
                postProcessSettings,
                AsyncNativeCameraOps.PreviewSize.SMALL,
                null,
                this,
                false
            )
            holder.imageView.setImageBitmap(null)
        } else {
            holder.imageView.setImageBitmap(item.preview)
        }

        val previewSize: Size =
            asyncNativeCameraOps.getPreviewSize(AsyncNativeCameraOps.PreviewSize.SMALL, item.buffer)
        val height = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            PREVIEW_HEIGHT_DP.toFloat(),
            android.content.res.Resources.getSystem().displayMetrics
        ).toInt()
        val width = (height * previewSize.width / previewSize.height.toFloat()).toInt()
        holder.imageView.layoutParams = LinearLayout.LayoutParams(width, height)

        holder.frame.setBackgroundResourceIfSelected(index == selectedIndex)

        val timestampDiffNs = item.buffer.timestamp - items[0].buffer.timestamp
        val timestampDiffSeconds = timestampDiffNs / 1_000_000_000.0
        holder.relativeTimeText.text =
            String.format(Locale.getDefault(), "%.2f s", timestampDiffSeconds)

        holder.imageView.setOnClickListener {
            setSelectedItem(index)
            selectionListener?.onSelectionChanged(
                selectedIndex,
                items[selectedIndex].buffer,
                items[selectedIndex].preview
            )
        }
    }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].buffer.timestamp

    fun setSelectedItem(index: Int) {
        if (index !in items.indices || index == selectedIndex) return
        notifyItemChanged(selectedIndex)
        selectedIndex = index
        notifyItemChanged(selectedIndex)
    }

    fun setSelectionListener(listener: OnSelectionChangedListner?) {
        selectionListener = listener
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        recyclerView.itemAnimator = null
    }

    override fun onPreviewAvailable(buffer: NativeCameraBuffer, image: Bitmap) {
        val index = items.indexOfFirst { it.buffer == buffer }
        if (index >= 0) {
            items[index].preview = image
            notifyItemChanged(index)
        }
    }

    private fun ViewGroup.setBackgroundResourceIfSelected(selected: Boolean) {
        if (selected) {
            setBackgroundResource(R.drawable.preview_image_border)
        } else {
            background = null
        }
    }
}
