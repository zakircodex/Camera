package com.maclean.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

class CaptureBoundaryOverlayView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val excludedAreaPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            // UI-only solid white control area.
            color = Color.WHITE
        }

    private val boundaryLinePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(210, 216, 224)
            strokeWidth =
                2.5f * resources.displayMetrics.density
        }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility =
            IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val boundaryY =
            CaptureAreaConfig.captureHeight(
                height.toFloat()
            )

        canvas.drawRect(
            0f,
            boundaryY,
            width.toFloat(),
            height.toFloat(),
            excludedAreaPaint
        )

        canvas.drawLine(
            0f,
            boundaryY,
            width.toFloat(),
            boundaryY,
            boundaryLinePaint
        )
    }
}
