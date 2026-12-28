package com.maestro.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Display
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.maestro.app.BuildConfig
import com.maestro.app.gesture.FaceSignals
import java.util.concurrent.Executors

/** Runs the front camera while this is on screen and reports the player's face for every frame. */
@Composable
fun FaceCameraEffect(onFace: (FaceSignals?, Long) -> Unit, onUnavailable: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val camera = FaceCamera(context.applicationContext, owner, onFace, onUnavailable)
        camera.start()
        onDispose(camera::stop)
    }
}

private class FaceCamera(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val onFace: (FaceSignals?, Long) -> Unit,
    private val onUnavailable: () -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var stopped = false

    // The activity stays through rotation, so the camera has to be told which way is up now.
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val rotation = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (id == Display.DEFAULT_DISPLAY) analysis?.targetRotation = displays.getDisplay(id).rotation
        }
    }

    // Both belong to the analysis thread.
    private var reader: FaceReader? = null
    private var frame: Bitmap? = null
    private var failed = false

    fun start() {
        displays.registerDisplayListener(rotation, Handler(Looper.getMainLooper()))
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (stopped) return@addListener
            try {
                bind(future.get())
            } catch (e: Exception) {
                Log.w(TAG, "No usable camera", e)
                onUnavailable()
            }
        }, mainExecutor)
    }

    fun stop() {
        stopped = true
        displays.unregisterDisplayListener(rotation)
        analysis?.let { provider?.unbind(it) }
        executor.execute {
            reader?.close()
            reader = null
        }
        executor.shutdown()
    }

    private fun bind(provider: ProcessCameraProvider) {
        val selector = when {
            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
            // Emulators can only show a face to their back camera.
            BuildConfig.DEBUG -> CameraSelector.DEFAULT_BACK_CAMERA
            else -> throw IllegalStateException("no front camera")
        }
        val builder = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setOutputImageRotationEnabled(true)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO))
                    .setResolutionStrategy(ResolutionStrategy(FRAME_SIZE, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build()
            )
        frameRate(provider.getCameraInfo(selector))?.let { holdFrameRate(builder, it) }
        val analysis = builder.setTargetRotation(displays.getDisplay(Display.DEFAULT_DISPLAY).rotation).build()
        analysis.setAnalyzer(executor, ::analyze)
        provider.bindToLifecycle(owner, selector, analysis)
        this.provider = provider
        this.analysis = analysis
    }

    /** A steady 30 frames a second if the camera has it: left alone, it slows down in dim rooms and quick movements get lost. */
    private fun frameRate(info: CameraInfo): Range<Int>? =
        info.supportedFrameRateRanges.filter { it.upper == FRAMES_PER_SECOND }.maxByOrNull { it.lower }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun holdFrameRate(builder: ImageAnalysis.Builder, range: Range<Int>) {
        Camera2Interop.Extender(builder).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range)
    }

    private fun analyze(image: ImageProxy) {
        image.use {
            if (failed) return
            try {
                val reader = reader ?: FaceReader(context).also { made -> reader = made }
                onFace(reader.read(bitmap(it)), it.imageInfo.timestamp / 1_000_000)
            } catch (e: Throwable) {
                // Whatever is wrong with the face model, the score has to stay on the stand.
                Log.e(TAG, "Can't read faces", e)
                failed = true
                mainExecutor.execute(onUnavailable)
            }
        }
    }

    /** The frame as a bitmap, reusing one buffer. */
    private fun bitmap(image: ImageProxy): Bitmap {
        val plane = image.planes[0]
        if (plane.rowStride != image.width * plane.pixelStride) return image.toBitmap()
        val target = frame?.takeIf { it.width == image.width && it.height == image.height }
            ?: Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { frame = it }
        plane.buffer.rewind()
        target.copyPixelsFromBuffer(plane.buffer)
        return target
    }

    private companion object {
        const val TAG = "Amadeus.Camera"
        const val FRAMES_PER_SECOND = 30
        val FRAME_SIZE = Size(960, 720)
    }
}
