package com.maclean.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

object WatermarkProcessor {

    private const val MAX_IMAGE_DIMENSION = 3264

    fun createWatermarkedBitmap(
        context: Context,
        sourceFile: File,
        data: WatermarkData,
        settings: WatermarkSettings
    ): Bitmap {
        val decoded = decodeSampledBitmap(sourceFile)
        val oriented = applyExifOrientation(decoded, sourceFile)

        if (oriented !== decoded) {
            decoded.recycle()
        }

        // Crop first so color processing touches fewer pixels and saves faster.
        val cropped = cropToFinalPortraitFrame(oriented)
        if (cropped !== oriented) {
            oriented.recycle()
        }

        /*
         * Keep the camera's original captured colours.
         *
         * The previous implementation applied extra saturation,
         * contrast and a warm/red colour matrix here. On some phones
         * that made the saved JPEG look noticeably reddish compared
         * with the live camera preview.
         *
         * We only make a mutable ARGB copy so the watermark can be
         * drawn. No colour, saturation, warmth or contrast filter is
         * applied to the photo pixels.
         */
        val finalPhoto =
            cropped.copy(
                Bitmap.Config.ARGB_8888,
                true
            ) ?: error(
                "Could not prepare captured photo."
            )

        cropped.recycle()

        val logo = BitmapFactory.decodeResource(
            context.resources,
            R.drawable.company_logo
        ) ?: error("company_logo.png was not found.")

        WatermarkRenderer.draw(
            canvas = Canvas(finalPhoto),
            outputWidth = finalPhoto.width.toFloat(),
            outputHeight = finalPhoto.height.toFloat(),
            logo = logo,
            data = data,
            settings = CaptureAreaConfig.toCaptureAreaSettings(settings),
            backgroundBitmap = finalPhoto
        )

        logo.recycle()
        return finalPhoto
    }

    private fun cropToFinalPortraitFrame(source: Bitmap): Bitmap {
        val usableHeight =
            (source.height * CaptureAreaConfig.BOTTOM_FRACTION)
                .roundToInt()
                .coerceIn(1, source.height)

        val vertical =
            if (usableHeight < source.height) {
                Bitmap.createBitmap(
                    source,
                    0,
                    0,
                    source.width,
                    usableHeight
                )
            } else {
                source
            }

        val desiredRatio =
            CaptureAreaConfig.FINAL_ASPECT_WIDTH /
                CaptureAreaConfig.FINAL_ASPECT_HEIGHT

        val currentRatio =
            vertical.width.toFloat() /
                vertical.height.toFloat()

        val finalPhoto = when {
            currentRatio > desiredRatio -> {
                val targetWidth =
                    (vertical.height * desiredRatio)
                        .roundToInt()
                        .coerceIn(1, vertical.width)

                val left =
                    (vertical.width - targetWidth) / 2

                Bitmap.createBitmap(
                    vertical,
                    left,
                    0,
                    targetWidth,
                    vertical.height
                )
            }

            currentRatio < desiredRatio -> {
                val targetHeight =
                    (vertical.width / desiredRatio)
                        .roundToInt()
                        .coerceIn(1, vertical.height)

                val top =
                    (vertical.height - targetHeight) / 2

                Bitmap.createBitmap(
                    vertical,
                    0,
                    top,
                    vertical.width,
                    targetHeight
                )
            }

            else -> vertical
        }

        if (
            finalPhoto !== vertical &&
            vertical !== source
        ) {
            vertical.recycle()
        }

        return finalPhoto
    }

    private fun decodeSampledBitmap(sourceFile: File): Bitmap {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)

        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "Captured photo could not be decoded."
        }

        var sampleSize = 1
        val longestSide = max(bounds.outWidth, bounds.outHeight)

        while (longestSide / sampleSize > MAX_IMAGE_DIMENSION) {
            sampleSize *= 2
        }

        return BitmapFactory.decodeFile(
            sourceFile.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        ) ?: error("Captured photo could not be opened.")
    }

    private fun applyExifOrientation(
        source: Bitmap,
        sourceFile: File
    ): Bitmap {
        val orientation = ExifInterface(
            sourceFile.absolutePath
        ).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )

        val matrix = Matrix()

        when (orientation) {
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

        if (matrix.isIdentity) {
            return source
        }

        return Bitmap.createBitmap(
            source,
            0,
            0,
            source.width,
            source.height,
            matrix,
            true
        )
    }
}
