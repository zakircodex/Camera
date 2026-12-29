package com.maclean.camera

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Drawn over the live picture: a frame where the user tapped, which turns
 * green when the camera is in focus, and a brightness scale beside it.
 */
class FocusBrightnessView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val ringSize = 72f * density
    private val trackHeight = 170f * density

    private var pointX = 0f
    private var pointY = 0f
    private var ringVisible = false
    private var ringScale = 1f
    private var focused = false

    /** -1 is darkest, 0 is normal, 1 is brightest. */
    private var level = 0f
    private var scaleVisible = false

    private var zoomIn: ValueAnimator? = null

    private val shadow = Color.argb(150, 0, 0, 0)

    private val ringPaint = stroke(2.5f, Color.WHITE)
    private val trackPaint = stroke(3f, Color.argb(190, 255, 255, 255))
    private val levelPaint = stroke(4f, YELLOW)
    private val sunPaint = stroke(2f, YELLOW)
    private val sunFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = YELLOW }
    private val labelFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 16, 32, 46)
    }
    private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 15f * resources.displayMetrics.density
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fontFeatureSettings = "tnum"
    }

    private val hide = Runnable {
        animate().alpha(0f).setDuration(250L).withEndAction {
            visibility = GONE
            ringVisible = false
        }.start()
    }

    init {
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** The user tapped here and the camera starts to focus. */
    fun showFocusing(x: Float, y: Float, brightness: Float, canAdjust: Boolean) {
        pointX = x
        pointY = y
        ringVisible = true
        focused = false
        level = brightness
        scaleVisible = canAdjust

        zoomIn?.cancel()
        zoomIn = ValueAnimator.ofFloat(1.35f, 1f).apply {
            duration = 200L
            addUpdateListener {
                ringScale = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        keepVisible()
    }

    fun showFocused() {
        if (!ringVisible) return
        focused = true
        keepVisible()
    }

    /** [x] and [y] are used when no focus frame is on the screen yet. */
    fun showBrightness(x: Float, y: Float, brightness: Float) {
        if (visibility != VISIBLE || !scaleVisible) {
            pointX = x
            pointY = y
        }
        level = brightness
        scaleVisible = true
        keepVisible()
    }

    fun hideNow() {
        removeCallbacks(hide)
        animate().cancel()
        zoomIn?.cancel()
        ringVisible = false
        visibility = GONE
    }

    private fun keepVisible() {
        removeCallbacks(hide)
        animate().cancel()
        alpha = 1f
        visibility = VISIBLE
        invalidate()
        postDelayed(hide, VISIBLE_MILLIS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hide)
        zoomIn?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (ringVisible) drawRing(canvas)
        if (scaleVisible) drawScale(canvas)
    }

    private fun drawRing(canvas: Canvas) {
        val half = ringSize / 2f * ringScale
        val radius = 10f * density
        ringPaint.color = if (focused) GREEN else Color.WHITE

        canvas.drawRoundRect(
            RectF(pointX - half, pointY - half, pointX + half, pointY + half),
            radius, radius, ringPaint
        )

        if (focused) {
            // A tick as well: green alone is hard to see for some people.
            val size = 9f * density
            canvas.drawLine(
                pointX - size, pointY, pointX - size * 0.25f,
                pointY + size * 0.7f, ringPaint
            )
            canvas.drawLine(
                pointX - size * 0.25f, pointY + size * 0.7f,
                pointX + size, pointY - size * 0.7f, ringPaint
            )
        }
    }

    private fun drawScale(canvas: Canvas) {
        val percent = (level * 100f).roundToInt()
        val label = when {
            percent > 0 -> "+$percent%"
            percent < 0 -> "−${abs(percent)}%"
            else -> "0%"
        }

        val distance = ringSize / 2f + 30f * density
        val labelWidth = labelText.measureText("+100%") + 20f * density
        val labelGap = 22f * density
        val toRight =
            pointX + distance + labelGap + labelWidth + 8f * density <= width
        val direction = if (toRight) 1f else -1f
        val x = (pointX + distance * direction)
            .coerceIn(24f * density, max(24f * density, width - 24f * density))

        val half = min(trackHeight, height * 0.8f) / 2f
        val edge = half + 18f * density
        val middle = pointY.coerceIn(min(edge, height / 2f), max(height - edge, height / 2f))
        val handle = middle - level * half
        val gap = 17f * density

        // The line stops around the sun, so the sun stays readable.
        line(canvas, x, middle - half, handle - gap)
        line(canvas, x, handle + gap, middle + half)
        canvas.drawLine(
            x - 7f * density, middle, x + 7f * density, middle, trackPaint
        )

        if (handle + gap < middle) {
            canvas.drawLine(x, handle + gap, x, middle, levelPaint)
        } else if (handle - gap > middle) {
            canvas.drawLine(x, middle, x, handle - gap, levelPaint)
        }

        drawSun(canvas, x, handle)

        val textWidth = labelText.measureText(label)
        val boxWidth = textWidth + 20f * density
        val left = if (toRight) x + labelGap else x - labelGap - boxWidth
        val box = RectF(
            left, handle - 15f * density, left + boxWidth, handle + 15f * density
        )
        canvas.drawRoundRect(box, 6f * density, 6f * density, labelFill)
        canvas.drawText(
            label,
            box.left + 10f * density,
            handle - (labelText.ascent() + labelText.descent()) / 2f,
            labelText
        )
    }

    private fun line(canvas: Canvas, x: Float, from: Float, to: Float) {
        if (to > from) canvas.drawLine(x, from, x, to, trackPaint)
    }

    private fun drawSun(canvas: Canvas, x: Float, y: Float) {
        canvas.drawCircle(x, y, 5f * density, sunFill)
        for (index in 0 until 8) {
            val angle = Math.PI * index / 4
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            canvas.drawLine(
                x + dx * 8f * density, y + dy * 8f * density,
                x + dx * 11.5f * density, y + dy * 11.5f * density, sunPaint
            )
        }
    }

    private fun stroke(width: Float, lineColor: Int) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = width * density
            strokeCap = Paint.Cap.ROUND
            color = lineColor
            setShadowLayer(2f * density, 0f, 0f, shadow)
        }

    private companion object {
        const val VISIBLE_MILLIS = 3000L
        val GREEN = Color.rgb(46, 230, 120)
        val YELLOW = Color.rgb(255, 208, 64)
    }
}
