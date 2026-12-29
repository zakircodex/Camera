package com.maclean.camera

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Gives the camera picture its full 3:4 shape. Tall phones get a bar with the
 * top buttons above the picture; on short phones the buttons lie on it.
 */
class CameraScreenLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val density = resources.displayMetrics.density
    private val topBar = (72 * density).toInt()
    private val controls = (134 * density).toInt()
    private val smallestControls = (130 * density).toInt()

    private var frameLeft = 0
    private var frameTop = 0
    private var frameWidth = 0
    private var frameHeight = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)

        val width = max(0, measuredWidth - paddingLeft - paddingRight)
        val height = max(0, measuredHeight - paddingTop - paddingBottom)

        frameHeight = min(
            (width / CaptureAreaConfig.RATIO).roundToInt(),
            max(0, height - smallestControls)
        )
        frameWidth = min(
            width, (frameHeight * CaptureAreaConfig.RATIO).roundToInt()
        )

        val free = height - frameHeight
        val spare = free - topBar - controls
        frameTop = paddingTop +
            if (spare >= 0) topBar + spare / 3 else max(0, free - controls)
        frameLeft = paddingLeft + (width - frameWidth) / 2

        measureExactly(findViewById(R.id.captureFrame), frameWidth, frameHeight)
        measureExactly(
            findViewById(R.id.controlArea),
            width,
            max(0, paddingTop + height - frameTop - frameHeight)
        )
    }

    override fun onLayout(
        changed: Boolean, left: Int, top: Int, right: Int, bottom: Int
    ) {
        super.onLayout(changed, left, top, right, bottom)

        findViewById<View>(R.id.captureFrame).layout(
            frameLeft, frameTop,
            frameLeft + frameWidth, frameTop + frameHeight
        )

        val area = findViewById<View>(R.id.controlArea)
        area.layout(
            paddingLeft, frameTop + frameHeight,
            paddingLeft + area.measuredWidth,
            frameTop + frameHeight + area.measuredHeight
        )
    }

    private fun measureExactly(view: View, width: Int, height: Int) =
        view.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
}
