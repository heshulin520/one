package dev.cockpit.launcher

import android.content.ComponentName
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import dev.instrument.core.PlaybackSample

data class MediaSnapshot(
    val connected: Boolean = false,
    val key: String = "",
    val title: String = "",
    val artist: String = "",
    val packageName: String = "",
    val cover: Bitmap? = null,
    val playback: PlaybackSample = PlaybackSample(),
    val actions: Long = 0L,
    val message: String = "开启音乐授权，读取播放器公开的媒体会话",
)

object LauncherMedia {
    var snapshot = MediaSnapshot()
        internal set
    internal var controller: MediaController? = null
    fun supports(action: Long) = controller != null && snapshot.connected && snapshot.actions and action != 0L
    fun control(action: Long): Boolean {
        if (!supports(action)) return false
        return try {
            val controls = controller?.transportControls ?: return false
            when (action) {
                PlaybackState.ACTION_PLAY -> controls.play()
                PlaybackState.ACTION_PAUSE -> controls.pause()
                PlaybackState.ACTION_PLAY_PAUSE -> {
                    if (snapshot.playback.playing) controls.pause() else controls.play()
                }
                PlaybackState.ACTION_SKIP_TO_PREVIOUS -> controls.skipToPrevious()
                PlaybackState.ACTION_SKIP_TO_NEXT -> controls.skipToNext()
                else -> return false
            }
            true
        } catch (_: RuntimeException) {
            snapshot = snapshot.copy(actions = 0, message = "播放器未接受控制，请在音乐应用内操作")
            false
        }
    }
}

class LauncherMediaService : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())
    private var controllers = emptyList<MediaController>()
    private var listening = false
    private var source: Bitmap? = null
    private var cover: Bitmap? = null
    private val manager get() = getSystemService(MediaSessionManager::class.java)
    private val component get() = ComponentName(this, LauncherMediaService::class.java)
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { attach(it.orEmpty()) }
    private val preferencesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "music") publish()
    }
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() = refresh()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        try {
            if (!listening) {
                manager.addOnActiveSessionsChangedListener(listener, component, handler)
                getSharedPreferences("cockpit", MODE_PRIVATE)
                    .registerOnSharedPreferenceChangeListener(preferencesListener)
                listening = true
            }
            refresh()
        } catch (_: SecurityException) { reset("系统未授予媒体会话访问权限") }
    }

    private fun refresh() {
        try { attach(manager.getActiveSessions(component)) }
        catch (_: SecurityException) { reset("音乐授权已撤销") }
    }

    private fun attach(sessions: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = sessions
        controllers.forEach { it.registerCallback(callback, handler) }
        publish()
    }

    private fun publish() {
        val preferred = ComponentName.unflattenFromString(LauncherPreferences(this).music)?.packageName
        val candidates = controllers.filter { it.packageName == preferred }.ifEmpty { controllers }
        val selected = candidates.filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            .maxByOrNull { it.playbackState?.lastPositionUpdateTime ?: 0L }
            ?: candidates.firstOrNull { !it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() }
            ?: candidates.firstOrNull()
        LauncherMedia.controller = selected
        if (selected == null) {
            source = null
            cover = null
            LauncherMedia.snapshot = MediaSnapshot(connected = true,
                message = "已授权，等待播放器发布 MediaSession")
            return
        }
        val metadata = selected.metadata
        val state = selected.playbackState
        val bitmap = runCatching {
            metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }.getOrNull()?.takeUnless { it.isRecycled }
        if (bitmap !== source) {
            source = bitmap
            cover = bitmap?.let {
                val ratio = 512.0 / maxOf(it.width, it.height)
                if (ratio >= 1.0) it else Bitmap.createScaledBitmap(it,
                    (it.width * ratio).toInt().coerceAtLeast(1),
                    (it.height * ratio).toInt().coerceAtLeast(1), true)
            }
        }
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        val mediaId = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID).orEmpty()
        LauncherMedia.snapshot = MediaSnapshot(
            connected = true,
            key = if (title.isBlank()) "" else "${selected.packageName}|$mediaId|$title|$artist",
            title = title,
            artist = artist,
            packageName = selected.packageName,
            cover = cover,
            actions = state?.actions ?: 0L,
            playback = PlaybackSample(state?.position ?: 0,
                state?.lastPositionUpdateTime ?: 0, state?.playbackSpeed?.toDouble() ?: 1.0,
                state?.state == PlaybackState.STATE_PLAYING,
                metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 }),
            message = "标准 MediaSession · ${selected.packageName}",
        )
    }

    private fun reset(message: String) {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = emptyList()
        if (listening) {
            runCatching { manager.removeOnActiveSessionsChangedListener(listener) }
            getSharedPreferences("cockpit", MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(preferencesListener)
        }
        listening = false
        source = null
        cover = null
        LauncherMedia.controller = null
        LauncherMedia.snapshot = MediaSnapshot(message = message)
    }

    override fun onListenerDisconnected() {
        reset("音乐访问服务已断开")
        super.onListenerDisconnected()
    }
    override fun onDestroy() {
        reset("音乐访问服务已停止")
        super.onDestroy()
    }
}
