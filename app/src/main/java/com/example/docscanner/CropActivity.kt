package com.example.docscanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.docscanner.databinding.ActivityCropBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class CropActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCropBinding
    private var sourceBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCropBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val imageUriString = intent.getStringExtra("image_uri")
        if (imageUriString == null) {
            finish()
            return
        }

        val uri = Uri.parse(imageUriString)
        loadBitmap(uri)

        binding.btnConfirmCrop.setOnClickListener {
            confirmAndUpload()
        }
    }

    private fun loadBitmap(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val inputStream = contentResolver.openInputStream(uri)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()

                if (bitmap != null) {
                    withContext(Dispatchers.Main) {
                        sourceBitmap = bitmap
                        binding.ivCrop.setImageBitmap(bitmap)
                        
                        // Detect corners initially to help the user
                        detectInitialCorners(bitmap)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CropActivity, getString(R.string.error_loading_image), Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }

    private fun detectInitialCorners(bitmap: Bitmap) {
        lifecycleScope.launch(Dispatchers.Default) {
            val detectedNormalized = DocumentScanner.detectDocumentCorners(bitmap)
            withContext(Dispatchers.Main) {
                // Wait for the view to layout to get its dimensions
                binding.ivCrop.post {
                    val viewWidth = binding.ivCrop.width.toFloat()
                    val viewHeight = binding.ivCrop.height.toFloat()
                    
                    // The ManualCropOverlayView works on absolute view coordinates.
                    // We need to convert normalized (0..1) to view coordinates.
                    // Note: ivCrop uses fitCenter, so we need to account for aspect ratio.
                    val bitmapWidth = bitmap.width.toFloat()
                    val bitmapHeight = bitmap.height.toFloat()
                    val scale = Math.min(viewWidth / bitmapWidth, viewHeight / bitmapHeight)
                    val dx = (viewWidth - bitmapWidth * scale) / 2f
                    val dy = (viewHeight - bitmapHeight * scale) / 2f

                    val initialCorners = if (detectedNormalized != null) {
                        Array(4) { i ->
                            PointF(
                                dx + detectedNormalized[i].x * bitmapWidth * scale,
                                dy + detectedNormalized[i].y * bitmapHeight * scale
                            )
                        }
                    } else {
                        // Default square if detection fails
                        Array(4) { i ->
                            when(i) {
                                0 -> PointF(dx + bitmapWidth * scale * 0.2f, dy + bitmapHeight * scale * 0.2f)
                                1 -> PointF(dx + bitmapWidth * scale * 0.8f, dy + bitmapHeight * scale * 0.2f)
                                2 -> PointF(dx + bitmapWidth * scale * 0.8f, dy + bitmapHeight * scale * 0.8f)
                                3 -> PointF(dx + bitmapWidth * scale * 0.2f, dy + bitmapHeight * scale * 0.8f)
                                else -> PointF(0f, 0f)
                            }
                        }
                    }
                    binding.overlayCrop.setInitialCorners(initialCorners)
                }
            }
        }
    }

    private fun confirmAndUpload() {
        val bitmap = sourceBitmap ?: return
        binding.pbCrop.visibility = View.VISIBLE
        binding.btnConfirmCrop.isEnabled = false

        lifecycleScope.launch(Dispatchers.Default) {
            try {
                // Get absolute coordinates from overlay
                val viewCorners = binding.overlayCrop.getCorners()
                
                // Convert back to normalized coordinates relative to the BITMAP
                val viewWidth = binding.ivCrop.width.toFloat()
                val viewHeight = binding.ivCrop.height.toFloat()
                val bitmapWidth = bitmap.width.toFloat()
                val bitmapHeight = bitmap.height.toFloat()
                val scale = Math.min(viewWidth / bitmapWidth, viewHeight / bitmapHeight)
                val dx = (viewWidth - bitmapWidth * scale) / 2f
                val dy = (viewHeight - bitmapHeight * scale) / 2f

                val normalizedCorners = Array(4) { i ->
                    PointF(
                        ((viewCorners[i].x - dx) / (bitmapWidth * scale)).coerceIn(0f, 1f),
                        ((viewCorners[i].y - dy) / (bitmapHeight * scale)).coerceIn(0f, 1f)
                    )
                }

                val cropped = DocumentScanner.processDocument(bitmap, normalizedCorners)
                
                val tempFile = File(cacheDir, "manual_upload_${System.currentTimeMillis()}.jpg")
                FileOutputStream(tempFile).use { out ->
                    cropped.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }

                val uploadRequest = OneTimeWorkRequestBuilder<PaperlessUploadWorker>()
                    .setInputData(workDataOf("file_path" to tempFile.absolutePath))
                    .addTag("paperless_upload")
                    .build()
                
                WorkManager.getInstance(this@CropActivity).enqueue(uploadRequest)

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CropActivity, getString(R.string.enqueued_ok), Toast.LENGTH_SHORT).show()
                    finish()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    binding.pbCrop.visibility = View.GONE
                    binding.btnConfirmCrop.isEnabled = true
                    Toast.makeText(this@CropActivity, getString(R.string.error_processing, e.message), Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
