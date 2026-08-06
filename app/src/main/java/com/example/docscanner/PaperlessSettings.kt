package com.example.docscanner

import android.content.Context
import androidx.preference.PreferenceManager

class PaperlessSettings(context: Context) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    companion object {
        const val KEY_URL = "paperless_url"
        const val KEY_TOKEN = "paperless_token"
    }

    var url: String
        get() = prefs.getString(KEY_URL, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_URL, value).apply()
        }

    var token: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_TOKEN, value).apply()
        }

    val normalizedUrl: String
        get() {
            var rawUrl = url.trim().trimEnd('/')
            if (rawUrl.isBlank()) return ""
            if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
                rawUrl = "http://$rawUrl"
            }
            return rawUrl
        }

    val isValid: Boolean
        get() = normalizedUrl.isNotBlank() && token.isNotBlank()
}
