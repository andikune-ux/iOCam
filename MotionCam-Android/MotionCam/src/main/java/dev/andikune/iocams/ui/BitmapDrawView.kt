package dev.andikune.iocams.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class BitmapDrawView : View {
    private var bitmap: Bitmap? = null
    private var sizeRect: RectF? = null
    private var transform: Matrix? = null

    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val currentBitmap = bitmap
        val currentTransform = transform
        if (currentBitmap != null && currentTransform != null) {
            canvas.drawBitmap(currentBitmap, currentTransform, null)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)

        val rect = sizeRect
        if (rect == null) {
            sizeRect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        } else {
            rect.set(0f, 0f, w.toFloat(), h.toFloat())
        }

        updateDrawRect()
    }

    fun setBitmap(bitmap: Bitmap?) {
        this.bitmap = bitmap
        updateDrawRect()
        invalidate()
    }

    private fun updateDrawRect() {
        val rect = sizeRect ?: return
        val currentBitmap = bitmap ?: return
        val matrix = transform ?: Matrix().also { transform = it }

        matrix.reset()
        matrix.setPolyToPoly(
            floatArrayOf(
                0f, 0f,
                currentBitmap.width.toFloat(), 0f,
                0f, currentBitmap.height.toFloat(),
                currentBitmap.width.toFloat(), currentBitmap.height.toFloat()
            ),
            0,
            floatArrayOf(
                rect.width(), 0f,
                rect.width(), rect.height(),
                0f, 0f,
                0f, rect.height()
            ),
            0,
            4
        )
    }
}
