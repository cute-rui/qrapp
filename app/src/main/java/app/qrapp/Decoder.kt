package app.qrapp

import android.graphics.*
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import zxingcpp.BarcodeReader
import zxingcpp.BarcodeReader.Format

/** One instance per worker. Read directly from a camera's luminance buffer. */
class Decoder {
    private val reader = BarcodeReader(BarcodeReader.Options(
        formats = setOf(
            Format.QR_CODE, Format.MICRO_QR_CODE, Format.EAN_8, Format.EAN_13,
            Format.UPC_A, Format.UPC_E, Format.CODE_128, Format.CODE_39,
            Format.CODE_93, Format.ITF, Format.CODABAR, Format.DATA_MATRIX, Format.PDF_417,
        ),
        minLineCount = 3,
        tryRotate = true,
        maxNumberOfSymbols = 6,
        textMode = BarcodeReader.TextMode.PLAIN,
    ))

    private fun tune(thorough: Boolean) {
        reader.options.apply {
            tryHarder = thorough
            tryInvert = thorough
            tryDownscale = thorough
        }
    }

    fun photo(bitmap: Bitmap): Code? {
        tune(true)
        return closest(reader.read(bitmap), bitmap.width, bitmap.height)
            ?: inverted(bitmap)
    }

    // Native tryInvert covers matrix codes, but not every 1D reader.
    private fun inverted(source: Bitmap): Code? {
        val copy = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        return try {
            val paint = Paint().apply {
                colorFilter = ColorMatrixColorFilter(floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            Canvas(copy).drawBitmap(source, 0f, 0f, paint)
            closest(reader.read(copy), copy.width, copy.height)
        } finally { copy.recycle() }
    }

    private var negative: ByteBuffer? = null
    internal val scratchBytes get() = negative?.capacity() ?: 0

    // Keep the camera buffer read-only. A negative needs one byte per pixel, never a full RGB image.
    private fun invertedFrame(frame: ImageProxy): ImageProxy? {
        val plane = frame.planes[0]
        if (plane.pixelStride != 1) return null
        val crop = frame.cropRect
        val w = crop.width()
        val h = crop.height()
        val buffer = plane.buffer.duplicate().order(ByteOrder.nativeOrder())
        val stride = plane.rowStride
        var low = 255
        var high = 0
        // Relative contrast also admits a bright label under weak illumination.
        for (y in crop.top until crop.bottom step 23) for (x in crop.left until crop.right step 23) {
            val value = buffer.get(y * stride + x).toInt() and 255
            low = minOf(low, value)
            high = maxOf(high, value)
        }
        if (high - low < 32) return null
        val pixels = negative?.takeIf { it.capacity() >= w * h }
            ?: ByteBuffer.allocateDirect(w * h).order(ByteOrder.nativeOrder()).also { negative = it }
        for (y in 0 until h) {
            val src = (y + crop.top) * stride + crop.left
            val dst = y * w
            var x = 0
            while (x <= w - 8) {
                pixels.putLong(dst + x, buffer.getLong(src + x).inv())
                x += 8
            }
            while (x < w) {
                pixels.put(dst + x, buffer.get(src + x).toInt().inv().toByte())
                x++
            }
        }
        // The native reader consumes only Y, the stride, the crop and the original rotation.
        val yPlane = object : ImageProxy.PlaneProxy by plane {
            override fun getBuffer() = pixels
            override fun getRowStride() = w
        }
        val area = Rect(0, 0, w, h)
        return object : ImageProxy by frame {
            override fun getPlanes() = arrayOf<ImageProxy.PlaneProxy>(yPlane)
            override fun getWidth() = w
            override fun getHeight() = h
            override fun getCropRect() = area
        }
    }

    fun frame(frame: ImageProxy, thorough: Boolean): Code? {
        tune(thorough)
        val rotated = frame.imageInfo.rotationDegrees % 180 != 0
        val crop = frame.cropRect
        val width = if (rotated) crop.height() else crop.width()
        val height = if (rotated) crop.width() else crop.height()
        val normal = closest(reader.read(frame), width, height)
        if (normal != null || !thorough) return normal
        val inverted = invertedFrame(frame) ?: return null
        reader.options.tryInvert = false
        return closest(reader.read(inverted), width, height)
    }

    private fun closest(results: List<BarcodeReader.Result>, w: Int, h: Int): Code? {
        val item = results.filter { it.error == null && !it.text.isNullOrBlank() }.minByOrNull {
            val p = it.position
            val x = p.topLeft.x + p.bottomRight.x - w
            val y = p.topLeft.y + p.bottomRight.y - h
            x * x + y * y
        } ?: return null
        return Code(item.format.name.replace('_', ' '), item.text!!)
    }
}
