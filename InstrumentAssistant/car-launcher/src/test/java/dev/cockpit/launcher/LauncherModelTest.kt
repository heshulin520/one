package dev.cockpit.launcher

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class LauncherModelTest {
    @Test fun favoritesPreserveOrderAndToggle() {
        assertEquals(listOf("b", "c"), LauncherModel.toggleFavorite(listOf("a", "b", "c"), "a"))
        assertEquals(listOf("b", "a"), LauncherModel.toggleFavorite(listOf("b"), "a"))
    }
    @Test fun favoritesStayBounded() {
        val current = (1..6).map(Int::toString)
        assertEquals(current, LauncherModel.toggleFavorite(current, "7"))
    }
    @Test fun searchIsCaseInsensitiveAndIncludesPackage() {
        val apps = listOf(LaunchableApp("one", "net.Music", "网易云"), LaunchableApp("two", "com.maps", "导航"))
        assertEquals("one", LauncherModel.filterApps(apps, " MUSIC ", emptySet()).single().component)
        assertEquals("two", LauncherModel.filterApps(apps, "导航", emptySet()).single().component)
        assertTrue(LauncherModel.filterApps(apps, "", setOf("one", "two")).isEmpty())
    }
    @Test fun automaticNightHasExplicitBoundaries() {
        assertTrue(LauncherModel.isNight("auto", 6))
        assertFalse(LauncherModel.isNight("auto", 7))
        assertFalse(LauncherModel.isNight("auto", 18))
        assertTrue(LauncherModel.isNight("auto", 19))
        assertTrue(LauncherModel.isNight("night", 12))
        assertFalse(LauncherModel.isNight("day", 23))
    }
    @Test fun timeFormattingIsClamped() {
        assertEquals("0:00", LauncherModel.timeLabel(-100))
        assertEquals("2:03", LauncherModel.timeLabel(123456))
    }
    @Test fun utf8LyricsAreBoundedAndParsed() {
        val (_, doc) = LauncherModel.readLyrics(ByteArrayInputStream("[00:01.20]开始\n[00:03]下一行".toByteArray()))
        assertEquals(1200, doc.lines[0].timeMs)
        assertEquals("开始", doc.lines[0].text)
        assertEquals(1, doc.activeIndex(3100))
    }
    @Test fun gb18030LyricsAreSupported() {
        val (_, doc) = LauncherModel.readLyrics(ByteArrayInputStream("[00:01]中文歌词".toByteArray(charset("GB18030"))))
        assertEquals("中文歌词", doc.lines.single().text)
    }
    @Test(expected = IllegalArgumentException::class) fun emptyLyricsAreRejected() {
        LauncherModel.readLyrics(ByteArrayInputStream(byteArrayOf()))
    }
    @Test(expected = IllegalArgumentException::class) fun oversizedLyricsAreRejected() {
        LauncherModel.readLyrics(ByteArrayInputStream(ByteArray(LauncherModel.MAX_LRC_BYTES + 1) { 32 }))
    }
    @Test(expected = IllegalArgumentException::class) fun utf16LyricsAreRejected() {
        LauncherModel.readLyrics(ByteArrayInputStream("[00:01]歌词".toByteArray(Charsets.UTF_16)))
    }
    @Test(expected = IllegalArgumentException::class) fun nonTimedLyricsAreRejected() {
        LauncherModel.readLyrics(ByteArrayInputStream("没有时间标签".toByteArray()))
    }
}
