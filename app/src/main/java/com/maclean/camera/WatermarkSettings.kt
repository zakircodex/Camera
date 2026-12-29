package com.maclean.camera

data class WatermarkSettings(
    val scale: Float = DEFAULT_SCALE,
    val centerX: Float = DEFAULT_CENTER_X,
    val centerY: Float = DEFAULT_CENTER_Y,
    val backgroundEnabled: Boolean = true
) {
    companion object {
        const val DEFAULT_SCALE = 0.90f
        const val DEFAULT_CENTER_X = 0.20f
        const val DEFAULT_CENTER_Y = 0.72f

        const val MIN_SCALE = 0.50f

        /**
         * Increased from 1.55 so the user can make the
         * watermark much larger with a pinch gesture.
         */
        const val MAX_SCALE = 2.50f
    }
}
