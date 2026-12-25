package app.qrapp

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Runs only in the manual integration job. The generated image is the entire fixture. */
class LiveVisionTest {
    @Test fun realVisionOnSyntheticSign() = runBlocking {
        val token = System.getenv("QRAPP_TEST_TOKEN")
        assumeTrue(!token.isNullOrEmpty())
        val jpg = java.io.File(System.getenv("QRAPP_CARD")!!).readBytes()
        val config = VisionSettings("https://models.github.ai/inference/chat/completions",
            "openai/gpt-4.1-mini", token!!)
        val vision = Vision()
        val translation = vision.submit(vision.buildRequest(config, jpg, Task.Translate("简体中文")))
        println("Translation: $translation")
        val response = vision.submit(vision.buildRequest(config, jpg,
            Task.Ask("左边的图形是什么颜色？只用一个中文颜色词回答。", emptyList())))
        println("Answer: $response")
        assertTrue(translation.contains("站") && translation.contains("出口") && translation.contains("73"))
        assertTrue(response.contains("蓝"))
    }
}
