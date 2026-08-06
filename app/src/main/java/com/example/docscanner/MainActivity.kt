package com.example.docscanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.os.Bundle
import android.util.Log
import android.util.Size
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.docscanner.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var settings: PaperlessSettings
    @Volatile private var latestCorners: Array<PointF>? = null
    private var smoothedCorners: Array<PointF>? = null
    private var missingFramesCount = 0

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                startCamera()
            } else {
                Toast.makeText(this, getString(R.string.camera_permission_required), Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.viewFinder.scaleType = PreviewView.ScaleType.FIT_CENTER

        if (OpenCVLoader.initLocal()) {
            Log.d(TAG, "OpenCV inicializado correctamente")
        } else {
            Log.e(TAG, "Error al inicializar OpenCV")
        }

        cameraExecutor = Executors.newSingleThreadExecutor()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        binding.btnCapture.setOnClickListener {
            takePhotoAndProcess()
        }

        binding.btnManualCapture.setOnClickListener {
            takePhotoForManualCrop()
        }

        binding.btnSettings.setOnClickListener {
            startActivity(android.content.Intent(this, SettingsActivity::class.java))
        }

        binding.btnGallery.setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        settings = PaperlessSettings(this)
        observeUploadQueue()
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            val intent = android.content.Intent(this, CropActivity::class.java)
            intent.putExtra("image_uri", it.toString())
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        checkPaperlessConnection()
    }

    private fun checkPaperlessConnection() {
        if (!settings.isValid) {
            updateConnectionStatus(false, getString(R.string.disconnected))
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val result = PaperlessClient.testConnection(settings.url, settings.token)
            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    updateConnectionStatus(true, getString(R.string.connected))
                } else {
                    updateConnectionStatus(false, getString(R.string.disconnected))
                }
            }
        }
    }

    private fun updateConnectionStatus(connected: Boolean, text: String) {
        binding.tvConnectionStatus.text = text
        val color = if (connected) {
            android.graphics.Color.GREEN
        } else {
            android.graphics.Color.RED
        }
        binding.viewConnectionIndicator.setBackgroundColor(color)
    }

    private fun observeUploadQueue() {
        WorkManager.getInstance(this).getWorkInfosByTagLiveData("paperless_upload")
            .observe(this, Observer { workInfos ->
                val runningCount = workInfos.count { it.state == WorkInfo.State.RUNNING }
                val enqueuedCount = workInfos.count { it.state == WorkInfo.State.ENQUEUED }
                
                if (runningCount > 0 || enqueuedCount > 0) {
                    binding.cardUploadStatus.visibility = View.VISIBLE
                    binding.tvUploadStatus.text = getString(R.string.upload_queue_status, enqueuedCount)
                } else {
                    binding.cardUploadStatus.visibility = View.GONE
                }
            })
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(binding.viewFinder.surfaceProvider)
                }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()

            val imageAnalyzer = ImageAnalysis.Builder()
                .setTargetResolution(Size(480, 640))
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        processFrameForOverlay(imageProxy)
                    }
                }

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageCapture, imageAnalyzer
                )
            } catch (exc: Exception) {
                Log.e(TAG, "Falló la vinculación de la cámara", exc)
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun processFrameForOverlay(imageProxy: ImageProxy) {
        try {
            val bitmap = imageProxyToBitmap(imageProxy)
            if (bitmap != null) {
                val detected = DocumentScanner.detectDocumentCorners(bitmap)
                val corners = smoothCorners(detected)
                latestCorners = corners

                runOnUiThread {
                    binding.overlayDocument.setCorners(corners)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error en procesamiento de frame para overlay", e)
        } finally {
            imageProxy.close()
        }
    }

    /**
     * Exponential Moving Average (EMA) filter to eliminate jitter and flickering.
     */
    private fun smoothCorners(newCorners: Array<PointF>?): Array<PointF>? {
        if (newCorners == null) {
            missingFramesCount++
            // Keep showing previous box for 5 frames to prevent rapid flickering
            return if (missingFramesCount < 5) smoothedCorners else null
        }

        missingFramesCount = 0
        val prev = smoothedCorners ?: run {
            smoothedCorners = newCorners
            return newCorners
        }

        // Apply smooth interpolation (alpha = 0.3)
        val alpha = 0.30f
        val smoothed = Array(4) { i ->
            PointF(
                prev[i].x * (1f - alpha) + newCorners[i].x * alpha,
                prev[i].y * (1f - alpha) + newCorners[i].y * alpha
            )
        }
        smoothedCorners = smoothed
        return smoothed
    }

    private fun takePhotoAndProcess() {
        val capture = imageCapture ?: return

        binding.overlayProcessing.visibility = View.VISIBLE

        capture.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(imageProxy: ImageProxy) {
                    val bitmap = imageProxyToBitmap(imageProxy)
                    imageProxy.close()

                    if (bitmap == null) {
                        binding.overlayProcessing.visibility = View.GONE
                        Toast.makeText(this@MainActivity, "Error al capturar la imagen", Toast.LENGTH_SHORT).show()
                        return
                    }

                    val capturedCorners = latestCorners

                    lifecycleScope.launch(Dispatchers.Default) {
                        try {
                            val croppedBitmap = DocumentScanner.processDocument(bitmap, capturedCorners)
                            
                            // Save to a temporary file for uploading
                            val tempFile = File(cacheDir, "upload_${System.currentTimeMillis()}.jpg")
                            FileOutputStream(tempFile).use { out ->
                                croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                            }

                            // Enqueue upload
                            val uploadRequest = OneTimeWorkRequestBuilder<PaperlessUploadWorker>()
                                .setInputData(workDataOf("file_path" to tempFile.absolutePath))
                                .addTag("paperless_upload")
                                .build()
                            
                            WorkManager.getInstance(this@MainActivity).enqueue(uploadRequest)

                            withContext(Dispatchers.Main) {
                                binding.overlayProcessing.visibility = View.GONE
                                if (!settings.isValid) {
                                    Toast.makeText(this@MainActivity, "Documento en cola. Configure las credenciales para subir.", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(this@MainActivity, "Documento capturado y en cola de subida", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error durante el procesamiento", e)
                            withContext(Dispatchers.Main) {
                                binding.overlayProcessing.visibility = View.GONE
                                Toast.makeText(
                                    this@MainActivity,
                                    getString(R.string.error_capturing, e.localizedMessage),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Error de captura de foto", exception)
                    binding.overlayProcessing.visibility = View.GONE
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.error_capturing, exception.message),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    private fun takePhotoForManualCrop() {
        val capture = imageCapture ?: return

        binding.overlayProcessing.visibility = View.VISIBLE

        capture.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(imageProxy: ImageProxy) {
                    val bitmap = imageProxyToBitmap(imageProxy)
                    imageProxy.close()

                    if (bitmap == null) {
                        binding.overlayProcessing.visibility = View.GONE
                        Toast.makeText(this@MainActivity, "Error al capturar la imagen", Toast.LENGTH_SHORT).show()
                        return
                    }

                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            val tempFile = File(cacheDir, "manual_crop_source_${System.currentTimeMillis()}.jpg")
                            FileOutputStream(tempFile).use { out ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
                            }
                            
                            val uri = android.net.Uri.fromFile(tempFile)

                            withContext(Dispatchers.Main) {
                                binding.overlayProcessing.visibility = View.GONE
                                val intent = android.content.Intent(this@MainActivity, CropActivity::class.java)
                                intent.putExtra("image_uri", uri.toString())
                                startActivity(intent)
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) {
                                binding.overlayProcessing.visibility = View.GONE
                                Toast.makeText(this@MainActivity, "Error al guardar imagen para edición", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    binding.overlayProcessing.visibility = View.GONE
                    Toast.makeText(this@MainActivity, "Error de captura: ${exception.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    @OptIn(ExperimentalGetImage::class)
    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
        return try {
            val bitmap = imageProxy.toBitmap()
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            if (rotationDegrees != 0) {
                val matrix = Matrix()
                matrix.postRotate(rotationDegrees.toFloat())
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            } else {
                bitmap
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error convirtiendo ImageProxy a Bitmap", e)
            null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }

    companion object {
        private const val TAG = "DocumentScannerApp"
    }
}
