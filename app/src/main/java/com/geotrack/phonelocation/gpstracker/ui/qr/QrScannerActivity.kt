package com.geotrack.phonelocation.gpstracker.ui.qr

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.ads.AdsManager
import com.geotrack.phonelocation.gpstracker.databinding.ActivityQrScannerBinding
import com.geotrack.phonelocation.gpstracker.util.LocaleHelper
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Built-in CameraX + ZXing QR code scanner.
 * Works immediately on every Android device (including sideloaded debug APKs & emulators)
 * without waiting for Google Play Services optional `barcode_ui` module downloads.
 */
class QrScannerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQrScannerBinding
    private lateinit var cameraExecutor: ExecutorService

    private var activeCamera: Camera? = null
    private var torchEnabled: Boolean = false
    private var laserAnimator: ObjectAnimator? = null
    private var lastCameraPromptLaunchMs: Long = 0L
    private var cameraPermissionPermanentlyDenied: Boolean = false
    private var frameCounter: Int = 0
    private val resultDelivered = AtomicBoolean(false)

    private val qrHints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8"
    )

    private val readerThreadLocal = object : ThreadLocal<MultiFormatReader>() {
        override fun initialValue(): MultiFormatReader {
            return MultiFormatReader().apply { setHints(qrHints) }
        }
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPermissionPermanentlyDenied = false
            binding.llCameraFallback.visibility = View.GONE
            binding.flScanFrame.visibility = View.VISIBLE
            startCameraPreview()
        } else {
            val canAskAgain = ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.CAMERA
            )
            val elapsedMs = SystemClock.elapsedRealtime() - lastCameraPromptLaunchMs
            cameraPermissionPermanentlyDenied = !canAskAgain && elapsedMs < 350L
            showPermissionFallback(openSettings = !canAskAgain)
        }
    }

    private val pickGalleryQrLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) decodeQrFromGalleryUri(uri)
    }

    private val fallbackGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) decodeQrFromGalleryUri(uri)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocaleHelper.applySavedLocale(this)
        binding = ActivityQrScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        cameraExecutor = Executors.newSingleThreadExecutor()
        setupEdgeToEdgeInsets()
        bindControls()

        if (hasCameraPermission()) {
            startCameraPreview()
        } else {
            requestCameraPermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (binding.flScanFrame.visibility == View.VISIBLE) {
            startLaserAnimation()
        }
        if (hasCameraPermission() && activeCamera == null && binding.llCameraFallback.visibility == View.VISIBLE) {
            binding.llCameraFallback.visibility = View.GONE
            binding.flScanFrame.visibility = View.VISIBLE
            startCameraPreview()
        }
    }

    override fun onPause() {
        stopLaserAnimation()
        super.onPause()
    }

    override fun onDestroy() {
        stopLaserAnimation()
        activeCamera = null
        if (::cameraExecutor.isInitialized) {
            cameraExecutor.shutdown()
        }
        super.onDestroy()
    }

    private fun setupEdgeToEdgeInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        val dp14 = (14 * resources.displayMetrics.density).toInt()
        val dp28 = (28 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootQrScanner) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            (binding.llQrTopBar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = sysBars.top + dp14
                binding.llQrTopBar.layoutParams = lp
            }
            (binding.llQrBottomBar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.bottomMargin = sysBars.bottom + dp28
                binding.llQrBottomBar.layoutParams = lp
            }
            insets
        }
    }

    private fun bindControls() {
        binding.btnQrBack.setOnClickListener {
            setResult(RESULT_CANCELED)
            finish()
        }

        binding.btnQrTorch.setOnClickListener {
            val cam = activeCamera ?: return@setOnClickListener
            if (!cam.cameraInfo.hasFlashUnit()) return@setOnClickListener
            torchEnabled = !torchEnabled
            runCatching { cam.cameraControl.enableTorch(torchEnabled) }
            binding.ivQrTorch.setImageResource(
                if (torchEnabled) R.drawable.ic_flash_on else R.drawable.ic_flash_off
            )
        }

        binding.btnQrPickGallery.setOnClickListener {
            AdsManager.disableAOA()
            try {
                pickGalleryQrLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            } catch (_: Exception) {
                runCatching {
                    fallbackGalleryLauncher.launch("image/*")
                }.onFailure {
                    Toast.makeText(this, getString(R.string.qr_no_code_in_image), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestCameraPermission() {
        lastCameraPromptLaunchMs = SystemClock.elapsedRealtime()
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun showPermissionFallback(openSettings: Boolean) {
        stopLaserAnimation()
        binding.flScanFrame.visibility = View.GONE
        binding.btnQrTorch.visibility = View.INVISIBLE
        binding.llCameraFallback.visibility = View.VISIBLE
        binding.tvCameraFallbackMsg.text = getString(R.string.qr_perm_denied_msg)
        binding.btnCameraFallbackAction.text = getString(
            if (openSettings || cameraPermissionPermanentlyDenied) R.string.perm_open_settings
            else R.string.perm_allow_btn
        )
        binding.btnCameraFallbackAction.setOnClickListener {
            if (openSettings || cameraPermissionPermanentlyDenied) {
                AdsManager.disableAOA()
                runCatching {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", packageName, null)
                        }
                    )
                }
            } else {
                requestCameraPermission()
            }
        }
    }

    private fun showCameraUnavailableFallback() {
        stopLaserAnimation()
        binding.flScanFrame.visibility = View.GONE
        binding.btnQrTorch.visibility = View.INVISIBLE
        binding.llCameraFallback.visibility = View.VISIBLE
        binding.tvCameraFallbackMsg.text = getString(R.string.qr_camera_unavailable)
        binding.btnCameraFallbackAction.text = getString(R.string.qr_scanner_gallery)
        binding.btnCameraFallbackAction.setOnClickListener {
            binding.btnQrPickGallery.performClick()
        }
    }

    private fun startCameraPreview() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (isFinishing || isDestroyed) return@addListener
            runCatching {
                val cameraProvider = providerFuture.get()
                val selector = when {
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> {
                        showCameraUnavailableFallback()
                        return@addListener
                    }
                }

                val preview = Preview.Builder()
                    .build()
                    .also { it.surfaceProvider = binding.previewViewQr.surfaceProvider }

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                    .also { it.setAnalyzer(cameraExecutor, ::analyzeCameraFrame) }

                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(this, selector, preview, analysis)
                activeCamera = camera
                binding.btnQrTorch.visibility = if (camera.cameraInfo.hasFlashUnit()) View.VISIBLE else View.INVISIBLE
                binding.flScanFrame.visibility = View.VISIBLE
                binding.llCameraFallback.visibility = View.GONE
                startLaserAnimation()
            }.onFailure { err ->
                Log.e(TAG, "Failed to bind CameraX QR scanner", err)
                showCameraUnavailableFallback()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeCameraFrame(imageProxy: ImageProxy) {
        try {
            if (resultDelivered.get()) return
            val yPlane = imageProxy.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)

            val width = imageProxy.width
            val height = imageProxy.height
            val rowStride = yPlane.rowStride.coerceAtLeast(width)
            if (bytes.size < rowStride * (height - 1) + width) return

            val source = PlanarYUVLuminanceSource(
                bytes,
                rowStride,
                height,
                0,
                0,
                width,
                height,
                false
            )
            val tryInverted = (frameCounter++ % 4 == 0)
            val decoded = decodeLuminanceSource(source, tryInverted)
            if (!decoded.isNullOrBlank()) {
                deliverScannedValue(decoded)
            }
        } catch (_: Exception) {
            // Ignore malformed single frame and continue scanning next frame
        } finally {
            imageProxy.close()
        }
    }

    private fun decodeQrFromGalleryUri(uri: Uri) {
        lifecycleScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    val bitmap = loadScaledBitmap(uri, maxDim = 1024) ?: return@runCatching null
                    val width = bitmap.width
                    val height = bitmap.height
                    val pixels = IntArray(width * height)
                    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                    bitmap.recycle()
                    decodeLuminanceSource(RGBLuminanceSource(width, height, pixels), tryInverted = true)
                }.getOrNull()
            }
            if (isFinishing || isDestroyed) return@launch
            if (!decoded.isNullOrBlank()) {
                deliverScannedValue(decoded)
            } else {
                Toast.makeText(this@QrScannerActivity, getString(R.string.qr_no_code_in_image), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun loadScaledBitmap(uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sample = 1
        while ((rawW / sample) > maxDim || (rawH / sample) > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun decodeLuminanceSource(source: LuminanceSource, tryInverted: Boolean): String? {
        val reader = readerThreadLocal.get() ?: return null
        val candidates = if (tryInverted) listOf(source, source.invert()) else listOf(source)
        for (src in candidates) {
            // 1. HybridBinarizer (best for normal sharp QR codes)
            try {
                val res = reader.decodeWithState(BinaryBitmap(HybridBinarizer(src)))
                if (!res.text.isNullOrBlank()) return res.text
            } catch (_: NotFoundException) {
            } finally {
                reader.reset()
            }
            // 2. GlobalHistogramBinarizer (better for glossy screens / low-contrast frames)
            try {
                val res = reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(src)))
                if (!res.text.isNullOrBlank()) return res.text
            } catch (_: NotFoundException) {
            } finally {
                reader.reset()
            }
        }
        return null
    }

    private fun deliverScannedValue(rawValue: String) {
        if (!resultDelivered.compareAndSet(false, true)) return
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            setResult(
                RESULT_OK,
                Intent().putExtra(EXTRA_QR_RAW_VALUE, rawValue)
            )
            finish()
        }
    }

    private fun startLaserAnimation() {
        stopLaserAnimation()
        val travelPx = (220f * resources.displayMetrics.density)
        laserAnimator = ObjectAnimator.ofFloat(binding.vScanLaser, View.TRANSLATION_Y, 0f, travelPx).apply {
            duration = 1_850L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = LinearInterpolator()
            start()
        }
    }

    private fun stopLaserAnimation() {
        laserAnimator?.cancel()
        laserAnimator = null
    }

    companion object {
        private const val TAG = "QrScannerActivity"
        const val EXTRA_QR_RAW_VALUE = "extra_qr_raw_value"
    }
}
