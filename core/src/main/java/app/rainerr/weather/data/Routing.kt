package app.rainerr.weather.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class LatLon(val lat: Double, val lon: Double)

/** A road route: its shape, length in metres and riding time in seconds. [source] names the router. */
@Serializable
data class Route(val points: List<LatLon>, val distanceM: Double, val durationS: Double, val source: String)

/**
 * Road routing on the free OpenStreetMap servers, tried in turn:
 * 1. Valhalla (FOSSGIS) with its motorcycle profile, which can keep off motorways;
 * 2. OSRM (car profile);
 * 3. a straight line at a typical touring pace, so the weather check still works offline from routers.
 * Only the two end points are sent. Both servers ask for fair use: one route per request, no bulk use.
 */
object Routing {
    private const val VALHALLA = "https://valhalla1.openstreetmap.de/route"
    private const val OSRM = "https://router.project-osrm.org/route/v1/driving"

    suspend fun route(from: LatLon, to: LatLon, avoidMotorways: Boolean): Route =
        runCatching { valhalla(from, to, avoidMotorways) }.getOrNull()
            ?: runCatching { osrm(from, to) }.getOrNull()
            ?: straight(from, to)

    private suspend fun valhalla(from: LatLon, to: LatLon, avoidMotorways: Boolean): Route {
        val body = buildJsonObject {
            put("locations", buildJsonArray {
                add(buildJsonObject { put("lat", from.lat); put("lon", from.lon) })
                add(buildJsonObject { put("lat", to.lat); put("lon", to.lon) })
            })
            put("costing", "motorcycle")
            put("costing_options", buildJsonObject {
                put("motorcycle", buildJsonObject { put("use_highways", if (avoidMotorways) 0.0 else 1.0) })
            })
            put("units", "kilometers")
            put("directions_type", "none")
        }
        val trip = Http.getJson("$VALHALLA?json=${Http.enc(body.toString())}").obj("trip") ?: throw IOException("No route")
        val summary = trip.obj("summary") ?: throw IOException("No route")
        val points = trip.arr("legs").orEmpty().flatMap { leg ->
            (leg as? JsonObject)?.str("shape")?.let { decodePolyline(it, 1e6) }.orEmpty()
        }
        if (points.size < 2) throw IOException("No route")
        return Route(points, (summary.double("length") ?: 0.0) * 1000, summary.double("time") ?: 0.0, "Valhalla")
    }

    private suspend fun osrm(from: LatLon, to: LatLon): Route {
        val url = String.format(Locale.US, "%s/%.5f,%.5f;%.5f,%.5f?overview=full&geometries=polyline6", OSRM, from.lon, from.lat, to.lon, to.lat)
        val r = Http.getJson(url).arr("routes")?.firstOrNull() as? JsonObject ?: throw IOException("No route")
        val points = decodePolyline(r.str("geometry") ?: throw IOException("No route"), 1e6)
        if (points.size < 2) throw IOException("No route")
        return Route(points, r.double("distance") ?: 0.0, r.double("duration") ?: 0.0, "OSRM")
    }

    /** Roads wind about a third longer than the straight line; 60 km/h is a relaxed touring average. */
    fun straight(from: LatLon, to: LatLon): Route {
        val d = distanceM(from, to) * 1.3
        val steps = 20
        val pts = (0..steps).map { i ->
            val k = i / steps.toDouble()
            LatLon(from.lat + (to.lat - from.lat) * k, from.lon + (to.lon - from.lon) * k)
        }
        return Route(pts, d, d / (60 / 3.6), "Straight line")
    }

    /** Google's encoded polyline format; Valhalla and OSRM use six decimals. */
    fun decodePolyline(encoded: String, precision: Double): List<LatLon> {
        val out = ArrayList<LatLon>(encoded.length / 4)
        var index = 0
        var lat = 0L
        var lon = 0L
        fun next(): Long {
            var result = 0L
            var shift = 0
            while (index < encoded.length) {
                val b = encoded[index++].code - 63
                result = result or ((b and 0x1f).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        }
        while (index < encoded.length) {
            lat += next()
            lon += next()
            out += LatLon(lat / precision, lon / precision)
        }
        return out
    }

    fun distanceM(a: LatLon, b: LatLon): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }
}
