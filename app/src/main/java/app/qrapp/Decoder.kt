package app.qrapp

import android.graphics.Bitmap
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
    }

    fun frame(frame: ImageProxy, thorough: Boolean): Code? {
        tune(thorough)
        val rotated = frame.imageInfo.rotationDegrees % 180 != 0
        val crop = frame.cropRect
        return if (rotated) closest(reader.read(frame), crop.height(), crop.width())
        else closest(reader.read(frame), crop.width(), crop.height())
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
