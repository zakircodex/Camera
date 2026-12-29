package com.maclean.camera

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Handler
import android.os.Looper
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.util.Locale

class LocationService(
    private val context: Context
) {
    private val fusedLocationClient =
        LocationServices.getFusedLocationProviderClient(context)

    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("MissingPermission")
    fun fetchCurrentLocation(
        onSuccess: (LocationInfo) -> Unit,
        onFailure: (String) -> Unit
    ) {
        val tokenSource = CancellationTokenSource()

        fusedLocationClient.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            tokenSource.token
        ).addOnSuccessListener { location ->
            if (location != null) {
                resolveAddress(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    onSuccess = onSuccess,
                    onFailure = onFailure
                )
            } else {
                fetchLastKnownLocation(onSuccess, onFailure)
            }
        }.addOnFailureListener { currentLocationError ->
            fetchLastKnownLocation(
                onSuccess = onSuccess,
                onFailure = {
                    onFailure(
                        currentLocationError.message
                            ?: "Unable to get current location"
                    )
                }
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchLastKnownLocation(
        onSuccess: (LocationInfo) -> Unit,
        onFailure: (String) -> Unit
    ) {
        fusedLocationClient.lastLocation
            .addOnSuccessListener { location ->
                if (location != null) {
                    resolveAddress(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        onSuccess = onSuccess,
                        onFailure = onFailure
                    )
                } else {
                    onFailure("Turn on GPS and tap the location status to retry.")
                }
            }
            .addOnFailureListener { error ->
                onFailure(error.message ?: "Unable to get location")
            }
    }

    @Suppress("DEPRECATION")
    private fun resolveAddress(
        latitude: Double,
        longitude: Double,
        onSuccess: (LocationInfo) -> Unit,
        onFailure: (String) -> Unit
    ) {
        if (!Geocoder.isPresent()) {
            onFailure("Address service is unavailable on this phone.")
            return
        }

        Thread {
            try {
                val geocoder = Geocoder(context, Locale.getDefault())
                val address = geocoder
                    .getFromLocation(latitude, longitude, 1)
                    ?.firstOrNull()

                if (address == null) {
                    mainHandler.post {
                        onFailure("Address was not found for the current location.")
                    }
                    return@Thread
                }

                val info = createLocationInfo(address)
                mainHandler.post { onSuccess(info) }
            } catch (error: Exception) {
                mainHandler.post {
                    onFailure(error.message ?: "Unable to resolve address.")
                }
            }
        }.start()
    }

    private fun createLocationInfo(address: Address): LocationInfo {
        return LocationInfo(
            area = firstAvailable(
                address.subLocality,
                address.featureName,
                address.thoroughfare
            ),
            city = firstAvailable(
                address.locality,
                address.subAdminArea
            ),
            state = firstAvailable(address.adminArea),
            country = firstAvailable(address.countryName)
        )
    }

    private fun firstAvailable(vararg values: String?): String {
        return values.firstOrNull { !it.isNullOrBlank() }
            ?.trim()
            .orEmpty()
    }
}
