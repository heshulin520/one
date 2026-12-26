package dev.instrument.assistant.media

import android.graphics.Bitmap
import dev.instrument.core.PlaybackSample

data class MediaTrack(
    val packageName: String = "",
    val title: String = "",
    val artist: String = "",
    val mediaId: String = "",
    val playback: PlaybackSample = PlaybackSample(),
    val cover: Bitmap? = null,
) {
    val key: String get() = "$packageName|$mediaId|$title|$artist"
}

object MediaRepository {
    var connected: Boolean = false
        private set
    var track: MediaTrack = MediaTrack()
        private set
    var message: String = "尚未连接媒体读取服务"
        private set

    // Only the service's main-thread callbacks publish; notification contents are never read.
    fun publish(connected: Boolean, track: MediaTrack, message: String) {
        this.connected = connected
        this.track = track
        this.message = message
    }
}
