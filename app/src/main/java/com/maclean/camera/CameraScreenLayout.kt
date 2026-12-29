package com.maclean.camera

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The camera picture on top, as large as possible, and the buttons below. */
class CameraScreenLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val controls =
        (136 * resources.displayMetrics.density).toInt()

    private var frameLeft = 0
    private var frameWidth = 0
    private var frameHeight = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)

        val width = max(0, measuredWidth - paddingLeft - paddingRight)
        val height = max(0, measuredHeight - paddingTop - paddingBottom)

        frameHeight = min(
            max(0, height - controls),
            (width / CaptureAreaConfig.TALLEST_RATIO).roundToInt()
        )
        frameWidth = min(
            width, (frameHeight * CaptureAreaConfig.WIDEST_RATIO).roundToInt()
        )
        frameLeft = paddingLeft + (width - frameWidth) / 2

        measureExactly(findViewById(R.id.captureFrame), frameWidth, frameHeight)
        measureExactly(
            findViewById(R.id.controlArea), width, height - frameHeight
        )
    }

    override fun onLayout(
        changed: Boolean, left: Int, top: Int, right: Int, bottom: Int
    ) {
        super.onLayout(changed, left, top, right, bottom)

        findViewById<View>(R.id.captureFrame).layout(
            frameLeft, paddingTop,
            frameLeft + frameWidth, paddingTop + frameHeight
        )

        val area = findViewById<View>(R.id.controlArea)
        area.layout(
            paddingLeft, paddingTop + frameHeight,
            paddingLeft + area.measuredWidth,
            paddingTop + frameHeight + area.measuredHeight
        )
    }

    private fun measureExactly(view: View, width: Int, height: Int) =
        view.measure(
            MeasureSpec.makeMeasureSpec(max(0, width), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(max(0, height), MeasureSpec.EXACTLY)
        )
}
