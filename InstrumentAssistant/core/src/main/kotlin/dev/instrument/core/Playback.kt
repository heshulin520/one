package dev.instrument.core

data class PlaybackSample(
    val positionMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val speed: Double = 1.0,
    val playing: Boolean = false,
    val durationMs: Long? = null,
) {
    fun positionAt(nowMs: Long): Long {
        val elapsed = if (playing && updatedAtMs > 0L) (nowMs - updatedAtMs).coerceAtLeast(0L) else 0L
        val rate = if (speed.isFinite()) speed.coerceIn(-8.0, 8.0) else 0.0
        val estimate = (positionMs.coerceAtLeast(0L) + elapsed * rate).toLong().coerceAtLeast(0L)
        return durationMs?.takeIf { it > 0L }?.let { estimate.coerceAtMost(it) } ?: estimate
    }
}
