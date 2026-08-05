package com.example.docscanner

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

object StorageUtils {

    /**
     * Saves a [Bitmap] to the public DCIM/Documents directory as a JPEG file.
     * Returns the user-readable path or URI string.
     */
    fun saveBitmapToDocuments(context: Context, bitmap: Bitmap): String {
        val fileName = "DOC_${System.currentTimeMillis()}.jpg"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10 (API 29) and above: Use MediaStore API
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DCIM}/Documents"
                )
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                ?: throw IllegalStateException("No se pudo crear el registro MediaStore")

            resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
            }
            "DCIM/Documents/$fileName"
        } else {
            // Android 9 and lower: Legacy direct file access
            val dcimDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
            val docDir = File(dcimDir, "Documents")
            if (!docDir.exists()) {
                docDir.mkdirs()
            }
            val imageFile = File(docDir, fileName)
            FileOutputStream(imageFile).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
            }
            imageFile.absolutePath
        }
    }
}
