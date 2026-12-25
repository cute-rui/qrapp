package app.qrapp

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VisionTest {
    private val config = VisionSettings("https://vision.invalid/v1/chat/completions", "vision-model", "demo-key")
    private val jpg = byteArrayOf(-1, -40, -1, -39)

    @Test fun translationAndFollowup() = runBlocking {
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            assertEquals("POST", req.method)
            assertEquals("Bearer demo-key", req.header("Authorization"))
            val body = Buffer().also { req.body!!.writeTo(it) }.readUtf8()
            assertFalse(body.contains("demo-key"))
            val json = JSONObject(body)
            assertEquals("vision-model", json.getString("model"))
            val messages = json.getJSONArray("messages")
            val parts = messages.getJSONObject(messages.length() - 1).getJSONArray("content")
            val image = parts.getJSONObject(0).getJSONObject("image_url").getString("url")
            assertEquals("data:image/jpeg;base64,/9j/2Q==", image)
            val question = parts.getJSONObject(1).getString("text")
            if (requests++ == 0) {
                assertTrue(question.contains("日语"))
                assertEquals(2, messages.length())
            } else {
                assertEquals("什么颜色？", question)
                assertEquals(8, messages.length())
                assertEquals("Q3", messages.getJSONObject(1).getString("content"))
                assertEquals("A5", messages.getJSONObject(6).getString("content"))
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"choices":[{"message":{"content":" 白色 "}}]}""".toResponseBody()).build()
        }.build()
        val vision = Vision(client)
        val turns = (1..5).map { Turn("Q$it", "A$it") }
        for (task in listOf(Task.Translate("日语"), Task.Ask("什么颜色？", turns))) {
            assertEquals("白色", vision.submit(vision.buildRequest(config, jpg, task)))
        }
        assertEquals(2, requests)
    }

    @Test fun rejectsInvalidProfilesAndDoesNotDisplayServerPayloads() {
        for (url in listOf("http://plain.test/v1", "https://host/v1?secret=key", "https://foo:pwd@host/v1")) {
            assertFalse(VisionSettings(url, "model", "demo-key").valid())
        }
        assertFalse(VisionSettings().valid())
        val vision = Vision()
        for (code in listOf(200, 302, 401, 403, 413, 429, 500)) {
            val error = assertThrows(VisionFailure::class.java) { vision.parse(code, "secret") }
            assertFalse(error.detail.contains("secret"))
        }
    }
}
