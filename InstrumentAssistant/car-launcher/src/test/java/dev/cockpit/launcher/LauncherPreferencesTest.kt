package dev.cockpit.launcher

import android.app.Application
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LauncherPreferencesTest {
    private lateinit var app: Application
    @Before fun reset() {
        app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("cockpit", 0).edit().clear().commit()
    }
    @Test fun preferencesPersistAcrossInstances() {
        val prefs = LauncherPreferences(app)
        prefs.navigation = "com.map/com.map.Main"
        prefs.music = "com.music/com.music.Main"
        prefs.theme = "night"
        prefs.keepScreenOn = true
        prefs.lyricDelay = 1000
        prefs.favorites = listOf("b", "a", "b")
        prefs.hidden = setOf("x")
        val restored = LauncherPreferences(app)
        assertEquals(prefs.navigation, restored.navigation)
        assertEquals(prefs.music, restored.music)
        assertEquals("night", restored.theme)
        assertTrue(restored.keepScreenOn)
        assertEquals(1000, restored.lyricDelay)
        assertEquals(listOf("b", "a"), restored.favorites)
        assertEquals(setOf("x"), restored.hidden)
    }
    @Test fun delayAndFavoritesAreBounded() {
        val prefs = LauncherPreferences(app)
        prefs.lyricDelay = Long.MAX_VALUE
        assertEquals(60000, prefs.lyricDelay)
        prefs.favorites = (1..20).map(Int::toString)
        assertEquals(6, prefs.favorites.size)
    }
    @Test fun malformedSavedFavoritesDoNotCrash() {
        app.getSharedPreferences("cockpit", 0).edit().putString("favorites", "broken").commit()
        assertTrue(LauncherPreferences(app).favorites.isEmpty())
    }
    @Test fun defaultSettingsHaveNoExternalTarget() {
        val prefs = LauncherPreferences(app)
        assertEquals("", prefs.navigation)
        assertEquals("", prefs.music)
        assertFalse(prefs.keepScreenOn)
    }
    @Test fun cardSettingsPersistAndDiscardUnknownKeys() {
        val prefs = LauncherPreferences(app)
        prefs.cardOrder = listOf("music", "music", "unknown")
        prefs.hiddenCards = setOf("vehicle", "unknown")
        prefs.cardsVisible = false
        prefs.cardOpacity = 85
        val restored = LauncherPreferences(app)
        assertEquals(listOf("music", "quick", "vehicle", "favorites"), restored.cardOrder)
        assertEquals(setOf("vehicle"), restored.hiddenCards)
        assertFalse(restored.cardsVisible)
        assertEquals(85, restored.cardOpacity)
    }
    @Test fun opacityBoundsAndCorruptOrderAreSafe() {
        val prefs = LauncherPreferences(app)
        prefs.cardOpacity = 300
        assertEquals(95, prefs.cardOpacity)
        prefs.cardOpacity = -1
        assertEquals(45, prefs.cardOpacity)
        app.getSharedPreferences("cockpit", 0).edit().putString("cardOrder", "broken").commit()
        assertEquals(LauncherLayout.cards, prefs.cardOrder)
    }
}
