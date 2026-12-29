package com.maclean.camera

data class LocationInfo(
    val area: String = "",
    val city: String = "",
    val state: String = "",
    val country: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
)
