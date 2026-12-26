package dev.cockpit.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.session.PlaybackState
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.text.TextUtils
import android.view.Gravity
import android.view.DragEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.instrument.core.LyricDocument
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class LauncherActivity : Activity() {
    private lateinit var prefs: LauncherPreferences
    private lateinit var content: LinearLayout
    private lateinit var palette: CockpitPalette
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var apps = emptyList<LaunchableApp>()
    private var page = "home"
    private var night = false
    private var resumed = false
    private var appLoadGeneration = 0
    private var wallpaper: Bitmap? = null
    private var blurredWallpaper: Bitmap? = null
    private lateinit var wallpaperRoot: FrameLayout
    private var clock: TextView? = null
    private var date: TextView? = null
    private var title: TextView? = null
    private var artist: TextView? = null
    private var lyric: TextView? = null
    private var mediaStatus: TextView? = null
    private var position: TextView? = null
    private var progress: ProgressBar? = null
    private var album: ImageView? = null
    private var play: ImageView? = null
    private var previous: ImageView? = null
    private var next: ImageView? = null
    private var importLyricsButton: TextView? = null
    private var document: LyricDocument? = null
    private var lyricKey = ""
    private var lyricImportKey = ""
    private var importing = false
    private var appsQuery = ""
    private var appCategory = "all"
    private var dockTitle: TextView? = null
    private var dockPlay: ImageView? = null
    private var dockCover: ImageView? = null
    private var status: TextView? = null
    private var bundledWallpaper: Bitmap? = null
    private var bundledBlur: Bitmap? = null
    private var displayedCover: Bitmap? = null
    private var coverInitialized = false
    private val tick = object : Runnable {
        override fun run() {
            if (!resumed) return
            val nextNight = LauncherModel.isNight(prefs.theme, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
            if (nextNight != night) render()
            clock.updateText(SimpleDateFormat("HH:mm", Locale.CHINA).format(Date()))
            date.updateText(SimpleDateFormat("M月d日  EEEE", Locale.CHINA).format(Date()))
            updateMedia()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPreferences(this)
        page = savedInstanceState?.getString("page") ?: "home"
        appsQuery = savedInstanceState?.getString("query").orEmpty()
        appCategory = savedInstanceState?.getString("category") ?: "all"
        installImmersiveRecovery()
        applyImmersiveMode()
        render()
        loadWallpaper()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
        resumed = true
        updateScreenFlag()
        refreshApps()
        handler.removeCallbacks(tick)
        tick.run()
    }

    override fun onPause() {
        resumed = false
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    @Suppress("DEPRECATION")
    private fun installImmersiveRecovery() {
        if (Build.VERSION.SDK_INT >= 30) return
        val hiddenBars = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        window.decorView.setOnSystemUiVisibilityChangeListener { visibility ->
            // Android 9 can clear these flags after a window-size rebuild without a focus event.
            if (visibility and hiddenBars != hiddenBars && resumed && window.decorView.hasWindowFocus()) {
                handler.post {
                    if (resumed && window.decorView.hasWindowFocus()) applyImmersiveMode()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveMode() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.apply {
                hide(WindowInsets.Type.systemBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("page", page)
        outState.putString("query", appsQuery)
        outState.putString("category", appCategory)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (Intent.CATEGORY_HOME in intent.categories.orEmpty()) showPage("home")
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (page != "home") showPage("home")
        else super.onBackPressed()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun lp(width: Int = ViewGroup.LayoutParams.MATCH_PARENT, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(width, height)
    private fun panel(color: Int = palette.surface, radius: Int = 24) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), palette.line)
        }
    private fun glass(owner: View, radius: Int = 18) = WallpaperGlassDrawable(
        owner, wallpaperRoot, if (wallpaper != null) blurredWallpaper else bundledBlur, palette.background,
        Color.argb(if (night) 110 else 45, 5, 12, 25),
        Color.argb(255 * prefs.cardOpacity / 100, Color.red(palette.surface),
            Color.green(palette.surface), Color.blue(palette.surface)),
        dp(radius).toFloat(), palette.line, dp(1).toFloat())
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun text(value: String, size: Float = 18f, muted: Boolean = false, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(if (muted) palette.muted else palette.ink)
            typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
            includeFontPadding = false
        }
    private fun TextView?.updateText(value: String) {
        if (this != null && text.toString() != value) text = value
    }
    private fun ImageView?.updatePlaybackIcon(playing: Boolean) {
        if (this == null) return
        val resource = if (playing) R.drawable.outline_pause_24 else R.drawable.outline_play_arrow_24
        if (tag != resource) {
            tag = resource
            setImageResource(resource)
            contentDescription = if (playing) "暂停" else "播放"
        }
    }
    private fun button(label: String, accent: Boolean = false, action: () -> Unit): TextView =
        text(label, 18f, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(52)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = panel(if (accent) palette.accent else palette.soft, 16)
            if (accent) setTextColor(palette.background)
            isClickable = true
            isFocusable = true
            contentDescription = label
            setOnClickListener { action() }
        }
    private fun gap(parent: LinearLayout, height: Int) { parent.addView(View(this), lp(1, dp(height))) }
    private fun weight(view: View, parent: LinearLayout, amount: Float = 1f, height: Int = ViewGroup.LayoutParams.MATCH_PARENT) {
        parent.addView(view, LinearLayout.LayoutParams(0, height, amount))
    }
    private fun icon(resource: Int, tint: Int = palette.ink) = ImageView(this).apply {
        setImageResource(resource)
        setColorFilter(tint)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun iconButton(resource: Int, label: String, selected: Boolean = false, action: () -> Unit): LinearLayout =
        column().apply {
            gravity = Gravity.CENTER
            background = if (selected) panel(palette.soft, 14) else null
            addView(icon(resource, if (selected) palette.accent else palette.ink), lp(dp(26), dp(26)))
            gap(this, 5)
            addView(text(label, 13f).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            }, lp(-1, -2))
            isClickable = true; isFocusable = true; contentDescription = label
            setOnClickListener { action() }
        }
    private fun playbackButton(label: String, resource: Int, accent: Boolean = false, action: () -> Unit) =
        icon(resource, if (accent) palette.background else palette.ink).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            if (accent) background = panel(palette.accent, 24)
            contentDescription = label
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            isClickable = true; isFocusable = true
            setOnClickListener { action() }
        }

    private fun refreshApps() {
        val generation = ++appLoadGeneration
        worker.execute {
            val loaded = runCatching { AppCatalog.load(this) }
            handler.post {
                if (isDestroyed || generation != appLoadGeneration) return@post
                loaded.onSuccess {
                    val changed = apps != it
                    apps = it
                    if (changed) render()
                }.onFailure { toast("无法获取应用列表：${it.javaClass.simpleName}") }
            }
        }
    }

    internal fun showPage(value: String) {
        page = value
        render()
    }

    private fun render() {
        night = LauncherModel.isNight(prefs.theme, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        palette = CockpitPalette.forNight(night)
        clock = null; date = null; title = null; artist = null; lyric = null
        mediaStatus = null; position = null; progress = null; album = null
        play = null; previous = null; next = null; importLyricsButton = null
        dockTitle = null; dockPlay = null; dockCover = null; status = null
        displayedCover = null; coverInitialized = false
        val root = FrameLayout(this)
        wallpaperRoot = root
        root.setBackgroundColor(palette.background)
        (wallpaper ?: bundledWallpaper)?.let { image ->
            root.addView(ImageView(this).apply {
                setImageBitmap(image); scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(-1, -1))
        }
        root.addView(View(this).apply { setBackgroundColor(Color.argb(if (night) 110 else 45, 5, 12, 25)) },
            FrameLayout.LayoutParams(-1, -1))
        val shell = column().apply { setPadding(dp(24), dp(12), dp(24), dp(12)) }
        root.addView(shell, FrameLayout.LayoutParams(-1, -1))
        val visibleWindow = android.graphics.Rect()
        val rootPosition = IntArray(2)
        var bottomInset = 0
        fun updateShellInsets() {
            root.getWindowVisibleDisplayFrame(visibleWindow)
            if (visibleWindow.isEmpty || root.height == 0) return
            root.getLocationOnScreen(rootPosition)
            val bottom = dp(12) + maxOf(bottomInset, LauncherLayout.bottomObstruction(
                rootPosition[1], root.height, visibleWindow.bottom))
            // Keep Dock above a visible system bar without changing the wallpaper's crop.
            if (shell.paddingBottom != bottom) shell.setPadding(dp(24), dp(12), dp(24), bottom)
        }
        root.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            bottomInset = insets.systemWindowInsetBottom
            updateShellInsets()
            insets
        }
        root.viewTreeObserver.addOnGlobalLayoutListener { updateShellInsets() }
        shell.addView(statusBar(), lp(-1, dp(42)))
        gap(shell, 12)
        content = column()
        shell.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        when (page) {
            "apps" -> buildApps()
            "settings" -> buildSettings()
            "navigation" -> buildNavigation()
            else -> buildHome()
        }
        gap(shell, 14)
        shell.addView(buildDock(), lp(-1, dp(74)))
        setContentView(root)
        root.requestApplyInsets()
        updateMedia()
    }

    private fun statusBar(): View {
        val bar = FrameLayout(this)
        val left = row()
        left.addView(icon(R.drawable.outline_directions_car_24, palette.muted), lp(dp(23), dp(23)))
        left.addView(text("   -- km/h    -- rpm    车外 --°C", 18f, muted = true))
        bar.addView(left, FrameLayout.LayoutParams(-2, -1, Gravity.START or Gravity.CENTER_VERTICAL))
        clock = text(SimpleDateFormat("HH:mm", Locale.CHINA).format(Date()), 26f, bold = true).apply {
            gravity = Gravity.CENTER
        }
        bar.addView(clock, FrameLayout.LayoutParams(dp(150), -1, Gravity.CENTER))
        val right = row()
        val audio = getSystemService(AudioManager::class.java)
        val volume = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        right.addView(icon(R.drawable.outline_volume_up_24), lp(dp(22), dp(22)))
        right.addView(text(" $volume    ", 15f))
        status = text("本地桌面 · 车辆未连接", 14f, muted = true)
        right.addView(status)
        bar.addView(right, FrameLayout.LayoutParams(-2, -1, Gravity.END or Gravity.CENTER_VERTICAL))
        if (resources.configuration.screenWidthDp < 1100) left.visibility = View.GONE
        if (resources.configuration.screenWidthDp < 600) right.visibility = View.GONE
        return bar
    }

    private fun heading(label: String, caption: String) {
        val header = row()
        val left = column()
        left.addView(text(label, 25f, bold = true))
        gap(left, 6)
        left.addView(text(caption, 14f, muted = true))
        weight(left, header, height = -2)
        content.addView(header, lp(-1, dp(70)))
    }

    private fun buildHome() {
        val small = resources.configuration.screenWidthDp < 1200 || resources.configuration.screenHeightDp < 560
        val ambient = column().apply { setPadding(dp(14), dp(14), 0, 0) }
        ambient.addView(text("行境 · 自由桌面", 18f, muted = true))
        date = text(SimpleDateFormat("M月d日  EEEE", Locale.CHINA).format(Date()), 16f, muted = true)
        gap(ambient, 8)
        ambient.addView(date)
        if (!small) content.addView(ambient, LinearLayout.LayoutParams(-1, 0, 1f))
        val ids = prefs.cardOrder.filterNot { it in prefs.hiddenCards }
        val cards = if (small) column() else row().apply { gravity = Gravity.BOTTOM }
        cards.visibility = if (prefs.cardsVisible) View.VISIBLE else View.GONE
        fun card(id: String): View = when (id) {
            "quick" -> quickCard()
            "vehicle" -> vehicleCard()
            "music" -> musicCard()
            else -> favoritesCard()
        }.also { view ->
            view.tag = "card:$id"
            view.setOnDragListener { _, event ->
                if (event.localState !is String || event.localState !in LauncherLayout.cards) false
                else when (event.action) {
                    DragEvent.ACTION_DRAG_STARTED -> true
                    DragEvent.ACTION_DRAG_ENTERED -> { view.alpha = 0.65f; true }
                    DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> { view.alpha = 1f; true }
                    DragEvent.ACTION_DROP -> {
                        prefs.cardOrder = LauncherLayout.move(prefs.cardOrder, event.localState as String, id)
                        handler.post { render() }; true
                    }
                    else -> true
                }
            }
        }
        if (small) {
            val scroll = ScrollView(this)
            scroll.addView(cards)
            content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            ids.forEach { id ->
                cards.addView(card(id), lp(-1, dp(300)).apply { bottomMargin = dp(12) })
            }
        } else {
            val cardHeight = 260
            ids.forEachIndexed { index, id ->
                if (index > 0) cards.addView(View(this), lp(dp(14), 1))
                cards.addView(card(id), LinearLayout.LayoutParams(0, dp(cardHeight),
                    if (id == "music") 1.35f else if (id == "vehicle") 1.15f else 1f))
            }
            content.addView(cards, lp(-1, dp(cardHeight)))
        }
    }

    private fun cardShell(id: String): LinearLayout {
        val card = column().apply {
            background = glass(this)
            setPadding(dp(18), dp(10), dp(18), dp(10))
        }
        val header = row()
        weight(text(LauncherLayout.label(id), 17f, bold = true), header, height = -2)
        val handle = icon(R.drawable.outline_drag_handle_24, palette.muted).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            contentDescription = "${LauncherLayout.label(id)}，长按拖动排序，点按管理"
            isFocusable = true; isClickable = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { manageCard(id) }
            setOnLongClickListener {
                card.startDragAndDrop(ClipData.newPlainText("cockpit-card", id), View.DragShadowBuilder(card), id, 0)
            }
        }
        header.addView(handle, lp(dp(48), dp(42)))
        card.addView(header, lp(-1, dp(42)))
        return card
    }

    private fun quickCard(): View {
        val card = cardShell("quick")
        val shortcuts = listOf(
            Triple(R.drawable.outline_map_24, "导航", { showPage("navigation") }),
            Triple(R.drawable.outline_music_note_24, "音乐", { openRole("music") }),
            Triple(R.drawable.outline_apps_24, "应用", { showPage("apps") }),
            Triple(R.drawable.outline_edit_24, "卡片", { editCards() }),
            Triple(R.drawable.outline_brightness_4_24, "日夜", { toggleTheme() }),
            Triple(R.drawable.outline_wallpaper_24, "壁纸", { pickWallpaper() }),
            Triple(R.drawable.outline_visibility_24, "隐藏卡片", { toggleCards() }),
            Triple(R.drawable.outline_settings_24, "桌面设置", { showPage("settings") }),
        )
        shortcuts.chunked(4).forEach { chunk ->
            val line = row()
            chunk.forEach { (resource, label, action) ->
                weight(iconButton(resource, label, action = action), line, height = -1)
            }
            card.addView(line, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        card.addView(text("长按卡片右上角拖动排序", 12f, muted = true), lp())
        return card
    }

    private fun vehicleCard(): View {
        val card = cardShell("vehicle")
        val telemetry = row()
        telemetry.addView(icon(R.drawable.outline_directions_car_24, palette.muted), lp(dp(64), dp(64)))
        val values = row()
        listOf("--" to "km/h", "--" to "rpm", "--" to "挡位").forEach { (value, unit) ->
            val item = column().apply { gravity = Gravity.CENTER }
            item.addView(text(value, 30f, bold = true))
            gap(item, 8)
            item.addView(text(unit, 13f, muted = true))
            weight(item, values, height = -2)
        }
        weight(values, telemetry, height = -2)
        card.addView(telemetry, LinearLayout.LayoutParams(-1, 0, 1f))
        val temperatures = row().apply {
            background = panel(palette.soft, 12); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        weight(text("车内  --°C", 15f), temperatures, height = -2)
        temperatures.addView(text("车外  --°C", 15f))
        card.addView(temperatures, lp(-1, dp(42)))
        gap(card, 10)
        val climate = row()
        listOf("A/C", "AUTO", "除雾", "座椅").forEach { label ->
            weight(button(label) {}.apply {
                textSize = 14f; setPadding(dp(4), 0, dp(4), 0)
                isEnabled = false; alpha = 0.40f
                contentDescription = "$label，车辆接口未接入，不可控制"
            }, climate, height = dp(44))
        }
        card.addView(climate, lp())
        gap(card, 10)
        card.addView(text("车辆未连接 · 车控不可用", 13f, muted = true), lp())
        return card
    }

    private fun favoritesCard(): View {
        val card = cardShell("favorites")
        val favorites = prefs.favorites.mapNotNull { key -> apps.find { it.component == key } }
            .filterNot { it.component in prefs.hidden }
        if (favorites.isEmpty()) {
            val entry = column().apply { gravity = Gravity.CENTER }
            entry.addView(icon(R.drawable.outline_apps_24, palette.muted), lp(dp(38), dp(38)))
            gap(entry, 12)
            entry.addView(text("把常用应用放在这里", 16f))
            gap(entry, 8)
            entry.addView(text("应用中心长按图标即可添加", 13f, muted = true))
            card.addView(entry, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            val grid = column()
            favorites.chunked(3).forEach { chunk ->
                val line = row()
                repeat(3) { index ->
                    weight(chunk.getOrNull(index)?.let { appTile(it, compact = true) } ?: View(this),
                        line, height = -1)
                }
                grid.addView(line, LinearLayout.LayoutParams(-1, 0, 1f))
            }
            card.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        card.addView(button("全部应用") { showPage("apps") }.apply { textSize = 15f }, lp(-1, dp(44)))
        return card
    }

    private fun musicCard(): View {
        val card = cardShell("music")
        val metadata = row()
        val cover = FrameLayout(this).apply { background = panel(palette.soft, 14); clipToOutline = true }
        cover.addView(icon(R.drawable.outline_music_note_24, palette.accent),
            FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER))
        album = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = "当前歌曲封面"
        }
        cover.addView(album, FrameLayout.LayoutParams(-1, -1))
        cover.setOnClickListener { openRole("music") }
        cover.contentDescription = "打开音乐应用"
        metadata.addView(cover, lp(dp(96), dp(96)))
        metadata.addView(View(this), lp(dp(14), 1))
        val info = column()
        title = text("等待音乐播放", 21f, bold = true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }
        artist = text("点按封面打开音乐应用", 14f, muted = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        info.addView(title, lp())
        gap(info, 4)
        info.addView(artist, lp())
        gap(info, 6)
        val controls = row()
        previous = playbackButton("上一首", R.drawable.outline_skip_previous_24) { sendControl(PlaybackState.ACTION_SKIP_TO_PREVIOUS) }
        play = playbackButton("播放", R.drawable.outline_play_arrow_24, true) { togglePlayback() }
        next = playbackButton("下一首", R.drawable.outline_skip_next_24) { sendControl(PlaybackState.ACTION_SKIP_TO_NEXT) }
        listOf(previous, play, next).forEachIndexed { index, view ->
            if (index > 0) controls.addView(View(this), lp(dp(10), 1))
            weight(view!!, controls, height = dp(48))
        }
        info.addView(controls, lp(-1, dp(48)))
        weight(info, metadata, height = -2)
        card.addView(metadata, lp(-1, dp(100)))
        lyric = text("导入本地 LRC，同步当前歌词", 15f).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
        }
        card.addView(lyric, LinearLayout.LayoutParams(-1, 0, 1f))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(palette.accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(palette.soft)
            contentDescription = "歌曲播放进度，只读"
        }
        card.addView(progress, lp(-1, dp(4)))
        val timeline = row()
        position = text("0:00 / --:--", 12f, muted = true)
        weight(position!!, timeline, height = -2)
        importLyricsButton = text("导入歌词", 13f).apply {
            gravity = Gravity.CENTER
            isClickable = true; isFocusable = true; setOnClickListener { pickLyrics() }
        }
        timeline.addView(importLyricsButton, lp(dp(92), dp(48)))
        card.addView(timeline, lp(-1, dp(48)))
        gap(card, 6)
        mediaStatus = text("", 12f, muted = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        mediaStatus?.setOnClickListener { authorizeMedia() }
        mediaStatus?.contentDescription = "音乐状态，点按打开媒体访问授权设置"
        card.addView(mediaStatus, lp())
        return card
    }

    private fun buildNavigation() {
        val wide = resources.configuration.screenWidthDp >= 1000
        val body = if (wide) row() else column()
        val navigation = column().apply {
            background = glass(this); gravity = Gravity.CENTER
            setPadding(dp(24), dp(20), dp(24), dp(20))
        }
        navigation.addView(icon(R.drawable.outline_map_24, palette.accent), lp(dp(56), dp(56)))
        gap(navigation, 18)
        navigation.addView(text("导航应用入口", 26f, bold = true).apply { gravity = Gravity.CENTER })
        gap(navigation, 10)
        navigation.addView(text(apps.find { it.component == prefs.navigation }?.label ?: "尚未选择导航应用", 17f, muted = true).apply {
            gravity = Gravity.CENTER
        })
        gap(navigation, 16)
        navigation.addView(text("地图画中画尚未接入，导航将在外部应用打开", 15f, muted = true).apply {
            gravity = Gravity.CENTER; maxLines = 2
        })
        gap(navigation, 20)
        navigation.addView(button("打开导航", true) { openRole("navigation") }, lp(dp(220), dp(52)))
        gap(navigation, 10)
        navigation.addView(button("更换导航应用") { chooseApp("navigation") }, lp(dp(220), dp(52)))
        if (wide) {
            weight(musicCard(), body, 1f)
            body.addView(View(this), lp(dp(16), 1))
            weight(navigation, body, 2f)
            content.addView(body, lp(-1, -1))
        } else {
            val scroll = ScrollView(this)
            body.addView(musicCard(), lp(-1, dp(320)))
            gap(body, 12)
            body.addView(navigation, lp(-1, dp(340)))
            scroll.addView(body)
            content.addView(scroll, lp(-1, -1))
        }
    }

    private fun buildDock(): View {
        val items = row().apply {
            tag = "wallpaper:dock"
            setPadding(dp(10), dp(6), dp(10), dp(6)); background = glass(this, 18)
        }
        val screenWidth = resources.configuration.screenWidthDp
        val dock = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(items, ViewGroup.LayoutParams(-2, -1))
        }
        fun entry(resource: Int, label: String, selected: Boolean = false, action: () -> Unit) {
            items.addView(iconButton(resource, label, selected, action), lp(dp(if (screenWidth >= 1100) 78 else 58), -1))
        }
        entry(R.drawable.outline_home_24, "桌面", page == "home") { showPage("home") }
        if (screenWidth >= 900) entry(R.drawable.outline_directions_car_24, "车辆") { showIntegrationStatus() }
        if (screenWidth >= 600) entry(R.drawable.outline_map_24, "导航", page == "navigation") { showPage("navigation") }
        val media = row().apply {
            setPadding(dp(14), 0, dp(12), 0); background = panel(palette.soft, 14)
        }
        dockCover = icon(R.drawable.outline_music_note_24, palette.accent).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setOnClickListener { openRole("music") }; contentDescription = "打开音乐应用"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        media.addView(dockCover, lp(dp(42), dp(42)))
        media.addView(View(this), lp(dp(12), 1))
        dockTitle = text("等待音乐播放", 15f).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            setOnClickListener { openRole("music") }
        }
        media.addView(dockTitle, lp(dp(if (screenWidth >= 1500) 190 else if (screenWidth >= 900) 110 else 72), -2))
        dockPlay = icon(R.drawable.outline_play_arrow_24).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10)); contentDescription = "播放"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            isClickable = true; isFocusable = true; setOnClickListener { togglePlayback() }
        }
        media.addView(dockPlay, lp(dp(48), dp(48)))
        items.addView(media, lp(-2, -1).apply { marginStart = dp(12); marginEnd = dp(12) })
        entry(R.drawable.outline_apps_24, "应用", page == "apps") { showPage("apps") }
        val favorites = prefs.favorites.mapNotNull { key -> apps.find { it.component == key } }
            .filterNot { it.component in prefs.hidden }
            .take(if (screenWidth >= 1800) 4 else if (screenWidth >= 1200) 1 else 0)
        favorites.forEach { app ->
            items.addView(appTile(app, compact = true), lp(dp(86), -1))
        }
        if (screenWidth >= 1100) items.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        if (resources.configuration.screenWidthDp >= 1500) {
            val climate = text("--°C     A/C     AUTO     车控未接入", 15f, muted = true).apply {
                gravity = Gravity.CENTER; setPadding(dp(22), 0, dp(22), 0)
                contentDescription = "空调未接入，温度未知，无法控制"
            }
            items.addView(climate, lp(dp(330), -1))
        }
        entry(R.drawable.outline_brightness_4_24, "日夜") { toggleTheme() }
        if (screenWidth >= 900) entry(if (prefs.cardsVisible) R.drawable.outline_visibility_off_24 else R.drawable.outline_visibility_24,
            if (prefs.cardsVisible) "纯壁纸" else "显示卡片") { toggleCards() }
        entry(R.drawable.outline_edit_24, "编辑") { editCards() }
        entry(R.drawable.outline_settings_24, "设置", page == "settings") { showPage("settings") }
        return dock
    }

    private fun togglePlayback() {
        val snapshot = LauncherMedia.snapshot
        val action = if (snapshot.playback.playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
        sendControl(if (LauncherMedia.supports(action)) action else PlaybackState.ACTION_PLAY_PAUSE)
    }
    private fun toggleTheme() {
        prefs.theme = if (night) "day" else "night"
        render()
    }
    private fun toggleCards() {
        prefs.cardsVisible = !prefs.cardsVisible
        showPage("home")
    }
    private fun editCards() {
        val ids = prefs.cardOrder
        val hidden = prefs.hiddenCards.toMutableSet()
        AlertDialog.Builder(this).setTitle("桌面卡片")
            .setMultiChoiceItems(ids.map(LauncherLayout::label).toTypedArray(),
                ids.map { it !in hidden }.toBooleanArray()) { _, index, checked ->
                if (checked) hidden.remove(ids[index]) else hidden.add(ids[index])
            }.setPositiveButton("应用") { _, _ ->
                prefs.hiddenCards = hidden; prefs.cardsVisible = true; showPage("home")
            }.setNeutralButton("恢复默认") { _, _ ->
                prefs.cardOrder = LauncherLayout.cards; prefs.hiddenCards = emptySet()
                prefs.cardsVisible = true; showPage("home")
            }.setNegativeButton("取消", null).show()
    }
    private fun manageCard(id: String) {
        AlertDialog.Builder(this).setTitle(LauncherLayout.label(id))
            .setItems(arrayOf("向左移动", "向右移动", "隐藏卡片", "管理全部卡片")) { _, index ->
                val order = prefs.cardOrder
                val position = order.indexOf(id)
                when (index) {
                    0 -> prefs.cardOrder = LauncherLayout.move(order, id, order[(position - 1).coerceAtLeast(0)])
                    1 -> prefs.cardOrder = LauncherLayout.move(order, id, order[(position + 1).coerceAtMost(order.lastIndex)])
                    2 -> prefs.hiddenCards = prefs.hiddenCards + id
                    else -> { editCards(); return@setItems }
                }
                render()
            }.setNegativeButton("取消", null).show()
    }

    private fun updateMedia() {
        val snapshot = LauncherMedia.snapshot
        if (document != null && lyricKey != snapshot.key) {
            document = null
            lyricKey = ""
        }
        title.updateText(snapshot.title.ifBlank { "等待音乐播放" })
        dockTitle.updateText(snapshot.title.ifBlank { "打开音乐应用" })
        artist.updateText(snapshot.artist.ifBlank { if (snapshot.title.isBlank()) "点按封面打开音乐应用" else snapshot.packageName })
        if (!coverInitialized || displayedCover !== snapshot.cover) {
            album?.setImageBitmap(snapshot.cover)
            dockCover?.apply {
                if (snapshot.cover == null) {
                    setImageResource(R.drawable.outline_music_note_24); setColorFilter(palette.accent)
                } else {
                    clearColorFilter(); setImageBitmap(snapshot.cover)
                }
            }
            displayedCover = snapshot.cover
            coverInitialized = true
        }
        val now = snapshot.playback.positionAt(SystemClock.elapsedRealtime())
        lyric.updateText(document?.let { doc ->
            doc.lines.getOrNull(doc.activeIndex(now, prefs.lyricDelay))?.text?.ifBlank { "· · ·" }
                ?: "歌词即将开始"
        } ?: if (snapshot.key.isBlank()) "可导入本地 LRC，同步当前歌曲歌词" else "尚未绑定歌词 · 请选择当前歌曲的 LRC")
        val duration = snapshot.playback.durationMs
        progress?.progress = if (duration != null && duration > 0) ((now.toDouble() / duration) * 1000).toInt() else 0
        position.updateText(getString(R.string.playback_time, LauncherModel.timeLabel(now),
            duration?.let(LauncherModel::timeLabel) ?: "--:--"))
        fun enabled(view: View?, active: Boolean) {
            if (view != null && view.isEnabled != active) view.isEnabled = active
            view?.alpha = if (active) 1f else 0.35f
        }
        enabled(previous, LauncherMedia.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS))
        enabled(next, LauncherMedia.supports(PlaybackState.ACTION_SKIP_TO_NEXT))
        val action = if (snapshot.playback.playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
        enabled(play, LauncherMedia.supports(action) || LauncherMedia.supports(PlaybackState.ACTION_PLAY_PAUSE))
        play.updatePlaybackIcon(snapshot.playback.playing)
        enabled(dockPlay, LauncherMedia.supports(action) || LauncherMedia.supports(PlaybackState.ACTION_PLAY_PAUSE))
        dockPlay.updatePlaybackIcon(snapshot.playback.playing)
        enabled(importLyricsButton, snapshot.key.isNotBlank() && !importing)
        importLyricsButton.updateText(if (importing) "读取中…" else "导入歌词")
        mediaStatus.updateText(snapshot.message)
    }

    private fun sendControl(action: Long) {
        if (!LauncherMedia.control(action)) toast("播放器未开放此操作，请在音乐应用内控制")
        updateMedia()
    }

    private fun buildApps() {
        val surface = column().apply { background = glass(this); setPadding(dp(26), dp(14), dp(26), dp(18)) }
        content.addView(surface, lp(-1, -1))
        val tabs = row()
        val categories = listOf("all" to "全部应用", "favorites" to "我的常用", "third" to "第三方应用", "system" to "系统应用")
        val tabButtons = mutableListOf<TextView>()
        categories.forEach { (id, label) ->
            val tab = text(label, 19f, bold = appCategory == id).apply {
                gravity = Gravity.CENTER; isClickable = true; isFocusable = true
                contentDescription = label
                background = if (id == appCategory) panel(palette.soft, 12) else null
            }
            tabButtons.add(tab)
            weight(tab, tabs, height = dp(52))
        }
        val search = EditText(this).apply {
            hint = "搜索应用名称或包名"
            contentDescription = "搜索应用"
            textSize = 16f; setTextColor(palette.ink); setHintTextColor(palette.muted)
            isSingleLine = true; background = panel(palette.soft, 14)
            setPadding(dp(20), dp(12), dp(20), dp(12))
            setText(appsQuery)
        }
        if (resources.configuration.screenWidthDp >= 1000) {
            tabs.addView(search, lp(dp(310), dp(48)).apply { marginStart = dp(24) })
            surface.addView(tabs, lp())
        } else {
            surface.addView(tabs, lp())
            gap(surface, 8)
            surface.addView(search, lp(-1, dp(48)))
        }
        gap(surface, 12)
        surface.addView(text("点按打开 · 长按管理 / 加入常用", 13f, muted = true), lp())
        gap(surface, 12)
        val scroll = ScrollView(this)
        val grid = column().apply { tag = "apps:grid" }
        scroll.addView(grid)
        surface.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        fun fill() {
            grid.removeAllViews()
            val visible = LauncherModel.filterApps(apps, appsQuery, prefs.hidden).filter { app ->
                when (appCategory) {
                    "favorites" -> app.component in prefs.favorites
                    "third" -> !app.system
                    "system" -> app.system
                    else -> true
                }
            }
            if (visible.isEmpty()) {
                grid.addView(text(if (appCategory == "favorites") "还没有常用应用，请在全部应用中长按添加。"
                    else "没有匹配的应用。可以在设置里恢复隐藏应用。", 18f, muted = true))
            }
            val columns = if (resources.configuration.screenWidthDp < 1000) 3 else 6
            visible.chunked(columns).forEach { chunk ->
                val line = row()
                repeat(columns) { index ->
                    val tile = chunk.getOrNull(index)?.let { appTile(it) } ?: View(this)
                    val tileHeight = if (resources.configuration.screenHeightDp >= 900) 192 else 136
                    line.addView(tile, LinearLayout.LayoutParams(0, dp(tileHeight), 1f).apply {
                        marginEnd = dp(12); bottomMargin = dp(8)
                    })
                }
                grid.addView(line, lp())
            }
        }
        tabButtons.forEachIndexed { index, tab ->
            tab.setOnClickListener {
                appCategory = categories[index].first
                tabButtons.forEachIndexed { i, button ->
                    button.background = if (i == index) panel(palette.soft, 12) else null
                    button.typeface = Typeface.create(if (i == index) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
                    button.isSelected = i == index
                }
                fill()
            }
        }
        fill()
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                appsQuery = s.toString(); fill()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun appTile(app: LaunchableApp, compact: Boolean = false): View {
        val tall = resources.configuration.screenHeightDp >= 900
        val tile = column()
        tile.gravity = Gravity.CENTER
        tile.setPadding(dp(4), dp(4), dp(4), dp(4))
        val icon = ImageView(this)
        runCatching {
            icon.setImageDrawable(packageManager.getActivityIcon(ComponentName.unflattenFromString(app.component)!!))
        }
        val iconSize = if (compact) 34 else if (tall) 100 else 72
        tile.addView(icon, lp(dp(iconSize), dp(iconSize)))
        val label = text(app.label, if (compact) 12f else if (tall) 19f else 17f, bold = false).apply {
            maxLines = if (compact) 1 else 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(if (compact) 5 else 12), dp(2), 0)
        }
        tile.addView(label, lp(-1, -2))
        tile.isClickable = true; tile.isFocusable = true
        tile.contentDescription = "${app.label}，点按打开，长按管理"
        tile.setOnClickListener { launch(app) }
        tile.setOnLongClickListener { manageApp(app); true }
        return tile
    }

    private fun manageApp(app: LaunchableApp) {
        val favorite = app.component in prefs.favorites
        AlertDialog.Builder(this).setTitle(app.label).setItems(arrayOf(
            if (favorite) "移出常用应用" else "加入常用应用",
            "设为导航应用", "设为音乐应用", "应用信息", "从抽屉和常用栏隐藏",
        )) { _, index ->
            when (index) {
                0 -> {
                    if (!favorite && prefs.favorites.size >= LauncherModel.MAX_FAVORITES) {
                        toast("最多 6 个常用应用，请先移除一个")
                    } else prefs.favorites = LauncherModel.toggleFavorite(prefs.favorites, app.component)
                }
                1 -> prefs.navigation = app.component
                2 -> prefs.music = app.component
                3 -> safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
                4 -> prefs.hidden = prefs.hidden + app.component
            }
            render()
        }.setNegativeButton("取消", null).show()
    }

    private fun chooseApp(role: String) {
        val candidates = apps.filterNot { it.component in prefs.hidden }
        if (candidates.isEmpty()) { toast("没有可选应用，请安装后重新打开桌面"); return }
        AlertDialog.Builder(this).setTitle(if (role == "navigation") "选择导航应用" else "选择音乐应用")
            .setItems(candidates.map { "${it.label}  ·  ${it.packageName}" }.toTypedArray()) { _, index ->
                if (role == "navigation") prefs.navigation = candidates[index].component
                else prefs.music = candidates[index].component
                render()
            }.setNeutralButton("清除选择") { _, _ ->
                if (role == "navigation") prefs.navigation = "" else prefs.music = ""
                render()
            }.setNegativeButton("取消", null).show()
    }

    private fun openRole(role: String) {
        val key = if (role == "navigation") prefs.navigation else prefs.music
        val app = apps.find { it.component == key }
        if (app == null) chooseApp(role) else launch(app)
    }

    private fun launch(app: LaunchableApp) {
        if (!safeStart(AppCatalog.intent(app))) refreshApps()
    }

    private fun safeStart(intent: Intent): Boolean = try {
        startActivity(intent); true
    } catch (_: RuntimeException) {
        toast("系统没有开放这个入口，或应用已经不可用"); false
    }

    private fun buildSettings() {
        heading("桌面设置", "只修改本应用 · 所有配置请在停车时完成")
        val scroll = ScrollView(this)
        val settings = column().apply { setPadding(dp(24), dp(10), dp(24), dp(24)); background = glass(this) }
        scroll.addView(settings)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        fun setting(label: String, detail: String, action: String, callback: () -> Unit) {
            val line = row().apply { setPadding(0, dp(14), 0, dp(14)) }
            val copy = column()
            copy.addView(text(label, 21f, bold = true))
            gap(copy, 6)
            copy.addView(text(detail, 15f, muted = true))
            weight(copy, line, height = -2)
            line.addView(button(action, action = callback), lp(dp(150), dp(52)))
            settings.addView(line, lp())
        }
        setting("桌面外观", "日间通透 / 夜间深色 / 按本机时间 19:00–07:00 自动切换", "切换主题") {
            AlertDialog.Builder(this).setTitle("桌面外观")
                .setSingleChoiceItems(arrayOf("日间 · 通透", "夜间 · 深空", "自动 · 本机时间"),
                    listOf("day", "night", "auto").indexOf(prefs.theme)) { dialog, index ->
                    prefs.theme = listOf("day", "night", "auto")[index]
                    dialog.dismiss(); render()
                }.setNegativeButton("取消", null).show()
        }
        setting("桌面卡片", "快捷功能 / 车辆状态 / 音乐 / 常用应用；右上角长按拖动排序", "编辑卡片") { editCards() }
        setting("卡片不透明度", "当前 ${prefs.cardOpacity}%；影响卡片与底部 Dock，不开启全局悬浮窗", "调整") {
            val opacity = listOf(45, 60, 72, 85, 95)
            AlertDialog.Builder(this).setTitle("卡片不透明度")
                .setItems(opacity.map { "$it%" }.toTypedArray()) { _, index ->
                    prefs.cardOpacity = opacity[index]; render()
                }.setNegativeButton("取消", null).show()
        }
        setting("导航应用", apps.find { it.component == prefs.navigation }?.label ?: "尚未选择，仅打开外部应用", "选择") { chooseApp("navigation") }
        setting("音乐应用", apps.find { it.component == prefs.music }?.label ?: "尚未选择，媒体优先读取正在播放的会话", "选择") { chooseApp("music") }
        setting("音乐访问授权", "由系统手动授权；仅使用媒体会话，不读取或保存通知正文", "打开授权") { authorizeMedia() }
        setting("歌词时间校准", "当前 ${prefs.lyricDelay} ms；正值延后显示，换歌自动解绑", "调整") {
            val offsets = listOf(-3000L, -1000L, 0L, 1000L, 3000L)
            AlertDialog.Builder(this).setTitle("歌词延迟")
                .setItems(offsets.map { "${it} ms" }.toTypedArray()) { _, index ->
                    prefs.lyricDelay = offsets[index]; render()
                }.setNegativeButton("取消", null).show()
        }
        setting("本地壁纸", "选择设备上的图片；只保存缩小后的私有副本，不上传", "选择图片") { pickWallpaper() }
        setting("恢复内置壁纸", "恢复授权的海岛全景照片，不删除你的原始图片", "恢复") {
            worker.execute {
                val removed = runCatching {
                    val file = File(filesDir, "wallpaper.jpg")
                    require(!file.exists() || file.delete()) { "无法移除壁纸副本" }
                }
                handler.post {
                    if (!isDestroyed) removed.onSuccess { wallpaper = null; blurredWallpaper = null; render() }
                        .onFailure { toast("恢复背景失败") }
                }
            }
        }
        setting("前台保持亮屏", "仅在行境桌面可见时生效，不影响其他应用", if (prefs.keepScreenOn) "已开启" else "已关闭") {
            prefs.keepScreenOn = !prefs.keepScreenOn; updateScreenFlag(); render()
        }
        setting("隐藏应用", "已隐藏 ${prefs.hidden.size} 个；恢复后可在应用抽屉重新管理", "全部恢复") {
            prefs.hidden = emptySet(); render()
        }
        setting("常用应用", "最多 6 个，按加入顺序排列；卸载后入口自动隐藏", "清空常用") {
            prefs.favorites = emptyList(); render()
        }
        setting("设为默认桌面", "可选操作。由系统确认；车机可能不开放第三方 HOME", "系统设置") { requestHome() }
        setting("设备系统设置", "打开系统原有设置，不写入车辆配置", "打开") { safeStart(Intent(Settings.ACTION_SETTINGS)) }
        setting("车辆、天气与仪表", "本版未接入真实车辆数据、在线天气、内嵌地图或物理副屏", "功能说明") {
            showIntegrationStatus()
        }
    }

    private fun showIntegrationStatus() {
        AlertDialog.Builder(this).setTitle("行境桌面 · 功能边界").setMessage(
            "已实现：壁纸桌面、可增删和排序的卡片、常驻 Dock、分类应用/搜索/常用/隐藏、导航和音乐入口、标准媒体控制、本地 LRC、日夜主题、本地壁纸。\n\n" +
            "未实现：地图画中画/红绿灯、天气、CAN/油耗/空调、CarPlay 协议、全局悬浮窗、仪表投屏、车辆自动化。车辆卡片的 -- 表示数据未知，按钮无法控制车辆。\n\n" +
            "没有使用小八品牌、源码、授权服务或官网素材。仪表/环抱测试模块保持独立。请仅在停车时配置与测试。"
        ).setPositiveButton("知道了", null).show()
    }
    private fun updateScreenFlag() {
        if (prefs.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun requestHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles?.isRoleAvailable(RoleManager.ROLE_HOME) == true && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                @Suppress("DEPRECATION")
                try {
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), HOME_REQUEST)
                } catch (_: RuntimeException) { safeStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
                return
            }
        }
        safeStart(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    private fun authorizeMedia() {
        AlertDialog.Builder(this).setTitle("音乐会话访问")
            .setMessage("Android 将显示通知访问权限提示。行境仅用此授权访问播放器公开的 MediaSession，不读取通知内容。\n\n授权后在播放器开始播放。未发布标准会话的车机播放器仍可能无法显示。")
            .setPositiveButton("前往系统授权") { _, _ -> safeStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .setNegativeButton("取消", null).show()
    }

    private fun pickLyrics() {
        lyricImportKey = LauncherMedia.snapshot.key
        if (lyricImportKey.isBlank()) { toast("请先播放歌曲并开启音乐授权"); return }
        @Suppress("DEPRECATION")
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), LRC_REQUEST)
        } catch (_: RuntimeException) { toast("系统未提供文件选择器") }
    }

    private fun pickWallpaper() {
        @Suppress("DEPRECATION")
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), WALLPAPER_REQUEST)
        } catch (_: RuntimeException) { toast("系统未提供图片选择器") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            LRC_REQUEST -> importLyrics(uri, lyricImportKey)
            WALLPAPER_REQUEST -> importWallpaper(uri)
        }
    }

    internal fun importWallpaper(uri: Uri) {
        worker.execute {
            val result = runCatching {
                val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
                    val ratio = minOf(1.0, 2048.0 / maxOf(info.size.width, info.size.height))
                    decoder.setTargetSize((info.size.width * ratio).toInt().coerceAtLeast(1),
                        (info.size.height * ratio).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val file = android.util.AtomicFile(File(filesDir, "wallpaper.jpg"))
                val output = file.startWrite()
                try {
                    require(image.compress(Bitmap.CompressFormat.JPEG, 88, output)) { "图片保存失败" }
                    file.finishWrite(output)
                } catch (failure: Exception) {
                    file.failWrite(output); throw failure
                }
                image to blurWallpaperOrNull(image)
            }
            handler.post {
                if (!isDestroyed) result.onSuccess {
                    wallpaper = it.first; blurredWallpaper = it.second
                    render(); toast("已设置本地壁纸")
                }.onFailure { toast("图片读取失败：${it.javaClass.simpleName}") }
            }
        }
    }

    internal fun importLyrics(uri: Uri, track: String) {
        importing = true
        updateMedia()
        worker.execute {
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { LauncherModel.readLyrics(it).second }
                    ?: error("无法打开歌词文件")
            }
            handler.post {
                if (isDestroyed) return@post
                importing = false
                result.onSuccess {
                    if (track.isNotBlank() && LauncherMedia.snapshot.key == track) {
                        document = it; lyricKey = track; toast("已绑定当前歌曲，换歌后自动解绑")
                    } else toast("歌曲已经变化，请为当前歌曲重新选择歌词")
                }.onFailure { toast("导入失败：${it.message ?: it.javaClass.simpleName}") }
                updateMedia()
            }
        }
    }

    private fun loadWallpaper() {
        worker.execute {
            val images = runCatching {
                val bundled = assets.open("wallpaper-oia.jpg").use { BitmapFactory.decodeStream(it) }
                val file = File(filesDir, "wallpaper.jpg")
                val custom = if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                arrayOf(bundled, custom, bundled?.let(::blurWallpaperOrNull), custom?.let(::blurWallpaperOrNull))
            }.getOrNull()
            handler.post {
                if (!isDestroyed && images != null) {
                    bundledWallpaper = images[0]; wallpaper = images[1]
                    bundledBlur = images[2]; blurredWallpaper = images[3]; render()
                }
            }
        }
    }

    private fun blurWallpaperOrNull(image: Bitmap): Bitmap? = runCatching {
        WallpaperBlur.create(image)
    }.onFailure { android.util.Log.w("LauncherWallpaper", "Blur unavailable; using tint fallback", it) }
        .getOrNull()

    private fun toast(message: String) { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }

    companion object {
        internal const val LRC_REQUEST = 100
        internal const val WALLPAPER_REQUEST = 101
        private const val HOME_REQUEST = 102
    }
}
