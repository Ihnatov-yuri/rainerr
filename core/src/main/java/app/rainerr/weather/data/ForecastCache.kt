package app.rainerr.weather.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** One small JSON file per location. Read on app start so the UI shows data before any network call. */
class ForecastCache(context: Context) {
    private val dir = File(context.filesDir, "forecasts").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    private fun file(id: String) = File(dir, "${id.filter { it.isLetterOrDigit() || it == '-' }}.json")

    suspend fun read(id: String): Forecast? = withContext(Dispatchers.IO) {
        val f = file(id)
        if (!f.exists()) null else runCatching { json.decodeFromString<Forecast>(f.readText()) }.getOrNull()
    }

    suspend fun write(forecast: Forecast) = withContext(Dispatchers.IO) {
        val f = file(forecast.locationId)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(json.encodeToString(forecast))
        tmp.renameTo(f)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) { file(id).delete() }
}
