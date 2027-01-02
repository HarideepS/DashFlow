package com.automotive.swiftlauncher

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import kotlin.math.roundToInt
import kotlin.math.round
import kotlinx.coroutines.ensureActive

data class WeatherResult(
    val displayText: String,
    val weatherCode: Int
)

class WeatherService(context: Context, private val transport: (String) -> String? = ::httpGet) {

    private val prefs = PreferenceHelper(context)

    init {
        prefs.forgetLegacyWeatherLocation()
    }

    suspend fun fetchWeather(overrideLat: Double? = null, overrideLon: Double? = null): WeatherResult {
        val mode = prefs.weatherMode
        if (mode == WeatherMode.OFF) return WeatherResult("Weather off", 0)
        val city = prefs.cityName.trim()
        val fallback = WeatherResult(prefs.cachedWeather, prefs.weatherCode)
        return withContext(Dispatchers.IO) {
            try {
                ensureActive()
                val nearby = mode == WeatherMode.NEARBY && overrideLat != null && overrideLon != null
                val (lat, lon) = when {
                    nearby -> Pair(round(overrideLat!! * 10) / 10, round(overrideLon!! * 10) / 10)
                    city.equals(PreferenceHelper.DEFAULT_CITY, true) ->
                        Pair(PreferenceHelper.DEFAULT_LAT.toDouble(), PreferenceHelper.DEFAULT_LON.toDouble())
                    city.isNotEmpty() -> resolveCityCoordinates(city) ?: return@withContext fallback
                    else -> return@withContext fallback
                }
                ensureActive()
                if (mode != prefs.weatherMode || city != prefs.cityName.trim()) return@withContext fallback
                val urlString =
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                        "&current=temperature_2m,weather_code" +
                        "&daily=sunrise,sunset&timeformat=unixtime&timezone=auto&forecast_days=1"

                val body = transport(urlString)
                ensureActive()
                if (body != null && mode == prefs.weatherMode && city == prefs.cityName.trim()) {
                    val json = JSONObject(body)
                    val current = json.getJSONObject("current")
                    val temp = current.getDouble("temperature_2m").roundToInt()
                    val code = current.getInt("weather_code")
                    val condition = getWeatherCondition(code)

                    // Cache sunrise/sunset timestamps for zero-sensor auto-dimming
                    json.optJSONObject("daily")?.let { daily ->
                        val sunrises = daily.optJSONArray("sunrise")
                        val sunsets = daily.optJSONArray("sunset")
                        if (sunrises != null && sunrises.length() > 0 && sunsets != null && sunsets.length() > 0) {
                            prefs.sunriseEpochSec = sunrises.optLong(0, 0L)
                            prefs.sunsetEpochSec = sunsets.optLong(0, 0L)
                        }
                    }

                    val place = if (nearby) "Nearby" else city
                    val weatherStr = "$place, ${temp}°C $condition"
                    prefs.cachedWeather = weatherStr
                    prefs.weatherCode = code
                    return@withContext WeatherResult(weatherStr, code)
                }
            } catch (_: Exception) {
                // Offline fallback
            }
            return@withContext WeatherResult(prefs.cachedWeather, prefs.weatherCode)
        }
    }

    fun isNightTimeNow(): Boolean {
        val sunrise = prefs.sunriseEpochSec
        val sunset = prefs.sunsetEpochSec
        val nowSec = System.currentTimeMillis() / 1000L
        if (sunrise > 0L && sunset > sunrise) {
            // Valid only within +/- 36h of cached day; otherwise fallback to clock hour
            if (nowSec in (sunrise - 43200L)..(sunset + 43200L)) {
                return nowSec < sunrise || nowSec >= sunset
            }
        }
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour < 6 || hour >= 18
    }

    private fun resolveCityCoordinates(city: String): Pair<Double, Double>? {
        return try {
            val encoded = URLEncoder.encode(city, "UTF-8")
            val body = transport("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&format=json")
                ?: return null
            val json = JSONObject(body)
            val results = json.optJSONArray("results") ?: return null
            if (results.length() == 0) return null
            val first = results.getJSONObject(0)
            first.getDouble("latitude") to first.getDouble("longitude")
        } catch (_: Exception) {
            null
        }
    }

    private fun getWeatherCondition(code: Int): String {
        return when (code) {
            0 -> "Clear"
            1, 2, 3 -> "Haze"
            45, 48 -> "Fog"
            51, 53, 55 -> "Drizzle"
            61, 63, 65 -> "Rain"
            71, 73, 75 -> "Snow"
            80, 81, 82 -> "Showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "Fair"
        }
    }
}

private fun httpGet(urlString: String): String? {
    val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 4000
        readTimeout = 4000
        requestMethod = "GET"
    }
    return try {
        if (conn.responseCode == 200) {
            BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                val text = StringBuilder()
                val chunk = CharArray(2048)
                while (true) {
                    val n = reader.read(chunk)
                    if (n < 0) break
                    if (text.length + n > 65536) return null
                    text.append(chunk, 0, n)
                }
                text.toString()
            }
        } else {
            null
        }
    } finally {
        conn.disconnect()
    }
}
