package com.maclean.camera

data class WatermarkData(
    val profile: WatermarkProfile,
    val location: LocationInfo,
    val capturedAtMillis: Long,
    /** Videos show a running clock with seconds. */
    val showSeconds: Boolean = false
)
