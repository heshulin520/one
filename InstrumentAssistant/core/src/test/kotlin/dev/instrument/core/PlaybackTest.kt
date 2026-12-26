package dev.instrument.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackTest {
    @Test fun interpolatesMonotonicPosition() {
        assertEquals(1500L, PlaybackSample(1000, 100, 1.0, true).positionAt(600))
    }
    @Test fun respectsPauseSpeedAndDuration() {
        assertEquals(1000L, PlaybackSample(1000, 100, 1.0, false).positionAt(600))
        assertEquals(2000L, PlaybackSample(1000, 100, 2.0, true).positionAt(600))
        assertEquals(1700L, PlaybackSample(1000, 100, 2.0, true, 1700).positionAt(600))
    }
    @Test fun clampsFutureClockUnknownPositionAndBadRate() {
        assertEquals(1000L, PlaybackSample(1000, 1000, 1.0, true).positionAt(600))
        assertEquals(0L, PlaybackSample(-1).positionAt(600))
        assertEquals(1000L, PlaybackSample(1000, 100, Double.NaN, true).positionAt(600))
    }
}
