package app.qrapp

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Size
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.activity.ComponentActivity
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.min

class CameraSession(
    private val host: ComponentActivity,
    private val preview: PreviewView,
    private val found: (Code) -> Unit,
    private val captured: (Bitmap) -> Unit,
    private val failed: (String) -> Unit,
    private val ready: (Boolean, Boolean) -> Unit,
) {
    private val main = ContextCompat.getMainExecutor(host)
    private val worker = Executors.newSingleThreadExecutor()
    private val decoder by lazy { Decoder() }
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var shutter: ImageCapture? = null
    @Volatile private var generation = 0
    private var taking = false

    init { attachGestures() }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachGestures() {
        val scale = ScaleGestureDetector(host, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val zoom = camera?.cameraInfo?.zoomState?.value ?: return false
                zoomTo(detector.scaleFactor * zoom.zoomRatio)
                return true
            }
        })
        var multi = false
        preview.setOnTouchListener { _, event ->
            scale.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_DOWN) multi = false
            if (event.pointerCount > 1) multi = true
            if (event.actionMasked == MotionEvent.ACTION_UP && !multi) {
                val point = preview.meteringPointFactory.createPoint(event.x, event.y)
                camera?.cameraControl?.startFocusAndMetering(
                    FocusMeteringAction.Builder(point).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                )
            }
            true
        }
    }

    fun zoomTo(ratio: Float) {
        val range = camera?.cameraInfo?.zoomState?.value ?: return
        camera?.cameraControl?.setZoomRatio(ratio.coerceIn(range.minZoomRatio, min(8f, range.maxZoomRatio)))
    }

    fun torch() {
        camera?.let { it.cameraControl.enableTorch(it.cameraInfo.torchState.value != TorchState.ON) }
    }

    fun stop() {
        generation++
        camera?.cameraInfo?.torchState?.removeObservers(host)
        camera?.cameraInfo?.zoomState?.removeObservers(host)
        camera?.cameraInfo?.cameraState?.removeObservers(host)
        provider?.unbindAll()
        camera = null
        shutter = null
        taking = false
    }

    fun close() {
        stop()
        worker.shutdown()
    }

    private fun resolution(width: Int, height: Int) = ResolutionSelector.Builder()
        .setAspectRatioStrategy(if (width * 9 == height * 16)
            AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
        else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .setResolutionStrategy(ResolutionStrategy(Size(width, height),
            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
        .build()

    fun start(scan: Boolean, onZoom: (Float) -> Unit) {
        stop()
        val session = generation
        val future = ProcessCameraProvider.getInstance(host)
        future.addListener({
            if (session != generation) return@addListener
            try {
                val source = future.get()
                provider = source
                val display = Preview.Builder().build().apply { setSurfaceProvider(preview.surfaceProvider) }
                val selector = if (source.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                    CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val task: UseCase = if (scan) {
                    val gate = ScanGate()
                    ImageAnalysis.Builder()
                        .setResolutionSelector(resolution(1280, 720))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build().apply {
                            setAnalyzer(worker) { image ->
                                try {
                                    val now = SystemClock.elapsedRealtime()
                                    if (session == generation && gate.admits(now)) {
                                        val match = decoder.frame(image, gate.thorough)
                                        gate.confirm(match, now)?.let { code ->
                                            main.execute { if (session == generation) found(code) }
                                        }
                                    }
                                } catch (_: Exception) {
                                    main.execute { if (session == generation) failed("无法读取画面，请重新打开相机") }
                                } finally {
                                    image.close()
                                }
                            }
                        }
                } else {
                    ImageCapture.Builder()
                        .setResolutionSelector(resolution(1920, 1440))
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build().also { shutter = it }
                }
                val bound = source.bindToLifecycle(host, selector, display, task)
                camera = bound
                bound.cameraInfo.zoomState.observe(host) { onZoom(it.zoomRatio) }
                bound.cameraInfo.torchState.observe(host) {
                    ready(bound.cameraInfo.hasFlashUnit(), it == TorchState.ON)
                }
                bound.cameraInfo.cameraState.observe(host) {
                    if (session == generation && it.error != null && it.type != CameraState.Type.OPEN) {
                        failed("相机暂时不可用，请关闭占用相机的应用后重试")
                    }
                }
            } catch (_: Exception) {
                failed("无法启动相机，也可以从相册选择图片")
            }
        }, main)
    }

    fun capture(): Boolean {
        val target = shutter ?: return false
        if (taking) return false
        taking = true
        val session = generation
        target.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bitmap = try {
                    Photos.rotate(image.toBitmap(), image.imageInfo.rotationDegrees)
                } catch (_: Exception) { null }
                finally { image.close() }
                main.execute {
                    if (session != generation) bitmap?.recycle()
                    else if (bitmap != null) captured(bitmap) else failed("拍照失败，请重试")
                }
            }

            override fun onError(exception: ImageCaptureException) {
                main.execute { if (session == generation) failed("拍照失败，请重试") }
            }
        })
        return true
    }
}
