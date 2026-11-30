package app.rainerr.weather

import android.app.Application
import app.rainerr.weather.data.DeviceLocation
import app.rainerr.weather.data.ForecastCache
import app.rainerr.weather.data.NormalsStore
import app.rainerr.weather.data.SettingsStore
import app.rainerr.weather.data.WeatherRepository
import app.rainerr.weather.work.DailySummary
import app.rainerr.weather.work.RefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RainerrApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings by lazy { SettingsStore(this) }
    val cache by lazy { ForecastCache(this) }
    val deviceLocation by lazy { DeviceLocation(this) }
    val repository by lazy { WeatherRepository(settings, cache, deviceLocation, NormalsStore(this)) }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            RefreshScheduler.schedule(this@RainerrApp, settings.currentSettings().refreshInterval, replace = false)
        }
        DailySummary.follow(this, settings.settings, appScope)
    }
}

val android.content.Context.app: RainerrApp get() = applicationContext as RainerrApp
