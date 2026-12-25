package app.qrapp

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import kotlin.math.roundToInt

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
val Ink = Color.rgb(11, 17, 23)
val Panel = Color.rgb(26, 35, 43)
val Subtle = Color.rgb(172, 189, 196)
val Mint = Color.rgb(140, 244, 202)
val Frost = Color.rgb(246, 250, 250)

fun Context.dp(num: Int) = (num * resources.displayMetrics.density).roundToInt()

fun Context.round(fill: Int, radius: Int = 24, line: Int = 0) = GradientDrawable().apply {
    cornerRadius = dp(radius).toFloat()
    setColor(fill)
    if (line != 0) setStroke(dp(2), line)
}

fun View.surface(fill: Int, radius: Int = 24, line: Int = 0) {
    background = RippleDrawable(ColorStateList.valueOf(0x337FADC1),
        context.round(fill, radius, line), context.round(Color.WHITE, radius))
}

fun Context.label(value: String, size: Int = 15, color: Int = Frost, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER_VERTICAL
        setLineSpacing(0f, 1.1f)
    }

fun Context.action(value: String, primary: Boolean = false, onTap: () -> Unit) =
    label(value, 15, if (primary) Ink else Frost, true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        setPadding(dp(12), dp(5), dp(12), dp(5))
        surface(if (primary) Mint else Panel)
        isFocusable = true
        setOnClickListener { onTap() }
    }

fun Context.icon(drawable: Int, description: String, onTap: () -> Unit) =
    ImageButton(this).apply {
        contentDescription = description
        setImageResource(drawable)
        surface(Panel)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        setOnClickListener { onTap() }
    }

fun Context.field(hintText: String, limit: Int = 1024) = EditText(this).apply {
    hint = hintText
    textSize = 16f
    setTextColor(Frost)
    setHintTextColor(Subtle)
    setSingleLine()
    minHeight = dp(52)
    setPadding(dp(14), dp(8), dp(14), dp(8))
    background = round(Panel, 14)
    isSaveEnabled = false
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    filters = arrayOf(InputFilter.LengthFilter(limit))
}

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
fun LinearLayout.put(child: View, w: Int = MATCH, h: Int = WRAP, weight: Float = 0f,
                     top: Int = 0, start: Int = 0) {
    addView(child, LinearLayout.LayoutParams(w, h, weight).apply {
        topMargin = context.dp(top)
        marginStart = context.dp(start)
    })
}

class ScanOverlay(context: Context) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Mint
        style = Paint.Style.STROKE
        strokeWidth = context.dp(3).toFloat()
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val bounds = RectF()
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val edge = minOf(w * .73f, h * .65f, context.dp(320).toFloat())
        val x = (w - edge) / 2
        val y = (h - edge) * .44f
        bounds.set(x, y, x + edge, y + edge)
        path.reset()
        path.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        path.addRoundRect(bounds, edge * .08f, edge * .08f, Path.Direction.CCW)
    }

    override fun onDraw(canvas: Canvas) {
        brush.style = Paint.Style.FILL
        brush.color = 0x4C04090F
        canvas.drawPath(path, brush)
        brush.style = Paint.Style.STROKE
        brush.color = Mint
        val edge = bounds.width()
        val r = edge * .08f
        val arm = edge * .18f
        canvas.save()
        canvas.translate(bounds.centerX(), bounds.centerY())
        repeat(4) {
            canvas.save()
            canvas.translate(-edge / 2, -edge / 2)
            canvas.drawLine(arm, 0f, r, 0f, brush)
            canvas.drawArc(0f, 0f, r * 2, r * 2, 180f, 90f, false, brush)
            canvas.drawLine(0f, r, 0f, arm, brush)
            canvas.restore()
            canvas.rotate(90f)
        }
        canvas.restore()
    }
}
