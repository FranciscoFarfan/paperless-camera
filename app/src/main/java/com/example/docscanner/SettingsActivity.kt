package com.example.docscanner

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.docscanner.databinding.ActivitySettingsBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var settings: PaperlessSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settings = PaperlessSettings(this)

        binding.etUrl.setText(settings.url)
        binding.etToken.setText(settings.token)

        binding.btnSave.setOnClickListener {
            val url = binding.etUrl.text.toString()
            val token = binding.etToken.text.toString()

            if (url.isBlank() || token.isBlank()) {
                Toast.makeText(this, getString(R.string.fill_all_fields), Toast.LENGTH_SHORT).show()
            } else {
                settings.url = url
                settings.token = token
                Toast.makeText(this, getString(R.string.settings_saved), Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        binding.btnTest.setOnClickListener {
            val url = binding.etUrl.text.toString()
            val token = binding.etToken.text.toString()

            lifecycleScope.launch(Dispatchers.IO) {
                val result = PaperlessClient.testConnection(url, token)
                withContext(Dispatchers.Main) {
                    if (result.isSuccess) {
                        Toast.makeText(this@SettingsActivity, getString(R.string.connection_ok), Toast.LENGTH_SHORT).show()
                    } else {
                        val error = result.exceptionOrNull()?.message ?: "Unknown error"
                        Toast.makeText(this@SettingsActivity, getString(R.string.connection_error, error), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
}
