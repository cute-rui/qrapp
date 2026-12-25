package app.qrapp

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.camera.view.PreviewView
import androidx.core.view.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

enum class Mode(val title: String) { SCAN("扫码"), TRANSLATE("翻译"), ASK("问答") }
enum class Screen { LIVE, READING, CODE, REVIEW, SETTINGS }

class LensState : ViewModel() {
    var mode = Mode.SCAN
    var screen = Screen.LIVE
    var permissionAsked = false
    var photo: Bitmap? = null
    val region = RectF(0f, 0f, 1f, 1f)
    var code: Code? = null
    var language = "简体中文"
    var draft = ""
    val turns = mutableListOf<Turn>()
    var answer = ""
    var settings = VisionSettings()

    fun reset() {
        photo = null
        code = null
        region.set(0f, 0f, 1f, 1f)
        draft = ""
        turns.clear()
        answer = ""
        screen = Screen.LIVE
    }
}

class MainActivity : ComponentActivity() {
    private val state by viewModels<LensState>()
    private lateinit var root: FrameLayout
    private lateinit var camera: CameraSession
    private lateinit var preview: PreviewView
    private lateinit var shutter: ImageButton
    private lateinit var flash: ImageButton
    private lateinit var zoom: TextView
    private lateinit var status: TextView
    private lateinit var overlay: FrameLayout
    private var paused = false
    private var foreground = false
    private var work: Job? = null
    private lateinit var profile: Deferred<Unit>
    private val store by lazy { SettingsStore(applicationContext) }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (state.screen == Screen.LIVE && foreground) resumeCamera()
    }

    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && state.screen == Screen.LIVE) readImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        root = FrameLayout(this)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val area = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(area.left, area.top, area.right, area.bottom)
            insets
        }
        setContentView(root)
        preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            contentDescription = "相机预览"
        }
        camera = CameraSession(this, preview, ::showCode, ::review, ::cameraError) { hasFlash, on ->
            flash.isEnabled = hasFlash
            flash.alpha = if (hasFlash) 1f else .42f
            flash.setColorFilter(if (on) Ink else Frost)
            flash.surface(if (on) Mint else Panel)
            flash.contentDescription = if (on) "关闭手电筒" else "打开手电筒"
        }
        profile = lifecycleScope.async {
            try {
                state.settings = withContext(Dispatchers.IO) { store.load() }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { toast("无法读取模型配置，请在设置中重新保存") }
        }
        onBackPressedDispatcher.addCallback(this) {
            when (state.screen) {
                Screen.SETTINGS -> leaveSettings()
                Screen.LIVE -> finish()
                else -> live()
            }
        }
        when (state.screen) {
            Screen.CODE -> showCode(requireNotNull(state.code))
            Screen.REVIEW -> review(requireNotNull(state.photo))
            Screen.SETTINGS -> settings()
            else -> live()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ScanTile.ACTION_SCAN) live(Mode.SCAN)
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (state.screen == Screen.LIVE) resumeCamera()
    }

    override fun onPause() {
        foreground = false
        camera.stop()
        super.onPause()
    }

    override fun onDestroy() {
        camera.close()
        super.onDestroy()
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(root.windowToken, 0)
        currentFocus?.clearFocus()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun display(screen: Screen, view: View) {
        hideKeyboard()
        work?.cancel()
        work = null
        camera.stop()
        if (screen == Screen.SETTINGS) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        state.screen = screen
        root.removeAllViews()
        root.addView(view, MATCH, MATCH)
    }

    private fun header(title: String, onBack: () -> Unit) = row().apply {
        setPadding(dp(8), 0, dp(12), 0)
        put(icon(R.drawable.ic_back, "返回", onBack), dp(48), dp(48))
        put(label(title, 19, Frost, true), 0, WRAP, 1f, start = 14)
    }

    private fun live(mode: Mode = state.mode) {
        state.reset()
        state.mode = mode
        paused = false
        val page = column()
        display(Screen.LIVE, page)
        val top = row().apply {
            setPadding(dp(20), 0, dp(16), 0)
            put(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_scan)
                setColorFilter(Mint)
            }, dp(26), dp(26))
            put(label("QRapp", 21, Frost, true), 0, WRAP, 1f, start = 9)
            status = label(if (mode == Mode.SCAN) "离线识别" else "拍照后确认发送", 12, Mint)
            put(status, WRAP)
            put(icon(R.drawable.ic_settings, "设置", ::settings), dp(48), dp(48), start = 12)
        }
        page.put(top, MATCH, dp(68))
        val stage = FrameLayout(this)
        page.put(stage, MATCH, 0, 1f)
        (preview.parent as? ViewGroup)?.removeView(preview)
        stage.addView(preview, MATCH, MATCH)
        if (mode == Mode.SCAN) stage.addView(ScanOverlay(this), MATCH, MATCH)
        val tips = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        zoom = action("1×") {
            camera.zoomTo(if (zoom.text.toString().startsWith("1")) 2f else 1f)
        }.apply { surface(0xB0182025.toInt()) }
        tips.put(zoom, WRAP, dp(48))
        val hint = when (mode) {
            Mode.SCAN -> "将二维码或条形码对准取景框"
            Mode.TRANSLATE -> "拍下文字，再框选翻译范围"
            Mode.ASK -> "拍下想了解的事物"
        }
        tips.put(label(hint, 14).apply {
            background = round(0xB0091015.toInt(), 18)
            setPadding(dp(14), dp(7), dp(14), dp(7))
        }, WRAP, top = 8)
        stage.addView(tips, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = dp(12) })
        overlay = FrameLayout(this)
        stage.addView(overlay, MATCH, MATCH)

        val controls = row().apply {
            gravity = Gravity.CENTER
            put(icon(R.drawable.ic_album, "从相册选择") {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, dp(52), dp(52))
            shutter = ImageButton(context).apply {
                setPadding(dp(19), dp(19), dp(19), dp(19))
                setColorFilter(Ink)
                setOnClickListener {
                    if (mode == Mode.SCAN) {
                        paused = !paused
                        resumeCamera()
                    } else if (camera.capture()) {
                        isEnabled = false
                        status.text = "拍摄中…"
                    } else toast("相机正在启动，请稍候")
                }
            }
            put(shutter, dp(78), dp(78), start = 38)
            flash = icon(R.drawable.ic_flash, "打开手电筒") { camera.torch() }
            put(flash, dp(52), dp(52), start = 38)
        }
        page.put(controls, MATCH, dp(106))
        val tabs = row().apply {
            setPadding(dp(20), 0, dp(20), dp(12))
            for (tab in Mode.entries) {
                val active = tab == mode
                val button = action(tab.title, active) { if (!active) live(tab) }
                if (!active) button.surface(Color.TRANSPARENT)
                button.isSelected = active
                put(button, 0, dp(48), 1f)
            }
        }
        page.put(tabs)
        if (foreground) resumeCamera()
    }

    private fun resumeCamera() {
        overlay.removeAllViews()
        shutter.isEnabled = true
        flash.isEnabled = false
        flash.alpha = .42f
        val scanning = state.mode == Mode.SCAN
        status.text = when {
            paused -> "已暂停"
            scanning -> "离线识别"
            else -> "拍照后确认发送"
        }
        shutter.contentDescription = when {
            paused -> "继续扫码"
            scanning -> "暂停扫码"
            else -> "拍照"
        }
        shutter.surface(if (scanning) Mint else Frost, 44, Ink)
        if (scanning) shutter.setImageResource(if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause)
        else shutter.setImageDrawable(null)
        if (paused) {
            camera.stop()
            cover("扫描已暂停", "继续扫码") { paused = false; resumeCamera() }
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            shutter.isEnabled = false
            val request = !state.permissionAsked || shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
            cover("允许使用相机，或从相册选择图片", if (request) "允许使用相机" else "前往系统设置") {
                if (request) askPermission() else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")))
            }
            if (!state.permissionAsked) askPermission()
            return
        }
        camera.start(scanning) { ratio ->
            zoom.text = String.format(Locale.ROOT, "%.1f", ratio).removeSuffix(".0") + "×"
        }
    }

    private fun askPermission() {
        state.permissionAsked = true
        permission.launch(Manifest.permission.CAMERA)
    }

    private fun cover(message: String, button: String, action: () -> Unit) {
        overlay.removeAllViews()
        val box = column().apply {
            setBackgroundColor(Ink)
            gravity = Gravity.CENTER
            isClickable = true
            put(label(message, 15, Subtle).apply { gravity = Gravity.CENTER }, WRAP)
            put(this@MainActivity.action(button, true, action), WRAP, top = 16)
        }
        overlay.addView(box, MATCH, MATCH)
    }

    private fun cameraError(message: String) {
        camera.stop()
        shutter.isEnabled = false
        cover(message, "重试", ::resumeCamera)
    }

    private fun readImage(uri: Uri) {
        val loading = column().apply {
            gravity = Gravity.CENTER
            put(ProgressBar(context), WRAP)
            put(label("正在读取图片…"), WRAP, top = 12)
        }
        display(Screen.READING, loading)
        work = lifecycleScope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) { Photos.read(contentResolver, uri) }
                if (state.mode == Mode.SCAN) {
                    val code = withContext(Dispatchers.Default) { Decoder().photo(bitmap) }
                    bitmap.recycle()
                    if (code != null) showCode(code)
                    else { toast("未识别到码，请选择更清晰的图片"); live() }
                } else review(bitmap)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { toast("读取失败，请重新选择图片"); live() }
        }
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("QRapp", text))
        if (android.os.Build.VERSION.SDK_INT < 33) toast("已复制")
    }

    private fun showCode(code: Code) {
        state.code = code
        val page = column()
        display(Screen.CODE, page)
        root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        page.put(header("识别结果") { live() }, MATCH, dp(68))
        page.setPadding(dp(16), 0, dp(16), dp(16))
        page.put(label("✓   " + code.format + "    ·    本地识别", 15, Mint, true), top = 22)
        val body = label(code.text, 20).apply {
            setTextIsSelectable(true)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = round(Panel, 18)
        }
        page.put(ScrollView(this).apply { addView(body) }, MATCH, 0, 1f, top = 18)
        val url = code.text.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }
        if (url != null) page.put(action("在浏览器打开 " + url.host) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString())).addCategory(Intent.CATEGORY_BROWSABLE)) }
            catch (_: android.content.ActivityNotFoundException) { toast("未找到浏览器") }
        }, top = 12)
        page.put(row().apply {
            put(action("复制") { copy(code.text) }, 0, WRAP, 1f)
            put(action("继续扫码", true) { live() }, 0, WRAP, 1f, start = 12)
        }, top = 12)
    }

    private fun leaveSettings() {
        val image = state.photo
        if (image != null) review(image) else live()
    }

    private fun settings() {
        val page = column()
        display(Screen.SETTINGS, page)
        page.put(header("设置", ::leaveSettings), MATCH, dp(68))
        val form = column().apply { setPadding(dp(22), dp(6), dp(22), dp(28)) }
        page.put(ScrollView(this).apply { addView(form) }, MATCH, 0, 1f)
        form.put(label("控制中心", 18, Mint, true), top = 8)
        form.put(label(ScanTile.GUIDE, 14, Subtle), top = 8)
        form.put(action("添加「扫一扫」快捷开关") { ScanTile.request(this, ::toast) }, top = 14)
        form.put(label("视觉模型", 18, Mint, true), top = 28)
        form.put(label("仅翻译和问答需要配置。使用兼容 OpenAI Chat Completions 的视觉模型，服务商可能按用量收费。", 14, Subtle), top = 8)
        val endpoint = field("https://…/v1/chat/completions").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val model = field("支持图片输入的模型名称", 150)
        val key = field("API Key", 4096).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        form.put(label("完整 HTTPS 接口地址", 13, Subtle), top = 18)
        form.put(endpoint, top = 6)
        form.put(label("模型", 13, Subtle), top = 14)
        form.put(model, top = 6)
        form.put(label("API Key  ·  仅在本机加密存储", 13, Subtle), top = 14)
        form.put(key, top = 6)
        val save = action("保存配置", true) {}
        val clear = action("清除配置") {}
        form.put(save, top = 18)
        form.put(clear, top = 10)
        val inputs = listOf(endpoint, model, key, save, clear)
        inputs.forEach { it.isEnabled = false }
        work = lifecycleScope.launch {
            profile.await()
            val previous = state.settings
            endpoint.setText(previous.endpoint)
            model.setText(previous.model)
            if (previous.valid()) key.hint = "已保存，留空保持不变"
            inputs.forEach { it.isEnabled = true }
        }

        fun persist(new: VisionSettings?) {
            inputs.forEach { it.isEnabled = false }
            work = lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        if (new == null) store.clear() else store.save(new)
                    }
                    state.settings = new ?: VisionSettings()
                    state.turns.clear()
                    state.answer = ""
                    toast(if (new == null) "已清除" else "已保存")
                    leaveSettings()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    inputs.forEach { it.isEnabled = true }
                    toast("无法保存，请检查系统密钥库后重试")
                }
            }
        }
        save.setOnClickListener {
            val url = endpoint.text.toString().trim()
            val secret = key.text.toString().trim().ifEmpty {
                if (state.settings.endpoint == url) state.settings.key else ""
            }
            val config = VisionSettings(url, model.text.toString().trim(), secret)
            when {
                config.url() == null -> endpoint.error = "请输入完整 HTTPS 地址，不含参数或用户信息"
                config.model.isBlank() -> model.error = "请输入视觉模型名称"
                !config.valid() -> key.error = "请填写此接口的 API Key"
                else -> persist(config)
            }
        }
        clear.setOnClickListener {
            android.app.AlertDialog.Builder(this).setMessage("清除本机的接口、模型和密钥？")
                .setNegativeButton("取消", null).setPositiveButton("清除") { _, _ -> persist(null) }.show()
        }
    }

    private fun review(image: Bitmap) {
        state.photo = image
        val translate = state.mode == Mode.TRANSLATE
        val page = column()
        display(Screen.REVIEW, page)
        val top = header(if (translate) "拍照翻译" else "看图问答") { live() }
        top.put(icon(R.drawable.ic_settings, "模型设置", ::settings), dp(48), dp(48))
        page.put(top, MATCH, dp(62))

        val output = label(state.answer, 17).apply {
            setTextIsSelectable(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = round(Panel, 16)
        }
        val result = ScrollView(this).apply { addView(output) }
        val copyButton = action("复制") { copy(state.answer) }
        fun renderAnswer() {
            val visible = state.answer.isNotEmpty()
            output.text = state.answer
            result.isVisible = visible
            copyButton.isVisible = visible
            result.scrollTo(0, 0)
        }
        val selection = Selection(this, image, state.region) {
            if (state.answer.isNotEmpty()) {
                state.turns.clear()
                state.answer = ""
                renderAnswer()
            }
        }
        page.put(selection, MATCH, 0, 1f)
        val tools = row().apply {
            setPadding(dp(16), 0, dp(16), 0)
            put(label("拖动边角框选范围", 13, Subtle), 0, WRAP, 1f)
            put(action("全图") { selection.reset() }, WRAP)
            put(copyButton, WRAP, start = 8)
        }
        page.put(tools, top = 4)
        page.put(result, MATCH, 0, 1f, top = 10)
        renderAnswer()
        val form = column().apply { setPadding(dp(16), dp(8), dp(16), dp(16)) }
        page.put(form)
        val input = field(if (translate) "目标语言" else "想了解图片里的什么？", if (translate) 48 else 1200)
        input.setText(if (translate) state.language else state.draft)
        if (!translate) {
            input.setSingleLine(false)
            input.maxLines = 3
        }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (translate) state.language = s.toString() else state.draft = s.toString()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        if (translate) form.put(row().apply {
            put(label("译为", 15, Subtle), WRAP)
            put(input, 0, WRAP, 1f, start = 12)
        }) else form.put(input)
        val disclosure = label("", 12, Subtle)
        form.put(disclosure, top = 9)
        val title = if (translate) "发送并翻译" else "发送并提问"
        val send = action(title, true) {}
        val retake = action("重拍") { live() }
        form.put(row().apply {
            put(retake, WRAP)
            put(send, 0, WRAP, 1f, start = 12)
        }, top = 10)
        var busy = false
        fun ready() {
            val config = state.settings
            disclosure.text = if (config.valid()) "发送选区及当前对话至 " + config.url()!!.host
                else "尚未配置模型。照片保留在本机。"
            send.text = if (config.valid()) title else "配置视觉模型"
            send.isEnabled = true
            selection.isEnabled = true
            tools.isVisible = true
            input.isEnabled = true
            busy = false
        }
        send.isEnabled = false
        work = lifecycleScope.launch { profile.await(); ready() }
        send.setOnClickListener {
            if (busy) {
                work?.cancel()
                ready()
                return@setOnClickListener
            }
            val config = state.settings
            if (!config.valid()) {
                settings()
                return@setOnClickListener
            }
            val prompt = input.text.toString().trim()
            if (prompt.isBlank()) {
                input.error = if (translate) "请输入目标语言" else "请输入问题"
                return@setOnClickListener
            }
            hideKeyboard()
            val task = if (translate) Task.Translate(prompt) else Task.Ask(prompt, state.turns.toList())
            val area = selection.pixels()
            input.isEnabled = false
            selection.isEnabled = false
            tools.isVisible = false
            busy = true
            send.text = "处理中 · 取消"
            val vision = Vision()
            work = lifecycleScope.launch {
                try {
                    val request = withContext(Dispatchers.Default) {
                        vision.buildRequest(config, Photos.forVision(image, area), task)
                    }
                    val answer = vision.submit(request)
                    if (!translate) {
                        state.turns.add(Turn(prompt, answer))
                        if (state.turns.size > 3) state.turns.removeAt(0)
                        input.setText("")
                        input.hint = "继续追问这张图片…"
                    }
                    state.answer = answer
                    renderAnswer()
                    ready()
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    ready()
                    disclosure.text = (e as? VisionFailure)?.detail ?: "处理失败，请重试"
                    toast(disclosure.text.toString())
                }
            }
        }
    }
}
