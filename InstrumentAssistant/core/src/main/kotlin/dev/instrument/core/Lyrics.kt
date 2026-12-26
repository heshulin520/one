package dev.instrument.core

data class LyricLine(val timeMs: Long, val text: String)

data class LyricDocument(val lines: List<LyricLine>, val offsetMs: Long = 0L) {
    fun activeIndex(positionMs: Long, delayMs: Long = 0L): Int {
        val time = positionMs.coerceAtLeast(0L) + offsetMs - delayMs.coerceIn(-60_000L, 60_000L)
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (lines[middle].timeMs <= time) {
                result = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return result
    }

    fun window(positionMs: Long, count: Int, delayMs: Long = 0L): List<Pair<String, Boolean>> {
        require(count in listOf(1, 3, 5))
        val current = activeIndex(positionMs, delayMs)
        return (-count / 2..count / 2).map { relative ->
            val index = current + relative
            (lines.getOrNull(index)?.text.orEmpty()) to (index == current && current >= 0)
        }
    }
}

object LrcParser {
    const val MAX_CHARACTERS = 262_144
    private val timestamp = Regex("""\[(\d{1,4}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
    private val offset = Regex("""^\[offset:([+-]?\d{1,7})]$""", RegexOption.IGNORE_CASE)

    fun parse(content: String): LyricDocument {
        require(content.length <= MAX_CHARACTERS) { "LRC is too large" }
        val collected = mutableListOf<LyricLine>()
        var offsetMs = 0L
        content.removePrefix("\uFEFF").lineSequence().forEachIndexed { number, raw ->
            require(number < 8192) { "Too many LRC lines" }
            val line = raw.trim()
            offset.matchEntire(line)?.let {
                offsetMs = it.groupValues[1].toLong().coerceIn(-600_000L, 600_000L)
                return@forEachIndexed
            }
            var cursor = 0
            val times = mutableListOf<Long>()
            while (true) {
                val match = timestamp.find(line, cursor) ?: break
                if (match.range.first != cursor) break
                val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                times += match.groupValues[1].toLong() * 60_000L +
                    match.groupValues[2].toLong() * 1000L + fraction
                cursor = match.range.last + 1
            }
            val text = line.substring(cursor).trim().take(500)
            times.forEach { collected += LyricLine(it, text) }
            require(collected.size <= 10_000) { "Too many timestamps" }
        }
        require(collected.isNotEmpty()) { "No valid LRC timestamps" }
        // A repeated timestamp uses its last supplied text; sorted input is not required.
        return LyricDocument(collected.associateBy { it.timeMs }.values.sortedBy { it.timeMs }, offsetMs)
    }
}
