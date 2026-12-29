package com.maclean.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.os.Handler
import androidx.camera.core.CameraEffect
import androidx.camera.effects.Frame
import androidx.camera.effects.OverlayEffect

class VideoWatermarkEffect(
    context: Context,
    handler: Handler,
    private val dataProvider:
        () -> WatermarkData,
    private val settingsProvider:
        () -> WatermarkSettings,
    private val onError:
        (Throwable) -> Unit
) : AutoCloseable {

    val effect =
        OverlayEffect(
            CameraEffect.VIDEO_CAPTURE,
            0,
            handler
        ) { throwable ->
            onError(throwable)
        }

    private val logo: Bitmap =
        BitmapFactory.decodeResource(
            context.resources,
            R.drawable.company_logo
        ) ?: error(
            "company_logo.png was not found."
        )

    @Volatile
    private var dataSnapshot =
        dataProvider()

    @Volatile
    private var settingsSnapshot =
        settingsProvider()

    init {
        effect.setOnDrawListener {
                frame ->
            drawFrame(frame)
        }
    }

    /**
     * Reads SharedPreferences/location only when mode or recording starts,
     * rather than on every video frame.
     */
    fun refreshSnapshot() {
        dataSnapshot =
            dataProvider()

        settingsSnapshot =
            settingsProvider()
    }

    private fun drawFrame(
        frame: Frame
    ): Boolean {
        return try {
            val canvas =
                frame.overlayCanvas

            canvas.drawColor(
                Color.TRANSPARENT,
                PorterDuff.Mode.CLEAR
            )

            val crop =
                frame.cropRect

            val rotation =
                frame.rotationDegrees

            val outputWidth =
                if (
                    rotation == 90 ||
                    rotation == 270
                ) {
                    crop.height()
                        .toFloat()
                } else {
                    crop.width()
                        .toFloat()
                }

            val fullOutputHeight =
                if (
                    rotation == 90 ||
                    rotation == 270
                ) {
                    crop.width()
                        .toFloat()
                } else {
                    crop.height()
                        .toFloat()
                }

            val transform =
                createFinalToBufferMatrix(
                    frame = frame,
                    outputWidth =
                        outputWidth,
                    outputHeight =
                        fullOutputHeight
                )

            val saveCount =
                canvas.save()

            try {
                canvas.concat(
                    transform
                )

                WatermarkRenderer.draw(
                    canvas = canvas,
                    outputWidth =
                        outputWidth,
                    /**
                     * frame.cropRect already contains the top-aligned
                     * CameraX ViewPort crop. Use the complete cropped
                     * frame height here; applying 80% again would
                     * double-crop the watermark coordinate space.
                     */
                    outputHeight =
                        fullOutputHeight,
                    logo = logo,
                    data =
                        dataSnapshot.copy(
                            capturedAtMillis =
                                System.currentTimeMillis()
                        ),
                    settings =
                        CaptureAreaConfig
                            .toCaptureAreaSettings(
                                settingsSnapshot
                            ),
                    backgroundBitmap =
                        null
                )

            } finally {
                canvas.restoreToCount(
                    saveCount
                )
            }

            true

        } catch (
            error: Throwable
        ) {
            onError(error)
            false
        }
    }

    private fun createFinalToBufferMatrix(
        frame: Frame,
        outputWidth: Float,
        outputHeight: Float
    ): Matrix {
        val crop =
            frame.cropRect

        val source =
            floatArrayOf(
                0f,
                0f,
                outputWidth,
                0f,
                0f,
                outputHeight,
                outputWidth,
                outputHeight
            )

        val destination =
            FloatArray(8)

        fun mapPoint(
            desiredX: Float,
            desiredY: Float
        ): Pair<Float, Float> {
            val preMirrorX =
                if (
                    frame.isMirroring
                ) {
                    outputWidth -
                        desiredX
                } else {
                    desiredX
                }

            val local =
                when (
                    frame.rotationDegrees
                ) {
                    90 ->
                        Pair(
                            desiredY,
                            crop.height()
                                .toFloat() -
                                preMirrorX
                        )

                    180 ->
                        Pair(
                            crop.width()
                                .toFloat() -
                                preMirrorX,
                            crop.height()
                                .toFloat() -
                                desiredY
                        )

                    270 ->
                        Pair(
                            crop.width()
                                .toFloat() -
                                desiredY,
                            preMirrorX
                        )

                    else ->
                        Pair(
                            preMirrorX,
                            desiredY
                        )
                }

            return Pair(
                local.first +
                    crop.left,
                local.second +
                    crop.top
            )
        }

        val points =
            arrayOf(
                mapPoint(
                    0f,
                    0f
                ),
                mapPoint(
                    outputWidth,
                    0f
                ),
                mapPoint(
                    0f,
                    outputHeight
                ),
                mapPoint(
                    outputWidth,
                    outputHeight
                )
            )

        points.forEachIndexed {
                index,
                point ->

            destination[
                index * 2
            ] = point.first

            destination[
                index * 2 + 1
            ] = point.second
        }

        return Matrix().apply {
            setPolyToPoly(
                source,
                0,
                destination,
                0,
                4
            )
        }
    }

    override fun close() {
        effect.clearOnDrawListener()
        effect.close()

        if (!logo.isRecycled) {
            logo.recycle()
        }
    }
}
