package app.rainerr.weather.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "rainerr")

class SettingsStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private val settingsKey = stringPreferencesKey("settings")
    private val locationsKey = stringPreferencesKey("locations")

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        prefs[settingsKey]?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() } ?: defaultSettings()
    }.distinctUntilChanged()

    val locations: Flow<List<SavedLocation>> = context.dataStore.data.map { prefs ->
        prefs[locationsKey]?.let { runCatching { json.decodeFromString<List<SavedLocation>>(it) }.getOrNull() }
            ?: emptyList()
    }.distinctUntilChanged()

    suspend fun currentSettings(): AppSettings = settings.first()
    suspend fun currentLocations(): List<SavedLocation> = locations.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val now = prefs[settingsKey]?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() }
                ?: defaultSettings()
            prefs[settingsKey] = json.encodeToString(transform(now))
        }
    }

    suspend fun updateLocations(transform: (List<SavedLocation>) -> List<SavedLocation>) {
        context.dataStore.edit { prefs ->
            val now = prefs[locationsKey]?.let { runCatching { json.decodeFromString<List<SavedLocation>>(it) }.getOrNull() }
                ?: emptyList()
            prefs[locationsKey] = json.encodeToString(transform(now))
        }
    }
}
