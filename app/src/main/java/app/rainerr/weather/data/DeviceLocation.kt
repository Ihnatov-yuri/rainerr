package app.rainerr.weather.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Approximate device location (city-level accuracy is all a forecast needs) plus reverse geocoding. */
class DeviceLocation(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Precise location granted: a position to about 100 m instead of Android's 2 to 3 km blur. */
    fun hasPrecise(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun current(): Location? {
        if (!hasPermission()) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val fresh = withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cts = CancellationTokenSource()
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(null) }
                cont.invokeOnCancellation { cts.cancel() }
            }
        }
        if (fresh != null) return fresh
        return withTimeoutOrNull(3_000) {
            suspendCancellableCoroutine { cont ->
                client.lastLocation
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(null) }
                    .addOnCanceledListener { cont.resume(null) }
            }
        }
    }

    /** Returns "Town" and "Region, Country" for a coordinate, or null when the geocoder is unavailable. */
    suspend fun placeName(lat: Double, lon: Double): Pair<String, String>? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        val addresses = withTimeoutOrNull(6_000) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lon, 5, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<android.location.Address>) {
                            cont.resume(addresses.toList())
                        }

                        override fun onError(errorMessage: String?) {
                            cont.resume(null)
                        }
                    })
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    runCatching { geocoder.getFromLocation(lat, lon, 5)?.toList() }.getOrNull()
                }
            }
        }
        if (addresses.isNullOrEmpty()) return null
        return name(addresses.map { Place(it.locality, it.subLocality, it.subAdminArea, it.adminArea, it.countryName) })
    }

    /**
     * True until a place has been named under the current rules, so a name from the old rules (a province
     * shown as if it were a town) is looked up again without having to move first.
     */
    fun needsRename(): Boolean = prefs().getInt("naming", 0) < NAMING_VERSION

    fun renamed() = prefs().edit().putInt("naming", NAMING_VERSION).apply()

    private fun prefs() = context.getSharedPreferences("device_location", Context.MODE_PRIVATE)

    /** The parts of a geocoder address that name a place, from the smallest to the largest. */
    data class Place(
        val locality: String?, val subLocality: String?, val subAdminArea: String?, val adminArea: String?, val country: String?,
    )

    companion object {
        private const val NAMING_VERSION = 2

        /**
         * The town or village from the first address that has one. Outside towns the geocoder often has
         * none; the province or county is then no name for the spot (the province of Granada reaches the
         * coast 60 km from the city), so it is "My location" with the province and country underneath.
         */
        fun name(addresses: List<Place>): Pair<String, String>? {
            val first = addresses.firstOrNull() ?: return null
            val town = addresses.firstNotNullOfOrNull { it.locality } ?: addresses.firstNotNullOfOrNull { it.subLocality }
            val with = addresses.firstOrNull { it.locality == town || it.subLocality == town } ?: first
            val region = listOfNotNull(with.subAdminArea, with.adminArea, with.country)
                .filter { it != town }.distinct()
            return if (town != null) town to region.drop(if (region.size > 2) 1 else 0).joinToString(", ")
            else "My location" to region.joinToString(", ")
        }
    }
}
