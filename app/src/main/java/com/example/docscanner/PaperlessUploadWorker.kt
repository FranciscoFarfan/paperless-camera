package com.example.docscanner

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File

class PaperlessUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val filePath = inputData.getString("file_path") ?: return Result.failure()
        val settings = PaperlessSettings(applicationContext)

        if (!settings.isValid) {
            return Result.failure()
        }

        val file = File(filePath)
        if (!file.exists()) {
            return Result.failure()
        }

        val client = OkHttpClient()
        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "document",
                file.name,
                file.asRequestBody("image/jpeg".toMediaTypeOrNull())
            )
            .build()

        val request = Request.Builder()
            .url("${settings.url.trimEnd('/')}/api/documents/post_document/")
            .addHeader("Authorization", "Token ${settings.token}")
            .post(requestBody)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Log.d("PaperlessWorker", "Upload successful: ${response.code}")
                    // Optionally delete the local file after successful upload
                    file.delete()
                    Result.success()
                } else {
                    Log.e("PaperlessWorker", "Upload failed: ${response.code} - ${response.message}")
                    Result.retry()
                }
            }
        } catch (e: Exception) {
            Log.e("PaperlessWorker", "Error uploading to Paperless", e)
            Result.retry()
        }
    }
}
