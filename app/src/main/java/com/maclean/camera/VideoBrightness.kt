package com.maclean.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/**
 * Some phones ignore the normal brightness setting while they are in video
 * mode. This compares the light the sensor collects before and after a change.
 * If nothing happened, the exposure is set directly instead.
 */
@OptIn(ExperimentalCamera2Interop::class)
class VideoBrightness {

    private val handler = Handler(Looper.getMainLooper())

    private var camera: Camera? = null
    private var stops = 0f
    private var ignoresSetting = false
    private var manual = false

    // Written by the camera's own thread.
    @Volatile private var normalLight = 0.0
    @Volatile private var currentLight = 0.0
    @Volatile private var learning = false

    private val check = Runnable { checkResult() }

    /** Called when a camera has started. [video] is false in photo mode. */
    fun attach(newCamera: Camera, video: Boolean) {
        handler.removeCallbacks(check)
        runCatching {
            Camera2CameraControl.from(newCamera.cameraControl)
                .clearCaptureRequestOptions()
        }
        camera = if (video) newCamera else null
        stops = 0f
        manual = false
        ignoresSetting = false
        normalLight = 0.0
        currentLight = 0.0
        learning = video
    }

    fun onCameraResult(result: CaptureResult) {
        val time = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
        val sensitivity = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
        val boost =
            result.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100

        val light = time.toDouble() * sensitivity * boost / 100.0
        currentLight = light

        val settled = when (result.get(CaptureResult.CONTROL_AE_STATE)) {
            CaptureResult.CONTROL_AE_STATE_SEARCHING,
            CaptureResult.CONTROL_AE_STATE_PRECAPTURE -> false
            else -> true
        }
        if (learning && settled) normalLight = light
    }

    /** Call after the normal setting was changed; 1 stop doubles the light. */
    fun changed(newStops: Float) {
        val active = camera ?: return
        stops = newStops
        handler.removeCallbacks(check)

        if (newStops == 0f) {
            if (manual) {
                manual = false
                Camera2CameraControl.from(active.cameraControl)
                    .clearCaptureRequestOptions()
                // Give the automatic exposure time to settle again.
                handler.postDelayed({ learning = stops == 0f }, SETTLE_MILLIS)
            } else {
                learning = true
            }
            return
        }

        learning = false
        if (ignoresSetting) {
            setExposure(active)
        } else {
            handler.postDelayed(check, SETTLE_MILLIS)
        }
    }

    private fun checkResult() {
        val active = camera ?: return
        val before = normalLight
        val after = currentLight
        if (before <= 0.0 || after <= 0.0 || abs(stops) < 0.5f) return

        if (followedShare(before, after, stops) < 0.35 && canSet(active)) {
            Log.w("MacleanCamera", "Brightness setting is ignored in video")
            ignoresSetting = true
            setExposure(active)
        }
    }

    private fun canSet(active: Camera): Boolean =
        runCatching {
            Camera2CameraInfo.from(active.cameraInfo)
                .getCameraCharacteristic(
                    CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES
                )
                ?.contains(
                    CameraMetadata
                        .REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR
                )
        }.getOrNull() == true

    private fun setExposure(active: Camera) {
        val info = Camera2CameraInfo.from(active.cameraInfo)
        val times = info.getCameraCharacteristic(
            CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE
        ) ?: return
        val sensitivities = info.getCameraCharacteristic(
            CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE
        ) ?: return

        val exposure = exposureFor(
            normalLight * 2.0.pow(stops.toDouble()),
            times.lower..times.upper,
            sensitivities.lower..sensitivities.upper
        )

        manual = true
        Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(
            CaptureRequestOptions.Builder()
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CameraMetadata.CONTROL_AE_MODE_OFF
                )
                .setCaptureRequestOption(
                    CaptureRequest.SENSOR_EXPOSURE_TIME, exposure.first
                )
                .setCaptureRequestOption(
                    CaptureRequest.SENSOR_SENSITIVITY, exposure.second
                )
                .setCaptureRequestOption(
                    CaptureRequest.SENSOR_FRAME_DURATION,
                    maxOf(FRAME_NANOS, exposure.first)
                )
                .build()
        )
    }

    companion object {
        private const val SETTLE_MILLIS = 700L
        private const val FRAME_NANOS = 33_333_333L

        /** Lamps flicker 100 times a second in 50 Hz countries. */
        private const val LAMP_NANOS = 10_000_000L

        /** 1/20 s: longer blurs every movement. */
        private const val LONGEST_NANOS = 50_000_000L

        /** 1 means the change was fully carried out, 0 not at all. */
        fun followedShare(before: Double, after: Double, stops: Float): Double =
            ln(after / before) / ln(2.0) / stops

        /** Exposure time and sensitivity that together collect [light]. */
        fun exposureFor(
            light: Double,
            times: LongRange,
            sensitivities: IntRange
        ): Pair<Long, Int> {
            val lowest = sensitivities.first.coerceAtLeast(1)

            // Up to 1/33 s first, then more sensitivity, then a longer time.
            var time = light / lowest.coerceAtLeast(200)
            time = minOf(time, 3.0 * LAMP_NANOS)
            if (light / time > sensitivities.last) {
                time = minOf(light / sensitivities.last, LONGEST_NANOS.toDouble())
            }
            if (time >= LAMP_NANOS) {
                time = (time / LAMP_NANOS).toInt() * LAMP_NANOS.toDouble()
            }

            val exposureTime = time.toLong().coerceIn(times)
            val sensitivity = (light / exposureTime)
                .coerceIn(lowest.toDouble(), sensitivities.last.toDouble())
                .toInt()
            return exposureTime to sensitivity
        }
    }
}
