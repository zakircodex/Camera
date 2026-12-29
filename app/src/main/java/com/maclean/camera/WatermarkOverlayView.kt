package com.maclean.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

class WatermarkOverlayView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(
    context,
    attrs
) {

    var onSettingsChanged:
        ((WatermarkSettings) -> Unit)? =
        null

    private val logo: Bitmap =
        BitmapFactory.decodeResource(
            resources,
            R.drawable.company_logo
        )

    private var watermarkData =
        WatermarkData(
            userName = "",
            workArea = "",
            area = "",
            city = "",
            state = "",
            country = "",
            capturedAtMillis =
                System.currentTimeMillis()
        )

    /**
     * Position is stored relative to the full preview.
     * This preserves the position already selected by the user.
     */
    private var watermarkSettings =
        WatermarkSettings()

    private var lastPanelRect =
        RectF()

    private var dragging =
        false

    private var lastTouchX =
        0f

    private var lastTouchY =
        0f

    private val scaleDetector =
        ScaleGestureDetector(
            context,
            object :
                ScaleGestureDetector
                    .SimpleOnScaleGestureListener() {

                override fun onScaleBegin(
                    detector:
                        ScaleGestureDetector
                ): Boolean {
                    return dragging
                }

                override fun onScale(
                    detector:
                        ScaleGestureDetector
                ): Boolean {
                    if (!dragging) {
                        return false
                    }

                    val newScale =
                        (
                            watermarkSettings.scale *
                                detector.scaleFactor
                        ).coerceIn(
                            WatermarkSettings.MIN_SCALE,
                            WatermarkSettings.MAX_SCALE
                        )

                    watermarkSettings =
                        watermarkSettings.copy(
                            scale = newScale
                        )

                    invalidate()
                    notifySettingsChanged()

                    return true
                }
            }
        )

    init {
        isClickable = true
        isFocusable = true

        importantForAccessibility =
            IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setWatermarkData(
        data: WatermarkData
    ) {
        watermarkData = data
        invalidate()
    }

    fun setWatermarkSettings(
        settings: WatermarkSettings
    ) {
        watermarkSettings = settings
        invalidate()
    }

    fun getWatermarkSettings():
        WatermarkSettings {
        return watermarkSettings
    }

    override fun onDraw(
        canvas: Canvas
    ) {
        super.onDraw(canvas)

        val captureHeight =
            CaptureAreaConfig
                .captureHeight(
                    height.toFloat()
                )

        lastPanelRect =
            WatermarkRenderer.draw(
                canvas = canvas,
                outputWidth =
                    width.toFloat(),
                outputHeight =
                    captureHeight,
                logo = logo,
                data = watermarkData,
                settings =
                    CaptureAreaConfig
                        .toCaptureAreaSettings(
                            watermarkSettings
                        ),
                backgroundBitmap = null
            )
    }

    override fun onTouchEvent(
        event: MotionEvent
    ): Boolean {
        scaleDetector.onTouchEvent(
            event
        )

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hitRect =
                    RectF(
                        lastPanelRect
                    ).apply {
                        inset(
                            -18f,
                            -18f
                        )
                    }

                if (
                    !hitRect.contains(
                        event.x,
                        event.y
                    )
                ) {
                    return false
                }

                dragging = true
                lastTouchX = event.x
                lastTouchY = event.y

                parent
                    ?.requestDisallowInterceptTouchEvent(
                        true
                    )

                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    return false
                }

                if (
                    !scaleDetector.isInProgress &&
                    event.pointerCount == 1
                ) {
                    val requestedDeltaX =
                        event.x -
                            lastTouchX

                    val requestedDeltaY =
                        event.y -
                            lastTouchY

                    val captureHeight =
                        CaptureAreaConfig
                            .captureHeight(
                                height.toFloat()
                            )

                    /**
                     * Clamp the actual movement using the rendered
                     * watermark rectangle. This guarantees that the
                     * watermark cannot cross into the non-capture area.
                     */
                    val appliedDeltaX =
                        clampMovement(
                            requestedDelta =
                                requestedDeltaX,
                            currentStart =
                                lastPanelRect.left,
                            currentEnd =
                                lastPanelRect.right,
                            allowedEnd =
                                width.toFloat()
                        )

                    val appliedDeltaY =
                        clampMovement(
                            requestedDelta =
                                requestedDeltaY,
                            currentStart =
                                lastPanelRect.top,
                            currentEnd =
                                lastPanelRect.bottom,
                            allowedEnd =
                                captureHeight
                        )

                    val newCenterX =
                        (
                            watermarkSettings.centerX +
                                appliedDeltaX /
                                width.coerceAtLeast(1)
                        ).coerceIn(
                            0f,
                            1f
                        )

                    val newCenterY =
                        (
                            watermarkSettings.centerY +
                                appliedDeltaY /
                                height.coerceAtLeast(1)
                        ).coerceIn(
                            0f,
                            CaptureAreaConfig
                                .BOTTOM_FRACTION
                        )

                    watermarkSettings =
                        watermarkSettings.copy(
                            centerX = newCenterX,
                            centerY = newCenterY
                        )

                    lastTouchX =
                        event.x

                    lastTouchY =
                        event.y

                    lastPanelRect.offset(
                        appliedDeltaX,
                        appliedDeltaY
                    )

                    invalidate()
                    notifySettingsChanged()
                }

                return true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                if (!dragging) {
                    return false
                }

                dragging = false

                parent
                    ?.requestDisallowInterceptTouchEvent(
                        false
                    )

                notifySettingsChanged()
                performClick()

                return true
            }
        }

        return dragging
    }

    override fun performClick():
        Boolean {
        super.performClick()
        return true
    }

    private fun clampMovement(
        requestedDelta: Float,
        currentStart: Float,
        currentEnd: Float,
        allowedEnd: Float
    ): Float {
        val minimumDelta =
            -currentStart

        val maximumDelta =
            allowedEnd -
                currentEnd

        return if (
            minimumDelta <=
            maximumDelta
        ) {
            requestedDelta.coerceIn(
                minimumDelta,
                maximumDelta
            )
        } else {
            0f
        }
    }

    override fun onDetachedFromWindow() {
        onSettingsChanged =
            null

        if (!logo.isRecycled) {
            logo.recycle()
        }

        super.onDetachedFromWindow()
    }

    private fun notifySettingsChanged() {
        onSettingsChanged?.invoke(
            watermarkSettings
        )
    }
}
