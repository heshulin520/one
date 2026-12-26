package dev.instrument.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import dev.instrument.assistant.display.DisplayOutputController
import dev.instrument.assistant.ui.ToolButton
import dev.instrument.assistant.media.MediaAccessService
import dev.instrument.assistant.media.MediaRepository
import dev.instrument.assistant.ui.InstrumentFrame
import dev.instrument.assistant.ui.InstrumentView
import dev.instrument.assistant.vehicle.UnavailableVehicleAdapter
import dev.instrument.core.LrcParser
import dev.instrument.core.LyricDocument
import dev.instrument.core.PlaybackSample
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.Charset
import java.util.concurrent.Executors
import kotlin.math.sin

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val importer = Executors.newSingleThreadExecutor()
    private val adapter = UnavailableVehicleAdapter()
    private lateinit var output: DisplayOutputController
    private lateinit var instrument: InstrumentView
    private lateinit var status: TextView
    private lateinit var lyricStatus: TextView
    private lateinit var positionStatus: TextView
    private lateinit var seek: SeekBar
    private lateinit var demoButton: Button
    private val prefs by lazy { getSharedPreferences("preview", MODE_PRIVATE) }
    private var demo = true
    private var theme = 4
    private var centerCover = true
    private var lineCount = 3
    private var delayMs = 0L
    private var demoPlaying = true
    private var demoBaseMs = 0L
    private var demoStartedAt = 0L
    private var imported: LyricDocument? = null
    private var importedFor: String? = null
    private var importName = ""
    private var reading = false
    private var pendingImportKey: String? = null
    private var alive = true
    private val demoLyrics = LrcParser.parse(
        "[00:00.00]出发之前，先让心安静\n" +
        "[00:06.00]城市的光，沿着道路延伸\n" +
        "[00:12.00]每一段旅程，都有自己的节奏\n" +
        "[00:18.00]窗外的风，吹过新的清晨\n" +
        "[00:24.00]向前看，路就在眼前\n" +
        "[00:30.00]把熟悉的旋律，留在今天\n" +
        "[00:36.00]走过四季，也记得平安\n" +
        "[00:42.00]放慢脚步，听见远方\n" +
        "[00:48.00]到达之后，再开始新的篇章\n" +
        "[00:54.00]演示结束，旅途仍在继续\n[01:00.00]"
    )
    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 100)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        theme = prefs.getInt("theme", 4).coerceIn(0, 4)
        centerCover = prefs.getBoolean("centerCover", true)
        lineCount = prefs.getInt("lines", 3).takeIf { it in listOf(1, 3, 5) } ?: 3
        delayMs = prefs.getLong("delay", 0L).coerceIn(-60_000L, 60_000L)
        demoBaseMs = savedInstanceState?.getLong("demoPosition") ?: 0L
        demoPlaying = savedInstanceState?.getBoolean("demoPlaying") ?: true
        demo = savedInstanceState?.getBoolean("demo") ?: true
        pendingImportKey = savedInstanceState?.getString("pendingImportKey")
        demoStartedAt = SystemClock.elapsedRealtime()
        output = DisplayOutputController(this, adapter)
        buildUi()
        if (savedInstanceState != null) {
            lyricStatus.text = "预览设置已恢复；外部 LRC 如需使用请重新导入"
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(8))
            setBackgroundColor(Color.rgb(10, 16, 23))
        }
        root.addView(label("仪表助手  /  ORIGINAL PREVIEW", 19f).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.rgb(110, 234, 211))
        })
        status = label("", 12f)
        root.addView(status)
        instrument = InstrumentView(this).apply { contentDescription = "仪表主题预览，不作为驾驶依据" }
        root.addView(instrument, LinearLayout.LayoutParams(-1, 0, 1.25f).apply { topMargin = dp(8) })
        val scroll = ScrollView(this).apply { isFillViewport = false }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(controls)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        controls.addView(label("01  主题与数据源", 13f))
        controls.addView(grid(3, listOf(
            button("极简环形") { theme = 0; persist(); render() },
            button("赛道条带") { theme = 1; persist(); render() },
            button("通透卡片") { theme = 2; persist(); render() },
            button("光域座舱") { theme = 3; persist(); render() },
            button("封面双表") { theme = 4; persist(); render() },
            button("演示 / 真实媒体", accent = true) { switchMode() },
            button(if (centerCover) "中央：封面" else "中央：歌词") {
                centerCover = !centerCover
                it.text = if (centerCover) "中央：封面" else "中央：歌词"
                persist(); render()
            },
            button("演示封面来源") {
                message(assets.open("ARTWORK-LICENSE.txt").bufferedReader().use { it.readText() })
            },
            button("重置预览设置") {
                prefs.edit().clear().apply()
                theme = 4; centerCover = true; lineCount = 3; delayMs = 0
                render(); message("已恢复默认预览设置。")
            },
        )))
        controls.addView(label("封面双表：模糊封面背景＋红色双表；真实媒体无封面时不套用演示图", 12f))
        controls.addView(label("通透卡片参考 CarPlay 视觉层级，非苹果投屏接入", 12f))
        controls.addView(label("光域座舱参考深色双圆仪表，中央为歌词，无导航或 ADAS", 12f))
        controls.addView(label("02  歌词 · 本地 LRC / UTF-8 或 GB18030", 13f))
        controls.addView(grid(3, listOf(
            button("导入 LRC") { importLrc() },
            button("显示 $lineCount 行") {
                lineCount = when (lineCount) { 1 -> 3; 3 -> 5; else -> 1 }
                it.text = "显示 $lineCount 行"
                persist()
                render()
            },
            button("媒体读取授权") { requestMediaAccess() },
        )))
        lyricStatus = label("演示使用原创示例文本，无音频播放；真实歌词需自行导入", 12f)
        controls.addView(lyricStatus)
        positionStatus = label("", 12f)
        controls.addView(positionStatus)
        controls.addView(grid(3, listOf(
            button("提前 0.2 秒") { delayMs = (delayMs - 200L).coerceAtLeast(-60_000L); persist(); render() },
            button("偏移归零") { delayMs = 0; persist(); render() },
            button("延后 0.2 秒") { delayMs = (delayMs + 200L).coerceAtMost(60_000L); persist(); render() },
        )))
        seek = SeekBar(this).apply {
            max = 1000
            contentDescription = "演示播放位置，不控制音乐应用"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && demo) {
                        demoBaseMs = durationForDemo() * progress / 1000
                        demoStartedAt = SystemClock.elapsedRealtime()
                        render()
                    }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        controls.addView(seek)
        demoButton = button("暂停演示") {
            demoBaseMs = demoPosition()
            demoStartedAt = SystemClock.elapsedRealtime()
            demoPlaying = !demoPlaying
            render()
        }
        controls.addView(grid(3, listOf(
            demoButton,
            button("副屏检查 / 输出") { inspectDisplays() },
            button("停止输出", accent = true) {
                output.stop()
                message("已关闭本应用副屏窗口；未修改原车设置。原车显示恢复仍需实车验证。")
            },
        )))
        controls.addView(label("实车适配未验证，仪表输出锁定。请仅在停车时设置，不覆盖原车警告灯。", 12f).apply {
            setTextColor(Color.rgb(255, 182, 80))
        })
        setContentView(root)
    }

    private fun render() {
        val now = SystemClock.elapsedRealtime()
        val track = MediaRepository.track
        val position = if (demo) demoPosition() else track.playback.positionAt(now)
        val duration = if (demo) durationForDemo() else track.playback.durationMs ?: 0L
        val currentKey = if (demo) "demo" else track.key
        val document = if (importedFor == currentKey) imported else if (demo) demoLyrics else null
        val hasActive = document?.activeIndex(position, delayMs)?.let { it >= 0 } == true
        val frame = InstrumentFrame(
            theme = theme,
            demo = demo,
            demoSpeed = if (demo) 62 + sin(position / 7000.0) * 22 else 0.0,
            demoRpm = if (demo) 1800 + sin(position / 4000.0) * 700 else 0.0,
            demoGear = if (demo) "D" else "--",
            vehicle = adapter.snapshot(),
            title = if (demo) "一路向前 · 原创演示文本" else track.title,
            artist = if (demo) "演示时钟 · 不播放声音" else track.artist,
            lyrics = if (hasActive) document!!.window(position, lineCount, delayMs) else emptyList(),
            lyricMessage = if (document != null) "前奏 / 等待歌词" else "请为当前歌曲导入 LRC",
            progressMs = position,
            durationMs = duration,
            playing = if (demo) demoPlaying else track.playback.playing,
            centerCover = centerCover,
            cover = if (demo) null else track.cover,
        )
        instrument.frame = frame
        output.update(frame)
        setLabel(status, if (demo) "演示模式 · 车辆数值为模拟，仅显示在本窗口" else
            "真实媒体 · 车辆数据未接入（--） · ${MediaRepository.message}")
        val binding = when {
            reading -> "正在读取 LRC…"
            imported != null && importedFor != currentKey -> "歌曲或数据源已变化；旧歌词已停用，请重新导入"
            importedFor == currentKey && imported != null -> "已绑定：$importName · ${imported!!.lines.size} 个时间点"
            demo -> "原创演示文本 · 仅用于展示歌词同步，不含音频"
            else -> "未绑定歌词；授权后播放音乐，再导入对应 LRC"
        }
        setLabel(lyricStatus, binding)
        setLabel(positionStatus, "${InstrumentView.formatTime(position)} / ${if (duration > 0) InstrumentView.formatTime(duration) else "--:--"}" +
            "  · 歌词延迟 ${delayMs / 1000.0} 秒（正值延后）")
        seek.isEnabled = demo
        seek.progress = if (duration > 0) (position * 1000 / duration).toInt().coerceIn(0, 1000) else 0
        demoButton.isEnabled = demo
        demoButton.text = if (!demo) "演示控制已停用" else if (demoPlaying) "暂停演示" else "继续演示"
    }

    private fun switchMode() {
        output.stop()
        demo = !demo
        render()
    }

    private fun durationForDemo(): Long =
        if (importedFor == "demo") ((imported?.lines?.lastOrNull()?.timeMs ?: 60_000L) + 4000L).coerceAtLeast(1000L)
        else 64_000L

    private fun demoPosition(): Long = PlaybackSample(demoBaseMs, demoStartedAt, 1.0, demoPlaying)
        .positionAt(SystemClock.elapsedRealtime()) % durationForDemo()

    private fun importLrc() {
        if (reading) return
        if (!demo && MediaRepository.track.title.isBlank()) {
            message("请先授权媒体读取并播放一首音乐，确认歌名后再导入。")
            return
        }
        try {
            pendingImportKey = if (demo) "demo" else MediaRepository.track.key
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }, 10)
        } catch (_: android.content.ActivityNotFoundException) {
            pendingImportKey = null
            message("车机没有可用文件选择器，需要实车适配导入入口。")
        }
    }

    @Deprecated("Framework Activity result used to avoid extra runtime libraries")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 10) return
        val key = pendingImportKey ?: if (demo) "demo" else MediaRepository.track.key
        pendingImportKey = null
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        reading = true
        importer.execute {
            val result = runCatching {
                val bytes = contentResolver.openInputStream(uri)?.use { stream ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(4096)
                    while (true) {
                        val count = stream.read(chunk)
                        if (count < 0) break
                        require(buffer.size() + count <= 1_048_576) { "文件超过 1 MB" }
                        buffer.write(chunk, 0, count)
                    }
                    buffer.toByteArray()
                } ?: error("无法打开文件")
                val content = decode(bytes)
                LrcParser.parse(content)
            }
            handler.post {
                if (!alive) return@post
                reading = false
                result.onSuccess {
                    val currentKey = if (demo) "demo" else MediaRepository.track.key
                    if (currentKey != key) {
                        message("读取期间歌曲已变化，请为当前歌曲重新导入。")
                    } else {
                        imported = it
                        importedFor = key
                        importName = uri.lastPathSegment?.substringAfterLast('/')?.take(80) ?: "本地 LRC"
                        if (demo) {
                            demoBaseMs = 0L
                            demoStartedAt = SystemClock.elapsedRealtime()
                        }
                        render()
                    }
                }.onFailure {
                    message("导入失败：${it.message ?: "文件格式不受支持"}\n支持普通 LRC，如 [00:12.30]歌词；不支持加密或逐字歌词。")
                }
            }
        }
    }

    private fun decode(bytes: ByteArray): String {
        fun strict(charset: Charset) = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
        return try { strict(Charsets.UTF_8) } catch (_: CharacterCodingException) {
            strict(Charset.forName("GB18030"))
        }
    }

    private fun requestMediaAccess() {
        AlertDialog.Builder(this).setTitle("媒体读取授权").setMessage(
            "Android 通过“通知使用权”允许本应用读取标准 MediaSession 的歌名和进度。" +
                "本应用不读取、保存或上传通知正文，不控制播放器；也不自动下载歌词。" +
                "\n若原车播放器不发布标准会话，需要后续单独适配。"
        ).setNegativeButton("取消", null).setPositiveButton("打开设置") { _, _ ->
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                NotificationListenerService.requestRebind(ComponentName(this, MediaAccessService::class.java))
            } catch (_: android.content.ActivityNotFoundException) {
                message("当前车机未提供通知使用权设置页，需要进一步验证系统授权方式。")
            }
        }.show()
    }

    private fun inspectDisplays() {
        val displays = output.displays()
        if (displays.isEmpty()) {
            message("系统未开放可用 Presentation 副屏。\n${adapter.name}\n本版本不会打开导航、修改 USB 配置或抢占仪表。")
            return
        }
        AlertDialog.Builder(this).setTitle("手动选择副屏（实车适配未解锁）")
            .setItems(displays.map { "Display ${it.displayId} · ${it.name}" }.toTypedArray()) { _, which ->
                val selected = displays[which]
                val block = output.blockReason(demo, selected.displayId)
                if (block != null) {
                    message(DisplayOutputController.describe(block))
                } else {
                    AlertDialog.Builder(this).setTitle("停车验证").setMessage(
                        "仅在停车且原车警告灯保留方式已验证时测试。离开本页面会关闭本应用副屏窗口。"
                    ).setNegativeButton("取消", null).setPositiveButton("开始测试") { _, _ ->
                        output.start(selected.displayId, demo)?.let { message(it) }
                    }.show()
                }
            }.setNegativeButton("关闭", null).show()
    }

    private fun persist() {
        prefs.edit().putInt("theme", theme).putBoolean("centerCover", centerCover)
            .putInt("lines", lineCount).putLong("delay", delayMs).apply()
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.rgb(183, 199, 213))
        setPadding(0, dp(3), 0, dp(3))
    }
    private fun button(value: String, accent: Boolean = false, click: (Button) -> Unit) =
        ToolButton(this).apply {
            text = value
            textSize = 12f
            isAllCaps = false
            this.accent = accent
            isFocusable = true
            setOnClickListener { click(this) }
        }

    /** Invisible equal-width cell so every real button keeps the same width on a short row. */
    private fun blankCell() = View(this)

    private fun cellParams() = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
        setMargins(dp(4), dp(4), dp(4), dp(4))
    }

    /**
     * Uniform grid: every cell (button or blank) carries weight 1, so all buttons are identical
     * in width and height and sit on the same horizontal rhythm. A short row is centred with
     * invisible cells instead of stretching the few buttons it happens to contain.
     */
    private fun grid(columns: Int, views: List<View>): LinearLayout {
        val host = this
        return LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            var index = 0
            while (index < views.size) {
                val take = minOf(columns, views.size - index)
                val blanks = columns - take
                val leading = (blanks + 1) / 2
                val line = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    repeat(leading) { addView(blankCell(), cellParams()) }
                    for (offset in 0 until take) addView(views[index + offset], cellParams())
                    repeat(blanks - leading) { addView(blankCell(), cellParams()) }
                }
                addView(line, LinearLayout.LayoutParams(-1, -2))
                index += take
            }
        }
    }
    private fun setLabel(view: TextView, value: String) { if (view.text.toString() != value) view.text = value }
    private fun message(value: String) { AlertDialog.Builder(this).setTitle("仪表助手").setMessage(value).setPositiveButton("知道了", null).show() }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }
    override fun onPause() {
        handler.removeCallbacks(ticker)
        output.stop()
        super.onPause()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong("demoPosition", demoPosition())
        outState.putBoolean("demoPlaying", demoPlaying)
        outState.putBoolean("demo", demo)
        outState.putString("pendingImportKey", pendingImportKey)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        alive = false
        handler.removeCallbacksAndMessages(null)
        importer.shutdownNow()
        output.close()
        adapter.close()
        super.onDestroy()
    }
}
