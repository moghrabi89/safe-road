package jo.saferoad.app

import android.content.SharedPreferences
import androidx.core.content.edit
import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.Place
import jo.saferoad.core.Practice
import jo.saferoad.core.TripRole
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

interface SettingsStore {
    fun load(): Settings
    fun save(settings: Settings)

    fun loadTrip(): SavedTrip?

    fun saveTrip(trip: SavedTrip?)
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
        favorites = places("favorites"),
        history = preferences.getString("history", null)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(Visit.serializer()), it) }.getOrNull() }
            // Carried over from the short list of earlier versions.
            ?: places("recents").map { Visit(it, 0) },
        alternatives = preferences.getBoolean("alternatives", true),
        nightMap = preferences.getBoolean("nightMap", true),
        role = TripRole.entries.firstOrNull { it.name == preferences.getString("role", null) } ?: TripRole.DRIVER,
        contactName = preferences.getString("contactName", "").orEmpty(),
        contactPhone = preferences.getString("contactPhone", "").orEmpty(),
        tracking = preferences.getBoolean("tracking", true),
        journal = preferences.getString("journal", null)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(TripRecord.serializer()), it) }.getOrNull() }
            ?: emptyList(),
        practice = preferences.getString("practice", null)
            ?.let { runCatching { Json.decodeFromString(Practice.serializer(), it) }.getOrNull() },
    )

    override fun save(settings: Settings) = preferences.edit {
        putString("avoid", Json.encodeToString(AvoidOptions.serializer(), settings.avoid))
        putBoolean("voice", settings.voice)
        putString("server", settings.serverUrl)
        putBoolean("welcomed", settings.welcomed)
        putString("home", settings.home?.let { Json.encodeToString(Place.serializer(), it) })
        putString("work", settings.work?.let { Json.encodeToString(Place.serializer(), it) })
        putString("favorites", Json.encodeToString(ListSerializer(Place.serializer()), settings.favorites))
        putString("history", Json.encodeToString(ListSerializer(Visit.serializer()), settings.history))
        putBoolean("alternatives", settings.alternatives)
        putBoolean("nightMap", settings.nightMap)
        putString("role", settings.role.name)
        putString("contactName", settings.contactName)
        putString("contactPhone", settings.contactPhone)
        putBoolean("tracking", settings.tracking)
        putString("journal", Json.encodeToString(ListSerializer(TripRecord.serializer()), settings.journal))
        putString("practice", settings.practice?.let { Json.encodeToString(Practice.serializer(), it) })
        Unit
    }

    override fun loadTrip(): SavedTrip? = preferences.getString("trip", null)
        ?.let { runCatching { Json.decodeFromString(SavedTrip.serializer(), it) }.getOrNull() }

    override fun saveTrip(trip: SavedTrip?) = preferences.edit {
        putString("trip", trip?.let { Json.encodeToString(SavedTrip.serializer(), it) })
        Unit
    }

    private fun places(key: String) = preferences.getString(key, null)
        ?.let { runCatching { Json.decodeFromString(ListSerializer(Place.serializer()), it) }.getOrNull() }
        ?: emptyList()

    private fun place(key: String) = preferences.getString(key, null)
        ?.let { runCatching { Json.decodeFromString(Place.serializer(), it) }.getOrNull() }
}
