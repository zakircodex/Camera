package com.maclean.camera

import androidx.exifinterface.media.ExifInterface

/** Copies the camera's own details (time, model, exposure) to a saved photo. */
object PhotoDetails {

    private val TAGS = listOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_WHITE_BALANCE
    )

    fun copy(source: ExifInterface, target: ExifInterface, data: WatermarkData) {
        TAGS.forEach { tag ->
            source.getAttribute(tag)?.let { target.setAttribute(tag, it) }
        }
        target.setAttribute(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL.toString()
        )

        // The position goes into the file only if it is shown on the photo.
        val latitude = data.location.latitude
        val longitude = data.location.longitude
        if (data.profile.showGps && latitude != null && longitude != null) {
            target.setLatLong(latitude, longitude)
        }

        target.setAttribute(
            ExifInterface.TAG_SOFTWARE,
            "Maclean Camera"
        )
        target.saveAttributes()
    }
}
