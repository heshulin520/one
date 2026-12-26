package dev.cockpit.launcher

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.widget.EditText
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LauncherSmokeRunner : Instrumentation() {
    private var passed = 0
    private var phase = "startup"
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        val result = Bundle()
        var activity: LauncherActivity? = null
        var session: MediaSession? = null
        val store = targetContext.getSharedPreferences("cockpit", 0)
        val backup = store.all.toMap()
        val wallpaperFile = File(targetContext.filesDir, "wallpaper.jpg")
        val wallpaperBackup = if (wallpaperFile.exists()) wallpaperFile.readBytes() else null
        try {
            check(Build.HARDWARE in listOf("ranchu", "goldfish")) { "Emulator-only checks" }
            check(Build.VERSION.SDK_INT == 28) { "Android 9 checks only" }
            check(!wallpaperFile.exists() || wallpaperFile.delete()) { "Could not isolate test wallpaper" }
            store.edit().clear().commit()
            activity = startActivitySync(Intent(targetContext, LauncherActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as LauncherActivity
            val target = activity
            dismissFullScreenTip()
            val catalog = AppCatalog.load(targetContext)
            verify(catalog.isNotEmpty(), "Launcher package visibility returned no applications")
            verify(catalog.none { it.packageName == targetContext.packageName }, "Own icon in drawer")
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(targetContext.packageName)
            @Suppress("DEPRECATION")
            verify(targetContext.packageManager.queryIntentActivities(homeIntent, 0).isNotEmpty(), "Missing HOME declaration")
            @Suppress("DEPRECATION")
            val info = targetContext.packageManager.getPackageInfo(targetContext.packageName, PackageManager.GET_PERMISSIONS)
            verify(info.requestedPermissions.isNullOrEmpty(), "Unexpected permissions")
            await { texts(target).contains("常用应用") }
            runOnMainSync {
                LauncherPreferences(target).apply { theme = "day"; favorites = listOf(catalog.first().component) }
                target.showPage("home")
            }
            waitForIdleSync()
            await { texts(target).any { it == catalog.first().label } }
            verify(texts(target).any { it == catalog.first().label }, "Favorite did not render")
            checkDescriptionVisible(target, "上一首")
            checkDescriptionVisible(target, "下一首")
            checkVisible(target, "导入歌词")
            verify(textColor(target, "快捷功能") == CockpitPalette.forNight(false).ink,
                "Day palette did not apply")
            verify(read { LauncherLayout.cards.all { target.window.decorView.findViewWithTag<View>("card:$it")?.isShown == true } },
                "Default desktop cards missing")
            phase = "cached wallpaper glass"
            await { read { glassAt(target, "card:music")?.hasBackdrop == true } }
            val bundledBackdrop = read { checkNotNull(glassAt(target, "card:music")?.backdrop) }
            verify(read { LauncherLayout.cards.all {
                glassAt(target, "card:$it")?.backdrop === bundledBackdrop
            } }, "Desktop cards did not share cached wallpaper blur")
            verify(read {
                taggedViews(target.window.decorView, "wallpaper:dock").let { dock ->
                    dock.isNotEmpty() && dock.all { (it.background as? WallpaperGlassDrawable)?.backdrop === bundledBackdrop }
                }
            }, "Dock did not use the same cached wallpaper blur")
            verify(maxOf(bundledBackdrop.width, bundledBackdrop.height) <= 384, "Blur cache exceeded memory bound")
            phase = "Android 9 system bar recovery"
            @Suppress("DEPRECATION")
            val hiddenBars = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            await { read { target.window.decorView.hasWindowFocus() } }
            runOnMainSync {
                @Suppress("DEPRECATION")
                target.window.decorView.systemUiVisibility =
                    target.window.decorView.systemUiVisibility and hiddenBars.inv()
            }
            await { read {
                @Suppress("DEPRECATION")
                target.window.decorView.systemUiVisibility and hiddenBars == hiddenBars
            } }
            verify(read {
                @Suppress("DEPRECATION")
                target.window.decorView.systemUiVisibility and hiddenBars == hiddenBars
            }, "Foreground launcher did not recover cleared immersive flags")
            runOnMainSync { LauncherPreferences(target).cardOpacity = 45; target.showPage("home") }
            verify(read { glassAt(target, "card:music")?.backdrop === bundledBackdrop },
                "Opacity change rebuilt the bitmap blur")
            runOnMainSync { LauncherPreferences(target).cardOpacity = 72; target.showPage("home") }
            checkVisible(target, "编辑")
            checkVisible(target, "设置")
            saveScreen("launcher-day.png", target)
            phase = "maximum favorites layout"
            runOnMainSync {
                LauncherPreferences(target).favorites = catalog.take(LauncherModel.MAX_FAVORITES).map { it.component }
                target.showPage("home")
            }
            waitForIdleSync()
            val expectedFavorites = catalog.take(LauncherModel.MAX_FAVORITES)
            verify(read { LauncherPreferences(target).favorites.size == expectedFavorites.size }, "Maximum favorites were not saved")
            verify(read {
                val card = checkNotNull(target.window.decorView.findViewWithTag<View>("card:favorites"))
                expectedFavorites.all { it.label in textsIn(card) }
            }, "Favorites card did not render every saved application")
            checkDescriptionVisible(target, "编辑")
            checkDescriptionVisible(target, "设置")
            saveScreen("launcher-max-favorites.png", target)
            runOnMainSync { LauncherPreferences(target).favorites = listOf(catalog.first().component) }
            phase = "wallpaper mode"
            runOnMainSync { LauncherPreferences(target).theme = "night"; target.showPage("home") }
            verify(textColor(target, "快捷功能") == CockpitPalette.forNight(true).ink,
                "Night palette did not apply")
            saveScreen("launcher-night.png", target)
            runOnMainSync {
                checkNotNull(findDescription(target.window.decorView, "纯壁纸")).performClick()
            }
            verify(read { target.window.decorView.findViewWithTag<View>("card:music")?.isShown == false },
                "Wallpaper-only mode still showed cards")
            checkVisible(target, "显示卡片")
            saveScreen("launcher-wallpaper.png", target)
            runOnMainSync { checkNotNull(findDescription(target.window.decorView, "显示卡片")).performClick() }
            verify(read { LauncherPreferences(target).cardsVisible }, "Dock did not restore cards")
            phase = "card order"
            runOnMainSync {
                LauncherPreferences(target).apply {
                    cardsVisible = true; hiddenCards = setOf("vehicle")
                    cardOrder = listOf("music", "quick", "vehicle", "favorites")
                }
                target.showPage("home")
            }
            verify(read { target.window.decorView.findViewWithTag<View>("card:vehicle") == null }, "Hidden card still rendered")
            if (target.resources.configuration.screenWidthDp >= 1200) {
                await { read { target.window.decorView.findViewWithTag<View>("card:music").width > 0 } }
                verify(read {
                    target.window.decorView.findViewWithTag<View>("card:music").left <
                        target.window.decorView.findViewWithTag<View>("card:quick").left
                }, "Card order did not apply to screen")
            }
            runOnMainSync {
                LauncherPreferences(target).apply { hiddenCards = emptySet(); cardOrder = LauncherLayout.cards }
                target.showPage("home")
                checkNotNull(findDescription(target.window.decorView, "应用")).performClick()
            }
            verify(texts(target).contains(catalog.first().label), "Drawer did not render apps")
            verify(texts(target).contains("系统应用") && texts(target).contains("第三方应用"), "Missing app categories")
            runOnMainSync { checkNotNull(findText(target.window.decorView, "系统应用")).performClick() }
            val systemApp = catalog.firstOrNull { it.system }
            if (systemApp != null) verify(texts(target).contains(systemApp.label), "System apps tab is empty")
            val thirdApp = catalog.firstOrNull { !it.system }
            if (thirdApp != null) verify(!read {
                textsIn(target.window.decorView.findViewWithTag<View>("apps:grid")).contains(thirdApp.label)
            }, "System apps tab leaked third-party apps")
            runOnMainSync { checkNotNull(findText(target.window.decorView, "全部应用")).performClick() }
            phase = "app search"
            runOnMainSync {
                (checkNotNull(findDescription(target.window.decorView, "搜索应用")) as EditText)
                    .setText(catalog.first().packageName)
            }
            verify(read {
                textsIn(target.window.decorView.findViewWithTag<View>("apps:grid")).contains(catalog.first().label)
            }, "Package-name search lost matching application")
            val otherApp = catalog.firstOrNull { !it.packageName.contains(catalog.first().packageName, ignoreCase = true) }
            if (otherApp != null) verify(!read {
                textsIn(target.window.decorView.findViewWithTag<View>("apps:grid")).contains(otherApp.label)
            }, "Search displayed an unrelated application")
            runOnMainSync { (checkNotNull(findDescription(target.window.decorView, "搜索应用")) as EditText).setText("") }
            saveScreen("launcher-apps.png", target)
            phase = "navigation and settings"
            runOnMainSync { target.showPage("navigation") }
            verify(texts(target).contains("地图画中画尚未接入，导航将在外部应用打开"), "Navigation status not honest")
            checkVisible(target, "打开导航")
            saveScreen("launcher-navigation.png", target)
            runOnMainSync { target.showPage("settings") }
            verify(texts(target).contains("音乐访问授权"), "Missing media authorization settings")
            verify(texts(target).any { it.contains("本版未接入真实车辆数据") }, "Missing honest integration status")
            saveScreen("launcher-settings.png", target)
            runOnMainSync { target.onBackPressed() }
            verify(texts(target).contains("常用应用"), "Back did not return home")
            phase = "Dock card editor"
            waitForIdleSync()
            runOnMainSync { checkNotNull(findDescription(target.window.decorView, "编辑")).performClick() }
            await { uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText("桌面卡片")?.isNotEmpty() == true }
            verify(uiAutomation.rootInActiveWindow?.let { root ->
                root.findAccessibilityNodeInfosByText("桌面卡片").isNotEmpty()
            } == true, "Dock edit button did not open card editor")
            uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            waitForIdleSync()

            phase = "MediaSession connection"
            val playCalls = AtomicInteger()
            val skipCalls = AtomicInteger()
            runOnMainSync {
                LauncherPreferences(target).music = "${targetContext.packageName}/.LauncherActivity"
                val source = MediaSession(targetContext, "CockpitRuntimeTest")
                session = source
                source.setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        playCalls.incrementAndGet()
                        source.setPlaybackState(playback(PlaybackState.STATE_PLAYING))
                    }
                    override fun onSkipToNext() { skipCalls.incrementAndGet() }
                })
                source.setMetadata(metadata("A"))
                source.setPlaybackState(playback(PlaybackState.STATE_PAUSED))
                source.isActive = true
            }
            await { read { LauncherMedia.snapshot.title == "原创测试音轨 A" } }
            await { texts(target).contains("原创测试音轨 A") }
            verify(read { LauncherMedia.snapshot.connected }, "Listener did not connect")
            verify(read { LauncherMedia.supports(PlaybackState.ACTION_PLAY) }, "Missing published play capability")
            verify(!read { LauncherMedia.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS) }, "Unpublished capability was enabled")
            phase = "media UI controls"
            await { read { findDescription(target.window.decorView, "播放")?.isEnabled == true } }
            verify(read { checkNotNull(findDescription(target.window.decorView, "播放")).performClick() }, "Play button did not dispatch")
            await { playCalls.get() == 1 }
            verify(playCalls.get() == 1, "Real MediaSession play callback did not run")
            verify(read { checkNotNull(findDescription(target.window.decorView, "下一首")).performClick() }, "Next button did not dispatch")
            await { skipCalls.get() == 1 }
            verify(skipCalls.get() == 1, "Real MediaSession next callback did not run")
            runOnMainSync { session?.setPlaybackState(playback(PlaybackState.STATE_PAUSED)) }
            await { read { !LauncherMedia.snapshot.playback.playing } }
            phase = "lyrics import and track change"
            val lrc = File(targetContext.cacheDir, "launcher-runtime.lrc")
            lrc.writeText("[00:00]本地歌词同步验证\n[00:08]后续歌词\n", Charsets.UTF_8)
            val key = read { LauncherMedia.snapshot.key }
            runOnMainSync { target.importLyrics(Uri.fromFile(lrc), key) }
            await { texts(target).contains("本地歌词同步验证") }
            verify(texts(target).contains("本地歌词同步验证"), "Imported LRC did not synchronize")
            SystemClock.sleep(3800) // Let the import confirmation Toast leave the QA screenshot.
            saveScreen("launcher-media-test.png", target)
            runOnMainSync { session?.setMetadata(metadata("B")) }
            await { texts(target).contains("原创测试音轨 B") && !texts(target).contains("本地歌词同步验证") }
            verify(!texts(target).contains("本地歌词同步验证"), "Old lyrics survived a track change")
            phase = "local wallpaper decode and blur"
            val customFile = File(targetContext.cacheDir, "launcher-original-wallpaper-test.png")
            val custom = Bitmap.createBitmap(300, 120, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(80, 110, 140))
            }
            customFile.outputStream().use { check(custom.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            custom.recycle()
            runOnMainSync {
                target.importWallpaper(Uri.fromFile(customFile))
            }
            await { read {
                glassAt(target, "card:music")?.let { it.hasBackdrop && it.backdrop !== bundledBackdrop } == true
            } }
            val customBackdrop = read { checkNotNull(glassAt(target, "card:music")?.backdrop) }
            verify(wallpaperFile.length() > 0, "Local wallpaper private copy was not saved")
            verify(customBackdrop.width == 300 && customBackdrop.height == 120,
                "Local wallpaper blur does not match decoded image")
            verify(read { LauncherLayout.cards.all { glassAt(target, "card:$it")?.backdrop === customBackdrop } },
                "Custom wallpaper cards reused stale bundled blur")
            SystemClock.sleep(3800)
            saveScreen("launcher-custom-wallpaper-test.png", target)
            runOnMainSync {
                target.showPage("settings")
                checkNotNull(findDescription(target.window.decorView, "恢复")).performClick()
            }
            await { !wallpaperFile.exists() }
            await { read {
                taggedViews(target.window.decorView, "wallpaper:dock").all {
                    (it.background as? WallpaperGlassDrawable)?.backdrop === bundledBackdrop
                }
            } }
            runOnMainSync { target.showPage("home") }
            verify(read { glassAt(target, "card:music")?.backdrop === bundledBackdrop },
                "Restore did not return to bundled wallpaper blur")
            result.putString("stream", "$passed launcher runtime checks passed; HOME, permissions, cards, cached glass, opacity, local wallpaper decode/restore, reorder, wallpaper mode, persistent Dock, app categories, navigation status, settings, MediaSession callbacks, LRC and track unbinding\n")
            finish(Activity.RESULT_OK, result)
        } catch (failure: Throwable) {
            activity?.let { target -> runCatching { saveScreen("launcher-failed.png", target) } }
            result.putString("stream", "Launcher runtime checks failed after $passed checks, phase=$phase:\n${failure.stackTraceToString()}\n")
            finish(Activity.RESULT_CANCELED, result)
        } finally {
            session?.let { source -> runOnMainSync { source.release() } }
            val editor = store.edit().clear()
            backup.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Long -> editor.putLong(key, value)
                    is Int -> editor.putInt(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            editor.commit()
            activity?.let { target -> runOnMainSync { target.finish() } }
            if (wallpaperBackup != null) wallpaperFile.writeBytes(wallpaperBackup)
            else check(!wallpaperFile.exists() || wallpaperFile.delete())
        }
    }

    private fun metadata(id: String): MediaMetadata = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
        .putString(MediaMetadata.METADATA_KEY_TITLE, "原创测试音轨 $id")
        .putString(MediaMetadata.METADATA_KEY_ARTIST, "模拟器测试会话 · 不播放音频")
        .putLong(MediaMetadata.METADATA_KEY_DURATION, 10000).build()
    private fun playback(state: Int): PlaybackState = PlaybackState.Builder()
        .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT)
        .setState(state, 1200, 1f, SystemClock.elapsedRealtime()).build()
    private fun verify(condition: Boolean, message: String) { check(condition) { message }; passed++ }
    private fun dismissFullScreenTip() {
        waitForIdleSync()
        SystemClock.sleep(3000)
        val root = uiAutomation.rootInActiveWindow ?: return
        if (root.findAccessibilityNodeInfosByText("Viewing full screen").isEmpty()) return
        val button = root.findAccessibilityNodeInfosByText("GOT IT").firstOrNull() ?: return
        check(button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Could not confirm Android full-screen tutorial" }
        waitForIdleSync()
    }
    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 12000
        while (!condition()) {
            check(SystemClock.uptimeMillis() < deadline) { "Asynchronous launcher check timed out" }
            SystemClock.sleep(100)
        }
    }
    private fun texts(target: Activity): List<String> = read { textsIn(target.window.decorView) }
    private fun textsIn(view: View): List<String> =
        (if (view is TextView) listOf(view.text.toString()) else emptyList()) +
            (if (view is ViewGroup) (0 until view.childCount).flatMap { textsIn(view.getChildAt(it)) } else emptyList())
    private fun glassAt(target: Activity, tag: String) =
        target.window.decorView.findViewWithTag<View>(tag)?.background as? WallpaperGlassDrawable
    private fun taggedViews(view: View, tag: String): List<View> =
        (if (view.tag == tag) listOf(view) else emptyList()) +
            (if (view is ViewGroup) (0 until view.childCount).flatMap { taggedViews(view.getChildAt(it), tag) } else emptyList())
    private fun checkVisible(target: Activity, label: String) {
        read {
            val view = checkNotNull(findText(target.window.decorView, label)) { "Missing $label" }
            val visible = Rect()
            verify(view.getGlobalVisibleRect(visible) && visible.height() >= view.height - 2 &&
                visible.width() >= view.width - 2, "$label clipped by screen bounds")
        }
    }
    private fun checkDescriptionVisible(target: Activity, label: String) {
        read {
            val view = checkNotNull(findDescription(target.window.decorView, label)) { "Missing $label" }
            val visible = Rect()
            verify(view.getGlobalVisibleRect(visible) && visible.height() >= view.height - 2 &&
                visible.width() >= view.width - 2, "$label clipped by screen bounds")
        }
    }
    private fun findText(view: View, label: String): TextView? {
        if (view is TextView && view.text.toString() == label) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findText(view.getChildAt(index), label)?.let { return it }
        }
        return null
    }
    private fun findDescription(view: View, label: String): View? {
        if (view.contentDescription?.toString() == label) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findDescription(view.getChildAt(index), label)?.let { return it }
        }
        return null
    }
    private fun textColor(target: Activity, label: String): Int =
        read { checkNotNull(findText(target.window.decorView, label)).currentTextColor }
    private fun <T> read(block: () -> T): T {
        val result = AtomicReference<T>()
        runOnMainSync { result.set(block()) }
        return result.get()
    }
    private fun saveScreen(name: String, target: Activity) {
        val frame = CountDownLatch(1)
        runOnMainSync {
            target.window.decorView.postOnAnimation {
                target.window.decorView.postOnAnimation { frame.countDown() }
            }
        }
        check(frame.await(5, TimeUnit.SECONDS)) { "UI frame did not commit before screenshot" }
        waitForIdleSync()
        uiAutomation.waitForIdle(200, 5000)
        // This emulator presents GPU buffers later than its hierarchy/frame callbacks.
        SystemClock.sleep(2500)
        val folder = File(targetContext.filesDir, "launcher-screenshots")
        check(folder.isDirectory || folder.mkdirs())
        val bitmap = checkNotNull(uiAutomation.takeScreenshot())
        File(folder, name).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        SystemClock.sleep(100)
    }
}
