package com.maclean.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream

/** Custom logos live in the app's private storage. File names never repeat. */
object LogoStore {

    private fun directory(context: Context): File =
        File(context.filesDir, "logos").apply { mkdirs() }

    fun load(context: Context, logoFile: String): Bitmap {
        if (logoFile.isNotBlank()) {
            BitmapFactory.decodeFile(
                File(directory(context), logoFile).absolutePath
            )?.let { return it }
        }

        return BitmapFactory.decodeResource(
            context.resources,
            R.drawable.company_logo,
            BitmapFactory.Options().apply {
                // The source is 1254 px. Do not let density enlarge it.
                inScaled = false
                inSampleSize = 2
            }
        ) ?: error("company_logo.png was not found.")
    }

    /** Returns the new file name. */
    fun save(context: Context, logo: Bitmap): String {
        val name = "logo_${System.currentTimeMillis()}.png"
        val file = File(directory(context), name)

        FileOutputStream(file).use { output ->
            check(logo.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                "Logo could not be saved."
            }
        }

        return name
    }

    fun deleteAllExcept(context: Context, logoFile: String) {
        directory(context).listFiles()
            ?.filter { it.name != logoFile }
            ?.forEach { it.delete() }
    }
}
