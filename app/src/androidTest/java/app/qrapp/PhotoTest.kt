package app.qrapp

import android.graphics.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class PhotoTest {
    @Test fun sendOnlySelectedPixelsAndCapDimensions() {
        val bitmap = Bitmap.createBitmap(2500, 1200, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        val area = Rect(0, 0, 2000, 1000)
        Canvas(bitmap).drawRect(area, Paint().apply { color = Color.BLUE })
        val bytes = Photos.forVision(bitmap, area)
        val result = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(1600, result.width)
        assertEquals(800, result.height)
        assertTrue(Color.blue(result.getPixel(1598, 798)) > 230)
        assertFalse(bitmap.isRecycled)
        val rotated = Photos.rotate(result, 90)
        assertEquals(800, rotated.width)
        assertEquals(1600, rotated.height)
    }

    @Test fun modelProfileIsSealedAndCanBeCleared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SettingsStore(context)
        val profile = VisionSettings(key = "only-a-test-key")
        try {
            store.save(profile)
            val restored = store.load()
            assertEquals(profile.endpoint, restored.endpoint)
            assertEquals(profile.model, restored.model)
            assertEquals(profile.key, restored.key)
            val records = context.getSharedPreferences("vision", 0).all
            assertFalse(records.isEmpty())
            assertFalse(records.toString().contains(profile.key))
        } finally {
            store.clear()
        }
        assertFalse(store.load().valid())
    }
}
