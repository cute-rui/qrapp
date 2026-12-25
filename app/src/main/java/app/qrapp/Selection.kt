package app.qrapp

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.roundToInt

/** Coordinates persist as fractions of the visible image, including when the keyboard resizes it. */
class Selection(context: Context, private val image: Bitmap, private val fraction: RectF,
                private val changed: () -> Unit) : View(context) {
    private val displayed = RectF()
    private val crop = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var xEdge = 0
    private var yEdge = 0
    private var lastX = 0f
    private var lastY = 0f
    private val grip = context.dp(28).toFloat()

    init { contentDescription = "照片选区，拖动边角调整发送范围" }

    fun reset() {
        fraction.set(0f, 0f, 1f, 1f)
        changed()
        invalidate()
    }

    fun pixels(): Rect {
        val x = (fraction.left * image.width).roundToInt().coerceIn(0, image.width - 1)
        val y = (fraction.top * image.height).roundToInt().coerceIn(0, image.height - 1)
        return Rect(x, y, (fraction.right * image.width).roundToInt().coerceIn(x + 1, image.width),
            (fraction.bottom * image.height).roundToInt().coerceIn(y + 1, image.height))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val scale = maxOf(.001f, minOf((w - grip) / image.width, (h - grip) / image.height))
        val x = (w - scale * image.width) / 2
        val y = (h - scale * image.height) / 2
        displayed.set(x, y, w - x, h - y)
    }

    override fun onDraw(c: Canvas) {
        if (displayed.isEmpty) return
        val d = displayed
        crop.set(d.left + fraction.left * d.width(), d.top + fraction.top * d.height(),
            d.left + fraction.right * d.width(), d.top + fraction.bottom * d.height())
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL
        c.drawBitmap(image, null, d, paint)
        c.save()
        c.clipRect(d)
        c.clipOutRect(crop)
        c.drawColor(0xAD000000.toInt())
        c.restore()
        paint.color = Mint
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = context.dp(2).toFloat()
        c.drawRect(crop, paint)
        paint.style = Paint.Style.FILL
        for (x in listOf(crop.left, crop.right)) {
            for (y in listOf(crop.top, crop.bottom)) c.drawCircle(x, y, grip * .23f, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || displayed.isEmpty) return false
        val x = event.x
        val y = event.y
        fun edge(v: Float, first: Float, second: Float) = when {
            abs(v - first) < grip && abs(v - first) < abs(v - second) -> -1
            abs(v - second) < grip -> 1
            else -> 0
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                xEdge = edge(x, crop.left, crop.right)
                yEdge = edge(y, crop.top, crop.bottom)
                if (xEdge == 0 && yEdge == 0 && !crop.contains(x, y)) return false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (x - lastX) / displayed.width()
                val dy = (y - lastY) / displayed.height()
                val r = fraction
                if (xEdge == 0 && yEdge == 0) {
                    r.offset(dx.coerceIn(-r.left, maxOf(-r.left, 1f - r.right)),
                        dy.coerceIn(-r.top, maxOf(-r.top, 1f - r.bottom)))
                } else {
                    when (xEdge) {
                        -1 -> r.left = (r.left + dx).coerceIn(0f, maxOf(0f, r.right - .08f))
                        1 -> r.right = (r.right + dx).coerceIn(minOf(1f, r.left + .08f), 1f)
                    }
                    when (yEdge) {
                        -1 -> r.top = (r.top + dy).coerceIn(0f, maxOf(0f, r.bottom - .08f))
                        1 -> r.bottom = (r.bottom + dy).coerceIn(minOf(1f, r.top + .08f), 1f)
                    }
                }
                changed()
                invalidate()
            }
            MotionEvent.ACTION_UP -> performClick()
        }
        lastX = x
        lastY = y
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
