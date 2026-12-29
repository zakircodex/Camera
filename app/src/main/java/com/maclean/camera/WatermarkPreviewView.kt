package com.maclean.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/** Shows how the watermark will look while the user is editing it. */
class WatermarkPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var picture: Bitmap? = null
    private var logo: Bitmap? = null
    private var data: WatermarkData? = null
    private var settings = WatermarkSettings()

    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun setPicture(newPicture: Bitmap?) {
        picture = newPicture
        invalidate()
    }

    fun show(
        newLogo: Bitmap,
        newData: WatermarkData,
        newSettings: WatermarkSettings
    ) {
        logo = newLogo
        data = newData
        settings = newSettings
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(108, 124, 135))

        picture?.let {
            // Fill the width and keep the lower part of the picture.
            val scale = max(
                width.toFloat() / it.width,
                height.toFloat() / it.height
            )
            val left = (width - it.width * scale) / 2f
            val top = height - it.height * scale
            canvas.drawBitmap(
                it,
                null,
                RectF(left, top, left + it.width * scale, height.toFloat()),
                picturePaint
            )
        }

        val currentLogo = logo ?: return
        val currentData = data ?: return

        WatermarkRenderer.draw(
            canvas = canvas,
            outputWidth = width.toFloat(),
            outputHeight = height.toFloat(),
            logo = currentLogo,
            data = currentData,
            settings = settings.copy(centerY = 1f),
            maxHeightFraction = 0.94f
        )
    }
}
