package app.qrapp

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream

object Photos {
    fun read(resolver: ContentResolver, uri: Uri): Bitmap {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        fun stream() = requireNotNull(resolver.openInputStream(uri))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        stream().use { BitmapFactory.decodeStream(it, null, bounds) }
        val edge = maxOf(bounds.outWidth, bounds.outHeight)
        require(edge > 0 && edge <= 65536)
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (edge / options.inSampleSize > 3000 ||
            bounds.outWidth.toLong() * bounds.outHeight / options.inSampleSize / options.inSampleSize > 5_000_000) {
            options.inSampleSize *= 2
        }
        val exif = runCatching { stream().use { ExifInterface(it) } }.getOrNull()
        val decoded = requireNotNull(stream().use { BitmapFactory.decodeStream(it, null, options) })
        return rotate(decoded, exif?.rotationDegrees ?: 0, exif?.isFlipped == true)
    }

    fun rotate(source: Bitmap, degrees: Int, flip: Boolean = false): Bitmap {
        if (degrees == 0 && !flip) return source
        val matrix = Matrix().apply {
            if (flip) setScale(-1f, 1f)
            postRotate(degrees.toFloat())
        }
        val result = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (result !== source) source.recycle()
        return result
    }

    /** Re-encode only the selected pixels. No EXIF, filename or location leaves the phone. */
    fun forVision(source: Bitmap, area: Rect): ByteArray {
        require(!area.isEmpty && Rect(0, 0, source.width, source.height).contains(area))
        val scale = minOf(1f, 1600f / maxOf(area.width(), area.height()))
        val bitmap = Bitmap.createBitmap(source, area.left, area.top, area.width(), area.height(),
            Matrix().apply { setScale(scale, scale) }, true)
        return try {
            val output = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output))
            output.toByteArray()
        } finally {
            if (bitmap !== source) bitmap.recycle()
        }
    }
}
