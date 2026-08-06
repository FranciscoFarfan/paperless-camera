package com.example.docscanner

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException

object PaperlessClient {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun testConnection(url: String, token: String): Result<Unit> {
        var normalizedUrl = url.trim().trimEnd('/')
        if (normalizedUrl.isBlank() || token.isBlank()) {
            return Result.failure(Exception("URL o Token vacíos"))
        }
        if (!normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://")) {
            normalizedUrl = "http://$normalizedUrl"
        }

        val request = Request.Builder()
            .url("$normalizedUrl/api/documents/")
            .addHeader("Authorization", "Token $token")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    Result.failure(Exception("Error ${response.code}: ${response.message}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun uploadDocument(url: String, token: String, file: File): Response {
        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "document",
                file.name,
                file.asRequestBody("image/jpeg".toMediaTypeOrNull())
            )
            .build()

        val request = Request.Builder()
            .url("${url.trimEnd('/')}/api/documents/post_document/")
            .addHeader("Authorization", "Token $token")
            .post(requestBody)
            .build()

        return client.newCall(request).execute()
    }
}
