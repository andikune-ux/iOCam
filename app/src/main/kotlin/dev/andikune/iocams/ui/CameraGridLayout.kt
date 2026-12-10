package dev.andikune.iocams.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.widget.FrameLayout

import androidx.annotation.NonNull
import androidx.annotation.Nullable

class CameraGridLayout : FrameLayout {
    private val paint: Paint = Paint().apply {
        isAntiAlias = true
        strokeWidth = 1f
        style = Paint.Style.STROKE
        color = Color.argb(96, 255, 255, 255)
    }

    constructor(@NonNull context: Context) : super(context) {
        setWillNotDraw(false)
    }

    constructor(@NonNull context: Context, @Nullable attrs: AttributeSet?) : super(context, attrs) {
        setWillNotDraw(false)
    }

    constructor(
        @NonNull context: Context,
        @Nullable attrs: AttributeSet?,
        defStyleAttr: Int
    ) : super(context, attrs, defStyleAttr) {
        setWillNotDraw(false)
    }

    constructor(
        @NonNull context: Context,
        @Nullable attrs: AttributeSet?,
        defStyleAttr: Int,
        defStyleRes: Int
    ) : super(context, attrs, defStyleAttr, defStyleRes) {
        setWillNotDraw(false)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val width = width
        val height = height

        canvas.drawLine(width / 3f, 0f, width / 3f, height.toFloat(), paint)
        canvas.drawLine(width * 2f / 3f, 0f, width * 2f / 3f, height.toFloat(), paint)

        canvas.drawLine(0f, height / 3f, width.toFloat(), height / 3f, paint)
        canvas.drawLine(0f, height * 2f / 3f, width.toFloat(), height * 2f / 3f, paint)
    }
}
