package com.maclean.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Puts the watermark on a photo at the camera's full resolution. The picture
 * itself is not filtered, sharpened, recoloured or scaled down.
 */
object WatermarkProcessor {

    fun createWatermarkedBitmap(
        context: Context,
        sourceFile: File,
        data: WatermarkData,
        settings: WatermarkSettings,
        /** Width divided by height of the picture on the screen. */
        ratio: Float
    ): Bitmap {
        val photo = try {
            openPhoto(sourceFile, sampleSize = 1, ratio)
        } catch (_: OutOfMemoryError) {
            // Only a phone without enough free memory gets a smaller photo.
            openPhoto(sourceFile, sampleSize = 2, ratio)
        }

        WatermarkRenderer.draw(
            canvas = Canvas(photo),
            outputWidth = photo.width.toFloat(),
            outputHeight = photo.height.toFloat(),
            logo = LogoStore.load(context, data.profile.logoFile),
            data = data,
            settings = settings,
            backgroundBitmap = photo
        )

        return photo
    }

    /** Upright, in the shape shown on the screen, ready to be drawn on. */
    private fun openPhoto(
        sourceFile: File,
        sampleSize: Int,
        targetRatio: Float
    ): Bitmap {
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val decoded = sourceFile.inputStream().use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("Captured photo could not be opened.")

        val matrix = orientationMatrix(sourceFile)
        val sideways = matrix.isSideways()

        // Rotating and cropping in one step needs one copy instead of two.
        val uprightWidth = if (sideways) decoded.height else decoded.width
        val uprightHeight = if (sideways) decoded.width else decoded.height
        val ratio = uprightWidth.toFloat() / uprightHeight

        var width = uprightWidth
        var height = uprightHeight
        // Only the edges that were not on the screen are left out.
        if (abs(ratio / targetRatio - 1f) > 0.005f) {
            if (ratio > targetRatio) {
                width = (uprightHeight * targetRatio).roundToInt()
            } else {
                height = (uprightWidth / targetRatio).roundToInt()
            }
        }

        val sourceWidth = if (sideways) height else width
        val sourceHeight = if (sideways) width else height

        val upright = Bitmap.createBitmap(
            decoded,
            (decoded.width - sourceWidth) / 2,
            (decoded.height - sourceHeight) / 2,
            sourceWidth,
            sourceHeight,
            matrix,
            false
        )
        if (upright !== decoded) decoded.recycle()
        if (upright.isMutable) return upright

        val mutable = upright.copy(Bitmap.Config.ARGB_8888, true)
            ?: error("Could not prepare captured photo.")
        upright.recycle()
        return mutable
    }

    private fun Matrix.isSideways(): Boolean {
        val values = FloatArray(9)
        getValues(values)
        return abs(values[Matrix.MSCALE_X]) < 0.5f
    }

    private fun orientationMatrix(sourceFile: File): Matrix {
        val matrix = Matrix()

        when (
            ExifInterface(sourceFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        ) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL ->
                matrix.setScale(-1f, 1f)

            ExifInterface.ORIENTATION_ROTATE_180 ->
                matrix.setRotate(180f)

            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_90 ->
                matrix.setRotate(90f)

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_270 ->
                matrix.setRotate(-90f)
        }

        return matrix
    }
}
