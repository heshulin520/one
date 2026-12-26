package dev.instrument.assistant.media

import android.content.ComponentName
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import dev.instrument.core.PlaybackSample

class MediaAccessService : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())
    private var controllers = emptyList<MediaController>()
    private var listening = false
    private var coverSource: Bitmap? = null
    private var boundedCover: Bitmap? = null
    private val manager get() = getSystemService(MediaSessionManager::class.java)
    private val component get() = ComponentName(this, MediaAccessService::class.java)
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { attach(it.orEmpty()) }
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishTrack()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishTrack()
        override fun onSessionDestroyed() = refresh()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        try {
            if (!listening) {
                manager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
                listening = true
            }
            refresh()
        } catch (_: SecurityException) {
            detach()
            MediaRepository.publish(false, MediaTrack(), "系统未授权媒体会话访问")
        }
    }

    private fun refresh() {
        try {
            attach(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            detach()
            MediaRepository.publish(false, MediaTrack(), "媒体授权已撤销，请重新开启")
        }
    }

    private fun attach(sessions: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = sessions
        controllers.forEach { it.registerCallback(callback, handler) }
        publishTrack()
    }

    private fun publishTrack() {
        val selected = controllers.filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            .maxByOrNull { it.playbackState?.lastPositionUpdateTime ?: 0L }
            ?: controllers.firstOrNull { !it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() }
            ?: controllers.firstOrNull()
        if (selected == null) {
            coverSource = null
            boundedCover = null
            MediaRepository.publish(true, MediaTrack(), "服务已连接，等待音乐应用发布 MediaSession")
            return
        }
        val metadata = selected.metadata
        val state = selected.playbackState
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L }
        // Only use bitmap metadata. Never fetch artwork URIs or keep a previous track's cover.
        val cover = runCatching {
            metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }.getOrNull()?.takeUnless { it.isRecycled }
        if (cover !== coverSource) {
            coverSource = cover
            boundedCover = cover?.let {
                val ratio = 512.0 / maxOf(it.width, it.height)
                if (ratio >= 1) it else Bitmap.createScaledBitmap(it,
                    (it.width * ratio).toInt().coerceAtLeast(1), (it.height * ratio).toInt().coerceAtLeast(1), true)
            }
        }
        val track = MediaTrack(
            packageName = selected.packageName,
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(),
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
            mediaId = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID).orEmpty(),
            cover = boundedCover,
            playback = PlaybackSample(
                positionMs = state?.position ?: 0L,
                updatedAtMs = state?.lastPositionUpdateTime ?: 0L,
                speed = state?.playbackSpeed?.toDouble() ?: 1.0,
                playing = state?.state == PlaybackState.STATE_PLAYING,
                durationMs = duration,
            ),
        )
        MediaRepository.publish(true, track, "只读 MediaSession · ${selected.packageName}")
    }

    private fun detach() {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = emptyList()
        coverSource = null
        boundedCover = null
        if (listening) manager.removeOnActiveSessionsChangedListener(sessionsListener)
        listening = false
    }

    override fun onListenerDisconnected() {
        detach()
        MediaRepository.publish(false, MediaTrack(), "媒体读取服务未连接")
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        detach()
        MediaRepository.publish(false, MediaTrack(), "媒体读取服务已停止")
        super.onDestroy()
    }
}
