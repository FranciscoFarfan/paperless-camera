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
        set(value) = prefs.edit().putString(KEY_URL, value).apply()

    var token: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

    val isValid: Boolean
        get() = url.isNotBlank() && token.isNotBlank()
}
