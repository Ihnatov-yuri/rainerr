package app.rainerr.weather.data

import android.location.Location
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.ZoneId
import java.util.TimeZone

class LocationUnknownException : IOException("Location unknown")

class WeatherRepository(
    private val settingsStore: SettingsStore,
    private val cache: ForecastCache,
    private val device: DeviceLocation,
    private val normals: NormalsStore,
) {
    private val locks = HashMap<String, Mutex>()

    private fun lockFor(id: String) = synchronized(locks) { locks.getOrPut(id) { Mutex() } }

    suspend fun cached(id: String): Forecast? = cache.read(id)

    /**
     * Fetches the primary forecast, the multi-model consensus, MET Norway and air quality in parallel.
     * Only the primary forecast (or MET Norway as fallback) is required; the rest degrade gracefully.
     *
     * [full] is false for background refreshes: they feed the widgets and rain alerts, which need the
     * main forecast only, plus KNMI's radar in the Netherlands and Belgium when the user has a KNMI key.
     * One or two requests then replace five, and the model comparison and air quality of
     * the last full refresh are carried over until the app is opened.
     */
    suspend fun refresh(location: SavedLocation, settings: AppSettings, full: Boolean = true): Forecast = lockFor(location.id).withLock {
        if (location.isDevice && location.lat == 0.0 && location.lon == 0.0) throw LocationUnknownException()
        val previous = cache.read(location.id)
        coroutineScope {
            val primary = async { runCatching { OpenMeteo.forecast(location.lat, location.lon, settings.model) } }
            // In the Netherlands and Belgium the next two hours of rain come from KNMI's radar nowcast. The
            // shared anonymous access is only used with the app open; the user's own key also serves the
            // background refreshes behind the widgets and rain alerts.
            val radarAllowed = full || settings.knmiKey.isNotBlank()
            val radar = if (radarAllowed && KnmiRadar.covers(location.lat, location.lon)) {
                async { runCatching { KnmiRadar.nowcastCached(location.lat, location.lon, settings.knmiKey) }.getOrDefault(emptyList()) }
            } else null
            val consensus = if (full) async { runCatching { OpenMeteo.consensus(location.lat, location.lon) } } else null
            val metno = if (full) async { runCatching { MetNo.fetch(location.lat, location.lon) } } else null
            val air = if (full) async { runCatching { OpenMeteo.airQuality(location.lat, location.lon) } } else null
            // Fetched once per place and kept; a background refresh never downloads them.
            val normals = async { normals.get(location.lat, location.lon, mayFetch = full) }

            val p = primary.await().getOrNull()
            val forecast = if (p != null) {
                val zone = runCatching { ZoneId.of(p.timezone) }.getOrDefault(ZoneId.systemDefault())
                val metPoints = metno?.await()?.getOrNull()
                // The radar's steps: fresh ones, or, for a background refresh that may not fetch them, the
                // ones of the last refresh while they are recent and still ahead.
                val fresh = radar?.await().orEmpty()
                val nowSec = System.currentTimeMillis() / 1000
                val carried = if (previous == null || nowSec - previous.radarAt !in 0..20 * 60) emptyList()
                else previous.nowcast.filter { it.time > nowSec && it.time <= previous.radarUntil }
                val radarSteps = fresh.ifEmpty { carried }
                val radarAt = if (fresh.isNotEmpty()) nowSec else previous?.radarAt ?: 0
                val cons = if (consensus == null) previous?.consensus else consensus.await().getOrNull()?.let { c ->
                    if (metPoints != null) c.copy(models = c.models + MetNo.dailyRun(metPoints, zone, c.dates)) else c
                }
                Forecast(
                    locationId = location.id,
                    timezone = p.timezone,
                    fetchedAt = System.currentTimeMillis(),
                    model = p.modelLabel.ifEmpty { settings.model.label },
                    current = p.current,
                    hourly = p.hourly,
                    daily = NormalsStore.apply(p.daily, normals.await(), zone),
                    nowcast = KnmiRadar.merge(p.nowcast, radarSteps),
                    radarUntil = radarSteps.lastOrNull()?.time ?: 0,
                    radarAt = if (radarSteps.isEmpty()) 0 else radarAt,
                    elevation = p.elevation,
                    consensus = cons,
                    airQuality = if (air == null) previous?.airQuality else air.await().getOrNull(),
                    detailsAt = if (full) System.currentTimeMillis() else previous?.detailsAt ?: 0,
                )
            } else {
                // Open-Meteo is down: MET Norway serves the whole forecast.
                val metPoints = (metno ?: async { runCatching { MetNo.fetch(location.lat, location.lon) } }).await().getOrNull()
                    ?: throw primary.await().exceptionOrNull() ?: IOException("Forecast unavailable")
                consensus?.cancel()
                radar?.cancel()
                // Keep the location's own time zone from the last successful forecast when we have one.
                val zone = previous?.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() }
                    ?: ZoneId.of(TimeZone.getDefault().id)
                val f = MetNo.toForecast(location.id, metPoints, zone, lat = location.lat, lon = location.lon)
                f.copy(
                    daily = NormalsStore.apply(f.daily, normals.await(), zone),
                    airQuality = if (air == null) previous?.airQuality else air.await().getOrNull(),
                )
            }
            cache.write(forecast)
            forecast
        }
    }

    /**
     * Updates the stored coordinates of the "my location" entry from the device.
     * Reverse-geocodes only when the device moved more than ~2 km, to save battery and network.
     * Adds the entry only with [createIfMissing], when the user asked for it.
     */
    suspend fun updateDeviceLocation(createIfMissing: Boolean = false): SavedLocation? {
        val fix = device.current() ?: return null
        val existing = settingsStore.currentLocations().firstOrNull { it.isDevice }
        val moved = existing == null || distanceKm(existing.lat, existing.lon, fix.latitude, fix.longitude) > 2.0
        val rename = device.needsRename()
        val (name, region) = if (moved || existing?.name.isNullOrBlank() || rename) {
            device.placeName(fix.latitude, fix.longitude)?.also { device.renamed() }
                ?: ((existing?.name ?: "My location") to (existing?.region ?: ""))
        } else {
            existing!!.name to existing.region
        }
        // About 100 m: as fine as the terrain heights behind the forecast, and no finer than it needs.
        val updated = SavedLocation(
            id = DEVICE_ID, name = name, region = region,
            lat = Math.round(fix.latitude * 1000) / 1000.0, lon = Math.round(fix.longitude * 1000) / 1000.0, isDevice = true,
        )
        // The fix takes seconds: an entry the user removed meanwhile must not come back on its own.
        var stored = true
        settingsStore.updateLocations { list ->
            when {
                list.any { it.isDevice } -> list.map { if (it.isDevice) updated else it }
                createIfMissing -> listOf(updated) + list
                else -> list.also { stored = false }
            }
        }
        return updated.takeIf { stored }
    }

    suspend fun removeLocation(id: String) {
        settingsStore.updateLocations { list -> list.filterNot { it.id == id } }
        // Without a "my location" entry there is nothing to track in the background.
        if (id == DEVICE_ID) settingsStore.updateSettings { it.copy(backgroundLocation = false) }
        cache.delete(id)
    }

    private fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, out)
        return out[0] / 1000.0
    }

    companion object {
        const val DEVICE_ID = "device"
    }
}
