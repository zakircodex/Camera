package com.maclean.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.os.Handler
import androidx.camera.core.CameraEffect
import androidx.camera.effects.Frame
import androidx.camera.effects.OverlayEffect

class VideoWatermarkEffect(
    private val context: Context,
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

    @Volatile
    private var dataSnapshot =
        dataProvider()

    @Volatile
    private var settingsSnapshot =
        settingsProvider()

    /**
     * The card is painted once per second into this bitmap, and the bitmap
     * is copied to every frame. Laying the text out again for all 30 frames
     * of a second would make long recordings stutter.
     */
    private var card: Bitmap? =
        null

    private var cardKey: Any? =
        null

    private val cardPaint =
        Paint(
            Paint.FILTER_BITMAP_FLAG
        )

    @Volatile
    private var logo: Bitmap =
        LogoStore.load(
            context,
            dataSnapshot.profile.logoFile
        )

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
        val newData =
            dataProvider()

        if (
            newData.profile.logoFile !=
            dataSnapshot.profile.logoFile
        ) {
            logo =
                LogoStore.load(
                    context,
                    newData.profile.logoFile
                )
        }

        dataSnapshot =
            newData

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

                canvas.drawBitmap(
                    currentCard(
                        outputWidth.toInt(),
                        fullOutputHeight.toInt()
                    ),
                    0f,
                    0f,
                    cardPaint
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

    /**
     * frame.cropRect already contains the top-aligned CameraX ViewPort crop,
     * so the watermark is laid out on the complete cropped frame.
     */
    private fun currentCard(
        width: Int,
        height: Int
    ): Bitmap {
        val second =
            System.currentTimeMillis() /
                1000L

        val data =
            dataSnapshot.copy(
                capturedAtMillis =
                    second * 1000L,
                showSeconds = true
            )

        val settings =
            settingsSnapshot

        val currentLogo =
            logo

        val key =
            listOf(
                data,
                settings,
                currentLogo,
                width,
                height
            )

        val existing =
            card

        if (
            existing != null &&
            key == cardKey
        ) {
            return existing
        }

        val target =
            if (
                existing != null &&
                existing.width == width &&
                existing.height == height
            ) {
                existing.apply {
                    eraseColor(
                        Color.TRANSPARENT
                    )
                }
            } else {
                Bitmap.createBitmap(
                    width,
                    height,
                    Bitmap.Config.ARGB_8888
                )
            }

        WatermarkRenderer.draw(
            canvas = Canvas(target),
            outputWidth =
                width.toFloat(),
            outputHeight =
                height.toFloat(),
            logo = currentLogo,
            data = data,
            settings =
                CaptureAreaConfig
                    .toCaptureAreaSettings(
                        settings
                    )
        )

        card = target
        cardKey = key

        return target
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
    }
}
