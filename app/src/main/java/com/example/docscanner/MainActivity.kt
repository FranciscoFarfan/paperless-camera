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
import androidx.lifecycle.lifecycleScope
import com.example.docscanner.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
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
                            val savedPath = StorageUtils.saveBitmapToDocuments(this@MainActivity, croppedBitmap)

                            withContext(Dispatchers.Main) {
                                binding.overlayProcessing.visibility = View.GONE
                                Toast.makeText(
                                    this@MainActivity,
                                    getString(R.string.document_saved, savedPath),
                                    Toast.LENGTH_LONG
                                ).show()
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
