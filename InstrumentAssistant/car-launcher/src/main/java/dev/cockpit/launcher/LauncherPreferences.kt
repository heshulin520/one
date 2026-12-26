package dev.cockpit.launcher

import android.content.Context
import org.json.JSONArray

class LauncherPreferences(context: Context) {
    private val store = context.getSharedPreferences("cockpit", Context.MODE_PRIVATE)
    var theme: String
        get() = store.getString("theme", "day") ?: "day"
        set(value) { store.edit().putString("theme", value).apply() }
    var navigation: String
        get() = store.getString("navigation", "") ?: ""
        set(value) { store.edit().putString("navigation", value).apply() }
    var music: String
        get() = store.getString("music", "") ?: ""
        set(value) { store.edit().putString("music", value).apply() }
    var keepScreenOn: Boolean
        get() = store.getBoolean("keepScreenOn", false)
        set(value) { store.edit().putBoolean("keepScreenOn", value).apply() }
    var lyricDelay: Long
        get() = store.getLong("lyricDelay", 0).coerceIn(-60_000L, 60_000L)
        set(value) { store.edit().putLong("lyricDelay", value.coerceIn(-60_000L, 60_000L)).apply() }
    var favorites: List<String>
        get() = runCatching {
            val json = JSONArray(store.getString("favorites", "[]"))
            (0 until json.length()).map { json.getString(it) }.distinct().take(LauncherModel.MAX_FAVORITES)
        }.getOrDefault(emptyList())
        set(value) { store.edit().putString("favorites",
            JSONArray(value.distinct().take(LauncherModel.MAX_FAVORITES)).toString()).apply() }
    var hidden: Set<String>
        get() = store.getStringSet("hidden", emptySet())?.toSet().orEmpty()
        set(value) { store.edit().putStringSet("hidden", value.toSet()).apply() }
    var cardOrder: List<String>
        get() = LauncherLayout.normalizeOrder(runCatching {
            val json = JSONArray(store.getString("cardOrder", "[]"))
            (0 until json.length()).map { json.getString(it) }
        }.getOrDefault(emptyList()))
        set(value) { store.edit().putString("cardOrder",
            JSONArray(LauncherLayout.normalizeOrder(value)).toString()).apply() }
    var hiddenCards: Set<String>
        get() = store.getStringSet("hiddenCards", emptySet())?.intersect(LauncherLayout.cards.toSet()).orEmpty()
        set(value) { store.edit().putStringSet("hiddenCards", value.intersect(LauncherLayout.cards.toSet())).apply() }
    var cardsVisible: Boolean
        get() = store.getBoolean("cardsVisible", true)
        set(value) { store.edit().putBoolean("cardsVisible", value).apply() }
    var cardOpacity: Int
        get() = store.getInt("cardOpacity", 72).coerceIn(45, 95)
        set(value) { store.edit().putInt("cardOpacity", value.coerceIn(45, 95)).apply() }
}
