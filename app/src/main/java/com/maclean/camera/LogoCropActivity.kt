package com.maclean.camera

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContract
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max

class LogoCropActivity : AppCompatActivity() {

    /** Takes the picked picture and returns the saved logo's file name. */
    class Contract : ActivityResultContract<Uri, String?>() {
        override fun createIntent(context: Context, input: Uri): Intent =
            Intent(context, LogoCropActivity::class.java)
                .setData(input)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

        override fun parseResult(resultCode: Int, intent: Intent?): String? =
            if (resultCode == RESULT_OK) {
                intent?.getStringExtra(EXTRA_LOGO_FILE)
            } else {
                null
            }
    }

    private lateinit var cropView: LogoCropView
    private lateinit var ratioButtons: Map<TextView, Float>
    private lateinit var useButton: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_logo_crop)
        applyScreenInsets(findViewById(R.id.cropRoot), darkIcons = false)

        cropView = findViewById(R.id.logoCropView)
        useButton = findViewById(R.id.useLogoButton)
        ratioButtons = mapOf(
            findViewById<TextView>(R.id.ratioSquare) to 1f,
            findViewById<TextView>(R.id.ratioWide) to 2f,
            findViewById<TextView>(R.id.ratioMedium) to 1.5f
        )

        ratioButtons.forEach { (button, ratio) ->
            button.setOnClickListener { chooseRatio(button, ratio) }
        }
        chooseRatio(findViewById(R.id.ratioSquare), 1f)

        findViewById<View>(R.id.fitButton)
            .setOnClickListener { cropView.fitWhole() }
        findViewById<View>(R.id.fillButton)
            .setOnClickListener { cropView.fillFrame() }
        findViewById<View>(R.id.rotateButton)
            .setOnClickListener { cropView.rotate() }
        findViewById<View>(R.id.cancelCropButton)
            .setOnClickListener { finish() }
        useButton.isEnabled = false
        useButton.setOnClickListener { useLogo() }

        val uri = intent.data
        if (uri == null) finish() else loadPicture(uri)
    }

    private fun chooseRatio(button: TextView, ratio: Float) {
        ratioButtons.keys.forEach { it.isSelected = it === button }
        cropView.setRatio(ratio)
    }

    private fun loadPicture(uri: Uri) {
        Thread {
            val bitmap = runCatching { decode(uri) }.getOrNull()

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread

                if (bitmap == null) {
                    toast("This picture cannot be opened. Choose a PNG or JPG.")
                    finish()
                } else {
                    cropView.setBitmap(bitmap)
                    useButton.isEnabled = true
                }
            }
        }.start()
    }

    private fun decode(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SOURCE_SIZE) {
            sample *= 2
        }

        val decoded = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(
                it,
                null,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } ?: return null

        val degrees = runCatching {
            contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).rotationDegrees
            }
        }.getOrNull() ?: 0

        return if (degrees == 0) {
            decoded
        } else {
            Bitmap.createBitmap(
                decoded, 0, 0, decoded.width, decoded.height,
                Matrix().apply { setRotate(degrees.toFloat()) }, true
            )
        }
    }

    private fun useLogo() {
        val logo = cropView.crop() ?: return

        try {
            setResult(
                RESULT_OK,
                Intent().putExtra(EXTRA_LOGO_FILE, LogoStore.save(this, logo))
            )
            finish()
        } catch (_: Exception) {
            toast("The logo could not be saved. Check the phone's free space.")
        }
    }

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private companion object {
        const val EXTRA_LOGO_FILE = "logo_file"
        const val MAX_SOURCE_SIZE = 2048
    }
}
