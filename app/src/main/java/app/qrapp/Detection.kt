package app.qrapp

data class Code(val format: String, val text: String)

/** Only two consecutive matching observations in the same scan session can trigger a result. */
class ScanGate {
    private var last: Code? = null
    private var lastTime = 0L
    private var frames = 0
    private var nextFrame = 0L

    fun admits(now: Long): Boolean {
        if (now < nextFrame) return false
        nextFrame = now + 110L
        frames++
        return true
    }

    val thorough get() = frames % 4 == 0 || last != null

    fun confirm(code: Code?, now: Long): Code? {
        val accepted = code != null && code == last && now - lastTime in 0..900
        last = code
        lastTime = now
        return if (accepted) code else null
    }
}
