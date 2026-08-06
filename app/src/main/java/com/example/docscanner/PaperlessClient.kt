package com.example.docscanner

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

object PaperlessClient {
    private val client = OkHttpClient()

    suspend fun testConnection(url: String, token: String): Result<Unit> {
        if (url.isBlank() || token.isBlank()) {
            return Result.failure(Exception("URL o Token vacíos"))
        }

        val request = Request.Builder()
            .url("${url.trimEnd('/')}/api/documents/")
            .addHeader("Authorization", "Token $token")
            .get()
            .build()

        return try {
            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("Error del servidor: ${response.code}"))
            }
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
