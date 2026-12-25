package app.qrapp

import android.graphics.ImageFormat
import android.graphics.Rect
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy
import java.nio.ByteBuffer

/** Feed the real native Y-buffer path, including row padding and sensor rotation. */
class FrameTest {
    private inline fun <reified T> proxy(crossinline method: (String) -> Any): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, call, _ ->
            method(call.name)
        } as T

    private fun frame(format: BarcodeFormat, value: String, invert: Boolean, rotation: Int): ImageProxy {
        val w = 1280
        val h = 720
        val stride = w + 16
        val bits = MultiFormatWriter().encode(value, format, 640, 480)
        val pixels = ByteBuffer.allocateDirect(stride * h)
        for (y in 0 until h) for (x in 0 until w) {
            val black = x in 320 until 960 && y in 120 until 600 && bits[x - 320, y - 120]
            val brightness = if (black xor invert) 24 else 218
            pixels.put(y * stride + x, (brightness + ((x * 17 + y * 7) % 20)).toByte())
        }
        val plane = proxy<ImageProxy.PlaneProxy> {
            when (it) {
                "getPixelStride" -> 1
                "getRowStride" -> stride
                "getBuffer" -> pixels
                else -> error(it)
            }
        }
        val info = proxy<ImageInfo> { if (it == "getRotationDegrees") rotation else error(it) }
        return proxy<ImageProxy> {
            when (it) {
                "getWidth" -> w
                "getHeight" -> h
                "getPlanes" -> arrayOf(plane)
                "getFormat" -> ImageFormat.YUV_420_888
                "getCropRect" -> Rect(0, 0, w, h)
                "getImageInfo" -> info
                else -> error(it)
            }
        }
    }

    @Test fun paddedAndRotatedYuvFrames() {
        val decoder = Decoder()
        val samples = listOf(BarcodeFormat.QR_CODE to "QRapp", BarcodeFormat.CODE_128 to "A-8765",
            BarcodeFormat.EAN_13 to "5901234123457")
        for ((format, text) in samples) {
            for (negative in listOf(false, true)) for (rotation in listOf(0, 90, 180, 270)) {
                val image = frame(format, text, negative, rotation)
                val gate = ScanGate()
                var result: Code? = null
                for (i in 0..4) {
                    val time = i * 120L
                    if (gate.admits(time)) {
                        result = gate.confirm(decoder.frame(image, gate.thorough), time)
                        if (result != null) break
                    }
                }
                assertEquals("$format inverted=$negative rotation=$rotation", text, result?.text)
            }
        }
    }
}
