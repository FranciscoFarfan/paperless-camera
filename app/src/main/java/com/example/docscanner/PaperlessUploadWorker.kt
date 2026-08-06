package com.example.docscanner

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.ListenableWorker.Result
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
            Log.e("PaperlessWorker", "Settings are not valid")
            return Result.failure()
        }

        val file = File(filePath)
        if (!file.exists()) {
            Log.e("PaperlessWorker", "File does not exist: $filePath")
            return Result.failure()
        }

        return try {
            Log.d("PaperlessWorker", "Uploading file: ${file.absolutePath} (${file.length()} bytes)")
            
            PaperlessClient.uploadDocument(settings.normalizedUrl, settings.token, file).use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string()
                    Log.d("PaperlessWorker", "Upload successful: ${response.code} - $body")
                    file.delete()
                    Result.success()
                } else {
                    val errorBody = response.body?.string()
                    Log.e("PaperlessWorker", "Upload failed: ${response.code} - ${response.message} - $errorBody")
                    if (response.code in 400..499) {
                        Result.failure()
                    } else {
                        Result.retry()
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("PaperlessWorker", "Error uploading to Paperless", e)
            Result.retry()
        }
    }
}
