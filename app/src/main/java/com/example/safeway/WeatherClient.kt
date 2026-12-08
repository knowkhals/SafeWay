package com.example.safeway

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object WeatherClient {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun fetchSurabayaWeather(onResult: (WeatherInfo?) -> Unit) {
        executor.execute {
            try {
                val urlStr =
                    "https://api.open-meteo.com/v1/forecast?latitude=-7.2797&longitude=112.7975" +
                            "&current=temperature_2m,relative_humidity_2m,precipitation,weather_code,wind_speed_10m" +
                            "&timezone=Asia%2FJakarta"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "SafeWayITS/2.0")
                }

                if (conn.responseCode !in 200..299) {
                    mainHandler.post { onResult(null) }
                    return@execute
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val current = JSONObject(body).getJSONObject("current")
                val temp = Math.round(current.optDouble("temperature_2m", 28.0)).toInt()
                val precip = current.optDouble("precipitation", 0.0)
                val wCode = current.optInt("weather_code", 1)
                val wind = Math.round(current.optDouble("wind_speed_10m", 10.0)).toInt()
                val humidity = current.optInt("relative_humidity_2m", 75)

                val isRainy = precip > 0.0 || wCode >= 51
                val desc = when (wCode) {
                    0 -> "Cerah"
                    1, 2 -> "Cerah Berawan"
                    3 -> "Berawan"
                    45, 48 -> "Berkabut"
                    51, 53, 55 -> "Gerimis Ringan"
                    61, 63, 65 -> "Hujan"
                    80, 81, 82 -> "Hujan Lokal"
                    95, 96, 99 -> "Hujan Petir"
                    else -> "Berawan"
                }
                val advice = when {
                    wCode >= 95 -> "Waspada petir & hujan lebat, berteduh di pos aman."
                    isRainy -> "Jalan berpotensi licin, siapkan jas hujan."
                    temp >= 32 -> "Cuaca cukup terik, tetap terhidrasi."
                    else -> "Cuaca kondusif untuk perjalanan pulang."
                }

                val info = WeatherInfo(
                    tempCelsius = temp,
                    condition = desc,
                    precipitationMm = precip,
                    windKmh = wind,
                    humidityPercent = humidity,
                    isRainy = isRainy,
                    advice = advice
                )
                mainHandler.post { onResult(info) }
            } catch (_: Exception) {
                mainHandler.post { onResult(null) }
            }
        }
    }
}