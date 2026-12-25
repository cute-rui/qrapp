package app.qrapp

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.*
import org.junit.Test

class DecoderTest {
    private val decoder = Decoder()

    @Test fun offlineCorpus() {
        val samples = listOf(
            BarcodeFormat.QR_CODE to "你好，离线识别 / 123",
            BarcodeFormat.CODE_128 to "ORDER-0421",
            BarcodeFormat.EAN_13 to "5901234123457",
            BarcodeFormat.EAN_8 to "96385074",
            BarcodeFormat.CODE_39 to "CAMERA",
            BarcodeFormat.CODE_93 to "01234567",
            BarcodeFormat.ITF to "1234567890",
        )
        var count = 0
        var elapsed = 0L
        for ((format, value) in samples) {
            val bits = MultiFormatWriter().encode(value, format, 720, 480,
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
            for (inverse in listOf(false, true)) {
                val image = Bitmap.createBitmap(bits.width, bits.height, Bitmap.Config.ARGB_8888)
                image.setPixels(IntArray(bits.width * bits.height) {
                    if (bits[it % bits.width, it / bits.width] xor inverse) Color.BLACK else Color.WHITE
                }, 0, bits.width, 0, 0, bits.width, bits.height)
                for (angle in listOf(0f, 90f)) {
                    val frame = Bitmap.createBitmap(image, 0, 0, image.width, image.height,
                        Matrix().apply { setRotate(angle) }, false)
                    val start = SystemClock.elapsedRealtimeNanos()
                    val code = decoder.photo(frame)
                    elapsed += SystemClock.elapsedRealtimeNanos() - start
                    assertEquals("$format inverted=$inverse rotation=$angle", value, code?.text)
                    count++
                    if (frame !== image) frame.recycle()
                }
                image.recycle()
            }
        }
        Log.i("QRappTest", "correct=$count meanDecodeMicros=" + elapsed / count / 1000)
    }

    @Test fun noCodeInBlankFrame() {
        assertNull(decoder.photo(Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)))
    }
}
