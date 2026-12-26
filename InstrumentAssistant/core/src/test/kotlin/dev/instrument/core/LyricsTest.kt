package dev.instrument.core

import org.junit.Assert.*
import org.junit.Test

class LyricsTest {
    @Test fun parsesBomMetadataFractionsAndMultipleTags() {
        val document = LrcParser.parse("\uFEFF[ti:Original]\n[offset:-250]\n[00:02.5][00:03.050]hello\n[00:01]first")
        assertEquals(listOf(1000L, 2500L, 3050L), document.lines.map { it.timeMs })
        assertEquals(-250L, document.offsetMs)
        assertEquals("hello", document.lines.last().text)
    }

    @Test fun boundariesSeekAndEmbeddedOffset() {
        val document = LrcParser.parse("[offset:200]\n[00:01]one\n[00:02]two")
        assertEquals(-1, document.activeIndex(799))
        assertEquals(0, document.activeIndex(800))
        assertEquals(1, document.activeIndex(1800))
        assertEquals(0, document.activeIndex(1000))
    }

    @Test fun positiveUserDelayShowsLineLater() {
        val document = LrcParser.parse("[00:01]one")
        assertEquals(-1, document.activeIndex(1200, 300))
        assertEquals(0, document.activeIndex(1300, 300))
        assertEquals(0, document.activeIndex(700, -300))
    }

    @Test fun duplicateUsesLastTextAndBlankClearsLine() {
        val document = LrcParser.parse("[00:01]old\n[00:01]new\n[00:02]")
        assertEquals("new", document.lines.first().text)
        assertEquals("", document.window(2000, 1).single().first)
    }

    @Test fun fixedWindowSizeAndHighlight() {
        val document = LrcParser.parse("[00:01]one\n[00:02]two")
        assertEquals(5, document.window(0, 5).size)
        assertTrue(document.window(0, 5).none { it.second })
        assertEquals("one" to true, document.window(1000, 3)[1])
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidSeconds() { LrcParser.parse("[00:99]invalid") }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedInput() { LrcParser.parse("x".repeat(LrcParser.MAX_CHARACTERS + 1)) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooManyLines() { LrcParser.parse("[00:01]a\n".repeat(8193)) }

    @Test fun offsetClamped() {
        assertEquals(600_000L, LrcParser.parse("[offset:9999999]\n[00:01]a").offsetMs)
    }
}
