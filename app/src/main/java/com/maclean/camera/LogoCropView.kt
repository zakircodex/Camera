package com.maclean.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Move and pinch the logo under a fixed frame; the frame is what is kept. */
class LogoCropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var bitmap: Bitmap? = null
    private var ratio = 1f
    private val frame = RectF()

    private var scale = 1f
    private var centerX = 0f
    private var centerY = 0f

    private val density = resources.displayMetrics.density

    private val bitmapPaint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadePaint = Paint().apply { color = Color.argb(178, 8, 16, 23) }
    private val whitePaint = Paint().apply { color = Color.WHITE }
    private val checkPaint = Paint().apply { color = Color.rgb(222, 228, 233) }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = Color.WHITE
    }

    private val pinch = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val old = scale
                scale = (scale * detector.scaleFactor)
                    .coerceIn(fitScale(), fillScale() * 8f)
                val change = scale / old
                centerX = detector.focusX + (centerX - detector.focusX) * change
                centerY = detector.focusY + (centerY - detector.focusY) * change
                keepInside()
                invalidate()
                return true
            }
        }
    )

    private val drag = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent) = true

            override fun onScroll(
                first: MotionEvent?,
                current: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                centerX -= distanceX
                centerY -= distanceY
                keepInside()
                invalidate()
                return true
            }
        }
    )

    fun setBitmap(newBitmap: Bitmap) {
        bitmap = newBitmap
        fitWhole()
    }

    /** Width divided by height of the finished logo. */
    fun setRatio(newRatio: Float) {
        ratio = newRatio
        updateFrame()
        fitWhole()
    }

    /** The whole logo is visible; empty space stays transparent. */
    fun fitWhole() {
        scale = fitScale()
        centre()
    }

    /** The logo covers the frame completely. */
    fun fillFrame() {
        scale = fillScale()
        centre()
    }

    fun rotate() {
        val source = bitmap ?: return
        bitmap = Bitmap.createBitmap(
            source, 0, 0, source.width, source.height,
            Matrix().apply { setRotate(90f) }, true
        )
        fitWhole()
    }

    fun crop(): Bitmap? {
        val source = bitmap ?: return null
        if (frame.isEmpty) return null

        val outputWidth = if (ratio >= 1f) OUTPUT_SIZE else
            (OUTPUT_SIZE * ratio).roundToInt()
        val outputHeight = if (ratio >= 1f)
            (OUTPUT_SIZE / ratio).roundToInt() else OUTPUT_SIZE

        val result = Bitmap.createBitmap(
            outputWidth, outputHeight, Bitmap.Config.ARGB_8888
        )
        val factor = outputWidth / frame.width()
        val target = imageRect(source)

        Canvas(result).drawBitmap(
            source,
            null,
            RectF(
                (target.left - frame.left) * factor,
                (target.top - frame.top) * factor,
                (target.right - frame.left) * factor,
                (target.bottom - frame.top) * factor
            ),
            bitmapPaint
        )
        return result
    }

    private fun centre() {
        centerX = frame.centerX()
        centerY = frame.centerY()
        invalidate()
    }

    private fun fitScale(): Float {
        val source = bitmap ?: return 1f
        if (frame.isEmpty) return 1f
        return min(frame.width() / source.width, frame.height() / source.height)
    }

    private fun fillScale(): Float {
        val source = bitmap ?: return 1f
        if (frame.isEmpty) return 1f
        return max(frame.width() / source.width, frame.height() / source.height)
    }

    private fun imageRect(source: Bitmap): RectF {
        val halfWidth = source.width * scale / 2f
        val halfHeight = source.height * scale / 2f
        return RectF(
            centerX - halfWidth, centerY - halfHeight,
            centerX + halfWidth, centerY + halfHeight
        )
    }

    private fun keepInside() {
        val source = bitmap ?: return
        centerX = keep(centerX, source.width * scale, frame.left, frame.right)
        centerY = keep(centerY, source.height * scale, frame.top, frame.bottom)
    }

    /** Smaller than the frame: stay in it. Larger: leave no gap at the edges. */
    private fun keep(center: Float, size: Float, start: Float, end: Float): Float {
        val a = start + size / 2f
        val b = end - size / 2f
        return center.coerceIn(min(a, b), max(a, b))
    }

    private fun updateFrame() {
        if (width == 0 || height == 0) return

        val room = 28f * density
        var frameWidth = width - room * 2f
        var frameHeight = frameWidth / ratio
        val highest = height - room * 2f

        if (frameHeight > highest) {
            frameHeight = highest
            frameWidth = frameHeight * ratio
        }

        frame.set(
            (width - frameWidth) / 2f,
            (height - frameHeight) / 2f,
            (width + frameWidth) / 2f,
            (height + frameHeight) / 2f
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateFrame()
        fitWhole()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        pinch.onTouchEvent(event)
        if (!pinch.isInProgress) drag.onTouchEvent(event)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val source = bitmap ?: return

        // A checkerboard shows which parts are transparent.
        canvas.drawRect(frame, whitePaint)
        val cell = 12f * density
        canvas.save()
        canvas.clipRect(frame)
        var row = 0
        var y = frame.top
        while (y < frame.bottom) {
            var x = frame.left + if (row % 2 == 0) 0f else cell
            while (x < frame.right) {
                canvas.drawRect(x, y, x + cell, y + cell, checkPaint)
                x += cell * 2f
            }
            y += cell
            row++
        }
        canvas.restore()

        canvas.drawBitmap(source, null, imageRect(source), bitmapPaint)

        canvas.drawRect(0f, 0f, width.toFloat(), frame.top, shadePaint)
        canvas.drawRect(
            0f, frame.bottom, width.toFloat(), height.toFloat(), shadePaint
        )
        canvas.drawRect(0f, frame.top, frame.left, frame.bottom, shadePaint)
        canvas.drawRect(
            frame.right, frame.top, width.toFloat(), frame.bottom, shadePaint
        )
        canvas.drawRect(frame, framePaint)
    }

    private companion object {
        const val OUTPUT_SIZE = 640
    }
}
