package app.rainerr.weather

import app.rainerr.weather.data.Current
import app.rainerr.weather.data.Hour
import app.rainerr.weather.domain.Feels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FeelsTest {
    @Test
    fun windChillWhenColdAndWindy() {
        // Environment Canada's table: 0 °C with 20 km/h is about −5, −10 °C with 30 km/h about −20.
        assertEquals(-5.2, Feels.feelsLike(0.0, 80, 20.0), 0.1)
        assertEquals(-19.5, Feels.feelsLike(-10.0, 60, 30.0), 0.1)
        assertEquals(Feels.windChill(10.0, 15.0), Feels.feelsLike(10.0, 70, 15.0), 1e-9)
        // Humidity plays no part in the cold.
        assertEquals(Feels.feelsLike(0.0, 30, 20.0), Feels.feelsLike(0.0, 95, 20.0), 1e-9)
    }

    @Test
    fun noWindChillWhenCalmOrMild() {
        assertEquals(0.0, Feels.feelsLike(0.0, 80, 3.0), 1e-9)
        assertEquals(0.0, Feels.feelsLike(0.0, 80, null), 1e-9)
        assertEquals(15.0, Feels.feelsLike(15.0, 50, 30.0), 1e-9)
        // The mild days that used to read 2 to 3 °C colder now feel as measured.
        assertEquals(18.0, Feels.feelsLike(18.0, 48, 9.0), 1e-9)
        assertEquals(20.0, Feels.feelsLike(20.0, 30, 5.0), 1e-9)
        assertEquals(22.0, Feels.feelsLike(22.0, 90, 5.0), 1e-9)
    }

    @Test
    fun heatIndexWhenHotAndHumid() {
        // NWS heat index: 30 °C at 70 % is about 35 °C, 32 °C at 70 % about 40 °C.
        assertEquals(35.0, Feels.feelsLike(30.0, 70, 5.0), 0.1)
        assertEquals(40.4, Feels.feelsLike(32.0, 70, 10.0), 0.1)
        // The very humid correction just above 80 °F.
        assertEquals(31.1, Feels.feelsLike(27.0, 90, 5.0), 0.1)
        // Dry heat feels as measured, never cooler.
        assertEquals(35.0, Feels.feelsLike(35.0, 15, 10.0), 1e-9)
        // Without the humidity there is no heat index.
        assertEquals(32.0, Feels.feelsLike(32.0, null, 10.0), 1e-9)
    }

    @Test
    fun noJumpsAtTheThresholds() {
        fun steps(values: List<Double>) = values.zipWithNext { a, b -> abs(b - a) }.max()
        // −5 to 29 °C in tenths: across both thresholds, short of where the heat index itself gets steep.
        val temps = (0..340).map { -5.0 + it * 0.1 }
        assertTrue(steps(temps.map { Feels.feelsLike(it, 85, 20.0) }) < 0.4)
        assertTrue(steps(temps.map { Feels.feelsLike(it, 40, 40.0) }) < 0.4)
        val winds = (0..300).map { it * 0.1 } // calm to 30 km/h
        assertTrue(steps(winds.map { Feels.feelsLike(0.0, 80, it) }) < 0.4)
        assertTrue(steps(winds.map { Feels.feelsLike(-10.0, 80, it) }) < 0.6)
    }

    @Test
    fun theSunIsAddedOnTopInDaytimeOnly() {
        val noon = Hour(time = 0, temp = 30.0, feelsLike = 99.0, code = 0, isDay = true, windSpeed = 5.0, humidity = 70, radiation = 900.0)
        assertEquals(Feels.feelsLike(30.0, 70, 5.0) + Feels.sunBonus(5.0, 900.0), Feels.forHour(noon), 1e-9)
        val night = noon.copy(isDay = false, radiation = 0.0)
        assertEquals(Feels.feelsLike(30.0, 70, 5.0), Feels.forHour(night), 1e-9)
    }

    @Test
    fun headerAndCurveAgreeAtNight() {
        val h = Hour(time = 0, temp = 0.4, feelsLike = -4.8, code = 3, isDay = false, windSpeed = 18.7, humidity = 80, radiation = 0.0)
        val c = Current(time = 0, temp = 0.4, feelsLike = -4.8, humidity = 80, code = 3, isDay = false, windSpeed = 18.7, radiation = 0.0)
        assertEquals(Feels.now(c), Feels.forHour(h), 1e-9)
        // Open-Meteo's own figure is no longer used.
        assertEquals(Feels.now(c), Feels.now(c.copy(feelsLike = null)), 1e-9)
    }
}
