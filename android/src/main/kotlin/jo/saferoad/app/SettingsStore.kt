package jo.saferoad.app

import android.content.SharedPreferences
import androidx.core.content.edit
import jo.saferoad.core.AvoidOptions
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
    )

    override fun save(settings: Settings) = preferences.edit {
        putString("avoid", Json.encodeToString(AvoidOptions.serializer(), settings.avoid))
        putBoolean("voice", settings.voice)
        putString("server", settings.serverUrl)
        putBoolean("welcomed", settings.welcomed)
    }
}
