package com.maclean.camera

data class WatermarkData(
    val userName: String,
    val workArea: String,
    val area: String,
    val city: String,
    val state: String,
    val country: String,
    val capturedAtMillis: Long
)
