package app.qrapp

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Real model inference runs only in the manual GitHub Actions job. */
class LiveVisionTest {
    @Test fun realVisionOnSyntheticSign() = runBlocking {
        val path = System.getenv("QRAPP_CARD")
        assumeTrue(!path.isNullOrBlank())
        val jpg = java.io.File(path!!).readBytes()
        val config = VisionSettings("https://vision.invalid/v1/chat/completions",
            "Qwen3-VL-2B-Instruct", "fixture-only")
        // Only this JVM test can route a request to the isolated CI loopback server.
        val client = OkHttpClient.Builder().readTimeout(90, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                check(request.url.host == "vision.invalid")
                val url = request.url.newBuilder().scheme("http").host("127.0.0.1").port(8091).build()
                chain.proceed(request.newBuilder().url(url).build())
            }.build()
        val vision = Vision(client)
        val translation = vision.submit(vision.buildRequest(config, jpg, Task.Translate("简体中文")))
        println("Translation: $translation")
        val response = vision.submit(vision.buildRequest(config, jpg,
            Task.Ask("左边的图形是什么颜色？只用一个中文颜色词回答。", emptyList())))
        println("Answer: $response")
        assertTrue(translation.contains("站") && translation.contains("出口") && translation.contains("73"))
        assertTrue(response.contains("蓝"))
    }
}
