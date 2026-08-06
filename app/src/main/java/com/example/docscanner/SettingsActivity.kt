package com.example.docscanner

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.docscanner.databinding.ActivitySettingsBinding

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
                Toast.makeText(this, "Por favor complete todos los campos", Toast.LENGTH_SHORT).show()
            } else {
                settings.url = url
                settings.token = token
                Toast.makeText(this, "Configuración guardada", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }
}
