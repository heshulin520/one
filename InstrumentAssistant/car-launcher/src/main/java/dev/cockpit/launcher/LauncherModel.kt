package dev.cockpit.launcher

import dev.instrument.core.LrcParser
import dev.instrument.core.LyricDocument
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

data class LaunchableApp(
    val component: String, val packageName: String, val label: String, val system: Boolean = false,
)

object LauncherModel {
    const val MAX_FAVORITES = 6
    const val MAX_LRC_BYTES = 1_048_576

    fun toggleFavorite(current: List<String>, component: String): List<String> =
        if (component in current) current.filterNot { it == component }
        else (current.distinct() + component).take(MAX_FAVORITES)

    fun filterApps(apps: List<LaunchableApp>, query: String, hidden: Set<String>): List<LaunchableApp> {
        val term = query.trim().lowercase(Locale.ROOT)
        return apps.filter {
            it.component !in hidden && (term.isEmpty() ||
                it.label.lowercase(Locale.ROOT).contains(term) ||
                it.packageName.lowercase(Locale.ROOT).contains(term))
        }
    }

    fun isNight(mode: String, hour: Int): Boolean = when (mode) {
        "night" -> true
        "auto" -> hour < 7 || hour >= 19
        else -> false
    }

    fun timeLabel(positionMs: Long): String {
        val seconds = positionMs.coerceAtLeast(0L) / 1000
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
    }

    fun readLyrics(input: InputStream): Pair<String, LyricDocument> {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (buffer.size() <= MAX_LRC_BYTES) {
            val count = input.read(chunk, 0, minOf(chunk.size, MAX_LRC_BYTES + 1 - buffer.size()))
            if (count < 0) break
            require(count > 0) { "无法读取歌词文件" }
            buffer.write(chunk, 0, count)
        }
        val bytes = buffer.toByteArray()
        require(bytes.size <= MAX_LRC_BYTES) { "歌词文件超过 1 MB" }
        require(bytes.isNotEmpty()) { "歌词文件为空" }
        require(!(bytes.size >= 2 && ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
            (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())))) { "请转换为 UTF-8 或 GB18030" }
        fun decode(charset: Charset) = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        val text = try { decode(Charsets.UTF_8) } catch (_: CharacterCodingException) {
            decode(Charset.forName("GB18030"))
        }
        return text to LrcParser.parse(text)
    }
}
