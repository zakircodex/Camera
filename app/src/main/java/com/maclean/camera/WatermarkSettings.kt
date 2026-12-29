package com.maclean.camera

/** Size and position of the watermark. Saved separately for each layout. */
data class WatermarkSettings(
    val scale: Float = 1f,
    val centerX: Float = 0.5f,
    val centerY: Float = CaptureAreaConfig.BOTTOM_FRACTION
) {
    companion object {
        const val MIN_SCALE = 0.50f
        const val MAX_SCALE = 2.50f

        /** Card and Strip already use the full width, so they grow less. */
        fun maxScale(template: WatermarkTemplate): Float =
            if (template == WatermarkTemplate.CLASSIC) MAX_SCALE else 1.4f

        fun defaultFor(template: WatermarkTemplate): WatermarkSettings =
            when (template) {
                WatermarkTemplate.CARD,
                WatermarkTemplate.STRIP -> WatermarkSettings()

                WatermarkTemplate.CLASSIC ->
                    WatermarkSettings(scale = 1f, centerX = 0f)
            }
    }
}
