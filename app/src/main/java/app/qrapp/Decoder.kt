package app.qrapp

import android.graphics.*
import androidx.camera.core.ImageProxy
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

    private var negative: Bitmap? = null
    private var row = IntArray(0)

    // Only run after a difficult frame misses. Reuse the buffer and skip low-contrast scenes.
    private fun invertedFrame(frame: ImageProxy): Code? {
        val plane = frame.planes[0]
        val buffer = plane.buffer
        val w = frame.width
        val h = frame.height
        if (plane.pixelStride != 1) return null
        var dark = 0
        var bright = 0
        for (y in 0 until h step 24) for (x in 0 until w step 24) {
            val value = buffer.get(y * plane.rowStride + x).toInt() and 255
            if (value < 110) dark++
            if (value > 155) bright++
        }
        if (dark < 20 || bright < 10) return null
        val bitmap = negative?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { negative = it }
        if (row.size < w) row = IntArray(w)
        for (y in 0 until h) {
            val base = y * plane.rowStride
            for (x in 0 until w) {
                val v = 255 - (buffer.get(base + x).toInt() and 255)
                row[x] = Color.rgb(v, v, v)
            }
            bitmap.setPixels(row, 0, w, 0, y, w, 1)
        }
        return closest(reader.read(bitmap), w, h)
    }

    fun frame(frame: ImageProxy, thorough: Boolean): Code? {
        tune(thorough)
        val rotated = frame.imageInfo.rotationDegrees % 180 != 0
        val crop = frame.cropRect
        val normal = if (rotated) closest(reader.read(frame), crop.height(), crop.width())
        else closest(reader.read(frame), crop.width(), crop.height())
        return normal ?: if (thorough) invertedFrame(frame) else null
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
