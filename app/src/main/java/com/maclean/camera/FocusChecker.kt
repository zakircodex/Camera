package com.maclean.camera

import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import kotlin.math.max
import kotlin.math.min

/**
 * Decides whether the tapped place is really sharp. The camera must report a
 * locked focus with a lens that stands still, and the live picture must be
 * about as sharp there as it was at its best while the lens was moving.
 */
class FocusChecker(
    private val previewView: ViewGroup,
    private val onFocused: () -> Unit,
    private val onFailed: () -> Unit,
    /** It was sharp, but the phone or the subject has moved since. */
    private val onLost: () -> Unit,
    /** Every result of the camera, on the camera's own thread. */
    private val onCameraResult: (CaptureResult) -> Unit
) {

    private val handler = Handler(Looper.getMainLooper())

    // Written by the camera's own thread.
    @Volatile private var focusState: Int? = null
    @Volatile private var lensStill = true
    @Volatile private var scanSeen = false

    private var x = 0f
    private var y = 0f
    private var startedAt = 0L
    private var answered = false
    private var accepted = false
    private var steadyChecks = 0
    private var bestSharpness = 0f
    private var focusedSharpness = 0f
    private var focused = false
    private var blurredChecks = 0
    private var small: Bitmap? = null

    val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            val state = result.get(CaptureResult.CONTROL_AF_STATE)
            focusState = state
            if (state == CaptureResult.CONTROL_AF_STATE_ACTIVE_SCAN) {
                scanSeen = true
            }
            lensStill = result.get(CaptureResult.LENS_STATE) !=
                CaptureResult.LENS_STATE_MOVING
            onCameraResult(result)
        }
    }

    private val check = object : Runnable {
        override fun run() {
            if (focused) watch() else decide()
        }
    }

    fun start(touchX: Float, touchY: Float) {
        stop()
        x = touchX
        y = touchY
        startedAt = SystemClock.elapsedRealtime()
        focusState = null
        scanSeen = false
        answered = false
        accepted = false
        steadyChecks = 0
        bestSharpness = 0f
        focused = false
        blurredChecks = 0
        handler.postDelayed(check, STEP_MILLIS)
    }

    /** What CameraX says about the focus request. */
    fun cameraAnswered(success: Boolean) {
        answered = true
        accepted = success
    }

    fun stop() {
        handler.removeCallbacks(check)
    }

    /** Changing the light also changes the edges, so stop comparing them. */
    fun brightnessChanged() {
        if (focused) stop()
    }

    private fun decide() {
        val passed = SystemClock.elapsedRealtime() - startedAt
        val sharpness = measure()
        bestSharpness = max(bestSharpness, sharpness)

        val state = focusState
        val locked =
            state == null ||
                state == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED
        // Some phones do not report the scan; then wait a little longer.
        val searched =
            passed >= MIN_MILLIS && (scanSeen || passed >= NO_SCAN_MILLIS)

        val good =
            answered && accepted && locked && lensStill && searched &&
                sharpness >= bestSharpness * SHARP_ENOUGH
        steadyChecks = if (good) steadyChecks + 1 else 0

        when {
            steadyChecks >= 3 -> {
                focused = true
                focusedSharpness = sharpness
                onFocused()
                handler.postDelayed(check, STEP_MILLIS)
            }

            answered && !accepted && passed >= MIN_MILLIS -> onFailed()
            passed >= MAX_MILLIS -> onFailed()
            else -> handler.postDelayed(check, STEP_MILLIS)
        }
    }

    private fun watch() {
        blurredChecks =
            if (measure() < focusedSharpness * STILL_SHARP) {
                blurredChecks + 1
            } else {
                0
            }

        if (blurredChecks >= 3) {
            onLost()
        } else if (
            SystemClock.elapsedRealtime() - startedAt < WATCH_MILLIS
        ) {
            handler.postDelayed(check, STEP_MILLIS)
        }
    }

    /** Fine detail around the tapped point in the live picture. */
    private fun measure(): Float {
        val texture = findTexture(previewView) ?: return 0f
        val width = previewView.width / 2
        val height = previewView.height / 2
        if (width < 40 || height < 40 || !texture.isAvailable) return 0f

        // The texture can be larger than the frame that shows it.
        val textureWidth =
            (texture.width * texture.scaleX / 2f).toInt().coerceIn(40, 2000)
        val textureHeight =
            (texture.height * texture.scaleY / 2f).toInt().coerceIn(40, 2000)

        val target = small?.takeIf {
            it.width == textureWidth && it.height == textureHeight
        } ?: Bitmap.createBitmap(
            textureWidth, textureHeight, Bitmap.Config.ARGB_8888
        ).also { small = it }

        texture.getBitmap(target)

        val half = (width * 0.09f).toInt().coerceAtLeast(16)
        val centerX = ((x - texture.left - texture.translationX) / 2f).toInt()
        val centerY = ((y - texture.top - texture.translationY) / 2f).toInt()
        return sharpnessOf(target, centerX, centerY, half)
    }

    private fun findTexture(group: ViewGroup): TextureView? {
        for (index in 0 until group.childCount) {
            val child: View = group.getChildAt(index)
            if (child is TextureView) return child
            if (child is ViewGroup) findTexture(child)?.let { return it }
        }
        return null
    }

    companion object {
        private const val STEP_MILLIS = 90L
        private const val MIN_MILLIS = 350L
        private const val NO_SCAN_MILLIS = 900L
        private const val MAX_MILLIS = 4000L
        private const val WATCH_MILLIS = 9000L
        private const val SHARP_ENOUGH = 0.7f
        private const val STILL_SHARP = 0.45f

        /** Strength of the edges in a square; larger is sharper. */
        fun sharpnessOf(
            bitmap: Bitmap,
            centerX: Int,
            centerY: Int,
            half: Int
        ): Float {
            val left = max(0, min(centerX - half, bitmap.width - half * 2))
            val top = max(0, min(centerY - half, bitmap.height - half * 2))
            val width = min(half * 2, bitmap.width - left)
            val height = min(half * 2, bitmap.height - top)
            if (width < 3 || height < 3) return 0f

            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, left, top, width, height)

            val light = IntArray(pixels.size) {
                val color = pixels[it]
                (
                    Color.red(color) * 3 + Color.green(color) * 6 +
                        Color.blue(color)
                    ) / 10
            }

            // Relative to the light, so a brighter picture is not "sharper".
            val average = light.average() + 8.0
            var total = 0.0
            for (row in 1 until height - 1) {
                for (column in 1 until width - 1) {
                    val at = row * width + column
                    val edge = 4 * light[at] - light[at - 1] - light[at + 1] -
                        light[at - width] - light[at + width]
                    total += edge * edge
                }
            }
            val strength = total / ((width - 2) * (height - 2))
            return (strength * 1000.0 / (average * average)).toFloat()
        }
    }
}
