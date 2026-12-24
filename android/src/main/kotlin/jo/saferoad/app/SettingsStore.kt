package jo.saferoad.app

import android.content.SharedPreferences
import androidx.core.content.edit
import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.Place
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

interface SettingsStore {
    fun load(): Settings
    fun save(settings: Settings)
}

class PreferencesStore(private val preferences: SharedPreferences) : SettingsStore {
    override fun load() = Settings(
        avoid = preferences.getString("avoid", null)
            ?.let { runCatching { Json.decodeFromString(AvoidOptions.serializer(), it) }.getOrNull() }
            ?: AvoidOptions(),
        voice = preferences.getBoolean("voice", true),
        serverUrl = preferences.getString("server", "").orEmpty(),
        welcomed = preferences.getBoolean("welcomed", false),
        home = place("home"),
        work = place("work"),
        recents = preferences.getString("recents", null)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(Place.serializer()), it) }.getOrNull() }
            ?: emptyList(),
    )

    override fun save(settings: Settings) = preferences.edit {
        putString("avoid", Json.encodeToString(AvoidOptions.serializer(), settings.avoid))
        putBoolean("voice", settings.voice)
        putString("server", settings.serverUrl)
        putBoolean("welcomed", settings.welcomed)
        putString("home", settings.home?.let { Json.encodeToString(Place.serializer(), it) })
        putString("work", settings.work?.let { Json.encodeToString(Place.serializer(), it) })
        putString("recents", Json.encodeToString(ListSerializer(Place.serializer()), settings.recents))
        Unit
    }

    private fun place(key: String) = preferences.getString(key, null)
        ?.let { runCatching { Json.decodeFromString(Place.serializer(), it) }.getOrNull() }
}
