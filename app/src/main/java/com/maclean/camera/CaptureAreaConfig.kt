package com.maclean.camera

object CaptureAreaConfig {

    /**
     * The lower 20% of the preview is reserved for camera controls
     * and is excluded from the saved photo.
     */
    const val BOTTOM_FRACTION =
        0.80f

    /**
     * Final saved photo aspect ratio: portrait 3:4.
     * Example: 1152 x 1536.
     */
    const val FINAL_ASPECT_WIDTH =
        3f

    const val FINAL_ASPECT_HEIGHT =
        4f


    /**
     * Portrait video crop that removes the lower 20% from a
     * standard portrait 9:16 recording:
     *
     * 9 / (16 * 0.80) = 45 / 64
     *
     * The ViewPort uses FILL_START, therefore the crop is anchored
     * to the top and the lower non-capture area is excluded.
     */
    const val VIDEO_VIEWPORT_WIDTH =
        45

    const val VIDEO_VIEWPORT_HEIGHT =
        64

    fun captureHeight(
        fullHeight: Float
    ): Float {
        return (
            fullHeight *
                BOTTOM_FRACTION
        ).coerceAtLeast(1f)
    }

    fun toCaptureAreaSettings(
        settings: WatermarkSettings
    ): WatermarkSettings {
        return settings.copy(
            centerY =
                (
                    settings.centerY /
                        BOTTOM_FRACTION
                ).coerceIn(
                    0f,
                    1f
                )
        )
    }
}
