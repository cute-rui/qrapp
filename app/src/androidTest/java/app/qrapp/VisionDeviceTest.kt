package app.qrapp

import android.graphics.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

/** Exercise Android's JSON and JPEG implementations, with the final network hop intercepted. */
class VisionDeviceTest {
    @Test fun selectedImageAndTextReachOnlyTheConfiguredEndpoint() = runBlocking {
        val photo = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        photo.eraseColor(Color.RED)
        Canvas(photo).drawRect(20f, 20f, 420f, 420f, Paint().apply { color = Color.GREEN })
        val bytes = Photos.forVision(photo, Rect(20, 20, 420, 420))
        val config = VisionSettings("https://vision.invalid/v1/chat/completions", "vision", "example")
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests.add(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"choices":[{"message":{"content":"绿色"}}]}""".toResponseBody()).build()
        }.build()
        val vision = Vision(client)
        for (task in listOf(Task.Translate("简体中文"), Task.Ask("什么颜色？", emptyList()))) {
            assertEquals("绿色", vision.submit(vision.buildRequest(config, bytes, task)))
        }
        assertEquals(2, requests.size)
        for ((i, request) in requests.withIndex()) {
            assertEquals(config.endpoint, request.url.toString())
            assertEquals("Bearer example", request.header("Authorization"))
            val json = JSONObject(Buffer().also { request.body!!.writeTo(it) }.readUtf8())
            val items = json.getJSONArray("messages").getJSONObject(1).getJSONArray("content")
            val uri = items.getJSONObject(0).getJSONObject("image_url").getString("url")
            val pixels = Base64.getDecoder().decode(uri.substringAfter(','))
            val crop = BitmapFactory.decodeByteArray(pixels, 0, pixels.size)
            assertEquals(400, crop.width)
            assertEquals(400, crop.height)
            assertTrue(Color.green(crop.getPixel(398, 398)) > 225)
            val question = items.getJSONObject(1).getString("text")
            assertTrue(question.contains(if (i == 0) "简体中文" else "什么颜色？"))
        }
    }
}
