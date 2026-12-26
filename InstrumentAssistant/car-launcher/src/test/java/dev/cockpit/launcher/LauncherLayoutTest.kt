package dev.cockpit.launcher

import org.junit.Assert.*
import org.junit.Test

class LauncherLayoutTest {
    @Test fun normalizesMissingDuplicateAndUnknownCards() {
        assertEquals(listOf("music", "quick", "vehicle", "favorites"),
            LauncherLayout.normalizeOrder(listOf("music", "music", "unknown")))
    }
    @Test fun emptyOrderRestoresDefaultCards() {
        assertEquals(LauncherLayout.cards, LauncherLayout.normalizeOrder(emptyList()))
    }
    @Test fun movingRightAndLeftKeepsAllCards() {
        val right = LauncherLayout.move(LauncherLayout.cards, "quick", "music")
        assertEquals(listOf("vehicle", "music", "quick", "favorites"), right)
        assertEquals(LauncherLayout.cards, LauncherLayout.move(right, "quick", "vehicle"))
    }
    @Test fun invalidDragDoesNotChangeOrder() {
        assertEquals(LauncherLayout.cards, LauncherLayout.move(LauncherLayout.cards, "unknown", "music"))
        assertEquals(LauncherLayout.cards, LauncherLayout.move(LauncherLayout.cards, "quick", "quick"))
    }
    @Test fun bottomObstructionTracksActualWindowAndBoundsInvalidFrames() {
        assertEquals(0, LauncherLayout.bottomObstruction(0, 600, 600))
        assertEquals(48, LauncherLayout.bottomObstruction(0, 600, 552))
        assertEquals(48, LauncherLayout.bottomObstruction(24, 600, 576))
        assertEquals(0, LauncherLayout.bottomObstruction(0, 600, 1000))
        assertEquals(600, LauncherLayout.bottomObstruction(0, 600, -1))
        assertEquals(600, LauncherLayout.bottomObstruction(Int.MAX_VALUE, 600, Int.MIN_VALUE))
        assertThrows(IllegalArgumentException::class.java) {
            LauncherLayout.bottomObstruction(0, -1, 0)
        }
    }
}
