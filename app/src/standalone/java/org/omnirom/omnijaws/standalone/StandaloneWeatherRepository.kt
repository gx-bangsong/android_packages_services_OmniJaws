/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.standalone

import android.content.Context
import android.location.Location
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.omnirom.omnijaws.ui.WeatherSnapshot
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Calendar
import java.util.Collections
import java.util.Locale
import java.util.TimeZone

internal data class StandaloneForecast(
    val date: String,
    val lowC: Float,
    val highC: Float,
    val condition: String,
    val conditionCode: Int
)

internal data class StandaloneHourlyForecast(
    val timestampMillis: Long,
    val temperatureC: Float?,
    val condition: String,
    val conditionCode: Int
)

internal data class StandaloneWeather(
    val location: SavedPlace,
    val snapshot: WeatherSnapshot,
    val source: String,
    val conditionCode: Int,
    val daily: List<StandaloneForecast>,
    val hourly: List<StandaloneHourlyForecast> = emptyList()
)

internal data class SavedPlace(val name: String, val latitude: Double, val longitude: Double)

internal object StandaloneWeatherRepository {
    private const val TAG = "OmniJawsStandalone"
    private const val CHINA_URL = "https://tqapi.mobile.360.cn/v4/%s.json"
    private const val OPEN_METEO_URL = "https://api.open-meteo.com/v1/forecast"
    private const val CITY_ASSET = "china_weather_cities.json"
    private const val MAX_CITY_DISTANCE_METERS = 180_000f
    private val lock = Any()
    @Volatile private var cities: List<ChinaCity>? = null

    suspend fun load(
        context: Context,
        place: SavedPlace,
        preferredSource: String
    ): StandaloneWeather {
        if (preferredSource == SOURCE_CHINA) {
            val china = runCatching { loadChina(context, place) }
                .onFailure { Log.w(TAG, "Unofficial China source failed; trying Open-Meteo", it) }
                .getOrNull()
            if (china != null) return china
            return loadOpenMeteo(place).copy(source = SOURCE_OPEN_METEO_FALLBACK)
        }
        return loadOpenMeteo(place)
    }

    private fun loadChina(context: Context, place: SavedPlace): StandaloneWeather? {
        val city = nearestCity(context, place.latitude, place.longitude) ?: return null
        val root = JSONObject(request(String.format(Locale.US, CHINA_URL, city.cityId)))
        val realtime = root.optJSONObject("realtime") ?: return null
        val weather = realtime.optJSONObject("weather") ?: return null
        val temp = weather.optString("temperature").toFloatOrNull() ?: return null
        val feels = realtime.optString("feelslike_c").toFloatOrNull()
        val humidity = weather.optString("humidity").toFloatOrNull()
        val wind = realtime.optJSONObject("wind")
        val windSpeed = wind?.optString("windspeed")?.toFloatOrNull()?.times(3.6f)
        val condition = weather.optString("info")
        val currentCode = chinaIconCode(weather.optString("img"), condition)
        val daily = parseChinaForecast(root.optJSONArray("weather"))
        val hourlyJson = root.optJSONArray("hourly_forecast")
        val hourly = parseChinaHourlyForecasts(hourlyJson)
        val forecastCodes = buildList {
            daily.take(2).forEach { add(it.conditionCode) }
            if (hourlyJson != null) {
                for (i in 0 until minOf(hourlyJson.length(), 24)) {
                    val hour = hourlyJson.optJSONObject(i) ?: continue
                    add(chinaIconCode(hour.optString("img"), hour.optString("info")))
                }
            }
        }
        val hasWeatherSignal = currentCode >= 0 || forecastCodes.any { it >= 0 } || condition.isNotBlank()
        val precipLikely = if (hasWeatherSignal) {
            isPrecipCode(currentCode) || forecastCodes.any(::isPrecipCode) ||
                condition.containsAny("雨", "雪", "雷", "rain", "snow", "thunder")
        } else null
        val snapshot = WeatherSnapshot(
            city = place.name,
            condition = condition,
            temperatureC = temp,
            feelsLikeC = feels,
            humidity = humidity,
            windSpeedKmh = windSpeed,
            uvIndex = null,
            visibilityKm = null,
            precipitationLikely = precipLikely
        )
        return StandaloneWeather(place, snapshot, SOURCE_CHINA, currentCode, daily, hourly)
    }

    private fun loadOpenMeteo(place: SavedPlace): StandaloneWeather {
        val url = "$OPEN_METEO_URL?latitude=${place.latitude}&longitude=${place.longitude}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation," +
            "rain,showers,snowfall,weather_code,wind_speed_10m,uv_index" +
            "&hourly=temperature_2m,weather_code,precipitation_probability,wind_speed_10m,uv_index,visibility" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=7"
        val root = JSONObject(request(url))
        val current = root.optJSONObject("current") ?: error("Missing current weather")
        val code = current.optInt("weather_code", -1)
        val condition = conditionForWmo(code)
        val dailyJson = root.optJSONObject("daily") ?: JSONObject()
        val daily = parseOpenMeteoForecast(dailyJson)
        val hourly = root.optJSONObject("hourly")
        val precipitationChance = dailyJson.optJSONArray("precipitation_probability_max")
        val nextDayWet = precipitationChance != null && (0 until precipitationChance.length())
            .take(2).any { precipitationChance.optDouble(it, 0.0) >= 30.0 }
        val hourlyCodes = hourly?.optJSONArray("weather_code")
        val nearbyWetCode = hourlyCodes != null && (0 until minOf(hourlyCodes.length(), 24))
            .any { isPrecipCode(mapWmoToCode(hourlyCodes.optInt(it, -1))) }
        val hasWeatherSignal = code >= 0 || (dailyJson.optJSONArray("weather_code")?.length() ?: 0) > 0 ||
            (hourlyCodes?.length() ?: 0) > 0 || (precipitationChance?.length() ?: 0) > 0
        val precipLikely = if (hasWeatherSignal) {
            isPrecipCode(mapWmoToCode(code)) || nextDayWet || nearbyWetCode
        } else null
        val visibility = nearestHourlyValue(root, "visibility")?.div(1000f)
        val uv = current.optDouble("uv_index", Double.NaN).toFloat()
        val snapshot = WeatherSnapshot(
            city = place.name,
            condition = condition,
            temperatureC = current.optDouble("temperature_2m", Double.NaN).toFloat().takeIf { it.isFinite() },
            feelsLikeC = current.optDouble("apparent_temperature", Double.NaN).toFloat().takeIf { it.isFinite() },
            humidity = current.optDouble("relative_humidity_2m", Double.NaN).toFloat().takeIf { it.isFinite() },
            windSpeedKmh = current.optDouble("wind_speed_10m", Double.NaN).toFloat().takeIf { it.isFinite() },
            uvIndex = uv.takeIf { it.isFinite() },
            visibilityKm = visibility?.takeIf { it.isFinite() },
            precipitationLikely = precipLikely
        )
        return StandaloneWeather(
            place,
            snapshot,
            SOURCE_OPEN_METEO,
            mapWmoToCode(code),
            daily,
            parseOpenMeteoHourlyForecasts(root)
        )
    }

    private fun parseChinaForecast(array: JSONArray?): List<StandaloneForecast> {
        if (array == null) return emptyList()
        val timezone = TimeZone.getTimeZone("Asia/Shanghai")
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = timezone }
            .format(Calendar.getInstance(timezone).time)
        val result = mutableListOf<StandaloneForecast>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val date = item.optString("date")
            if (date.isBlank() || date < today) continue
            val info = item.optJSONObject("info") ?: continue
            val day = info.optJSONArray("day") ?: continue
            val night = info.optJSONArray("night") ?: continue
            if (day.length() < 3 || night.length() < 3) continue
            val dayTemp = day.optString(2).toFloatOrNull() ?: continue
            val nightTemp = night.optString(2).toFloatOrNull() ?: continue
            if (!dayTemp.isFinite() || !nightTemp.isFinite()) continue
            val condition = day.optString(1)
            result += StandaloneForecast(
                date = date,
                lowC = minOf(dayTemp, nightTemp),
                highC = maxOf(dayTemp, nightTemp),
                condition = condition,
                conditionCode = chinaIconCode(day.optString(0), condition)
            )
            if (result.size >= 7) break
        }
        return result
    }

    private fun parseChinaHourlyForecasts(hourly: JSONArray?): List<StandaloneHourlyForecast> {
        if (hourly == null) return emptyList()

        val chinaTimezone = TimeZone.getTimeZone("Asia/Shanghai")
        val clock = Calendar.getInstance(chinaTimezone)
        val now = System.currentTimeMillis()
        val startingHour = clock.get(Calendar.HOUR_OF_DAY)
        var previousHour = -1
        val result = mutableListOf<StandaloneHourlyForecast>()

        for (i in 0 until hourly.length()) {
            if (result.size >= 24) break
            val item = hourly.optJSONObject(i) ?: continue
            val hour = item.optString("hour").toIntOrNull() ?: continue
            val temperature = item.optString("temperature").toFloatOrNull() ?: continue
            if (hour !in 0..23 || !temperature.isFinite()) continue

            if (previousHour >= 0 && hour < previousHour) clock.add(Calendar.DATE, 1)
            if (previousHour < 0 && hour < startingHour && startingHour - hour > 6) {
                clock.add(Calendar.DATE, 1)
            }
            clock.set(Calendar.HOUR_OF_DAY, hour)
            clock.set(Calendar.MINUTE, 0)
            clock.set(Calendar.SECOND, 0)
            clock.set(Calendar.MILLISECOND, 0)
            val timestamp = clock.timeInMillis
            previousHour = hour
            if (timestamp < now - 60L * 60L * 1000L) continue

            val condition = item.optString("info")
            result += StandaloneHourlyForecast(
                timestampMillis = timestamp,
                temperatureC = temperature,
                condition = condition,
                conditionCode = chinaIconCode(item.optString("img"), condition)
            )
        }
        return result
    }

    private fun parseOpenMeteoHourlyForecasts(root: JSONObject): List<StandaloneHourlyForecast> {
        val hourly = root.optJSONObject("hourly") ?: return emptyList()
        val times = hourly.optJSONArray("time") ?: return emptyList()
        val temperatures = hourly.optJSONArray("temperature_2m") ?: return emptyList()
        val codes = hourly.optJSONArray("weather_code") ?: return emptyList()
        val zone = runCatching { ZoneId.of(root.optString("timezone", "UTC")) }
            .getOrElse { ZoneId.systemDefault() }
        val now = System.currentTimeMillis()
        val result = mutableListOf<StandaloneHourlyForecast>()

        for (i in 0 until minOf(times.length(), temperatures.length(), codes.length())) {
            val timestamp = parseWeatherTimestamp(times.optString(i), zone) ?: continue
            if (timestamp < now - 60L * 60L * 1000L) continue
            val temperature = temperatures.optDouble(i, Double.NaN).toFloat().takeIf { it.isFinite() }
            val code = codes.optInt(i, -1)
            result += StandaloneHourlyForecast(
                timestampMillis = timestamp,
                temperatureC = temperature,
                condition = conditionForWmo(code),
                conditionCode = mapWmoToCode(code)
            )
            if (result.size >= 24) break
        }
        return result
    }

    private fun parseWeatherTimestamp(value: String, zone: ZoneId): Long? =
        runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(value).atZone(zone).toInstant().toEpochMilli() }.getOrNull()

    private fun parseOpenMeteoForecast(daily: JSONObject): List<StandaloneForecast> {
        val times = daily.optJSONArray("time") ?: return emptyList()
        val lows = daily.optJSONArray("temperature_2m_min") ?: return emptyList()
        val highs = daily.optJSONArray("temperature_2m_max") ?: return emptyList()
        val codes = daily.optJSONArray("weather_code") ?: return emptyList()
        return (0 until minOf(times.length(), lows.length(), highs.length(), codes.length(), 7))
            .mapNotNull { i ->
                val low = lows.optDouble(i, Double.NaN).toFloat()
                val high = highs.optDouble(i, Double.NaN).toFloat()
                if (!low.isFinite() || !high.isFinite()) return@mapNotNull null
                val code = codes.optInt(i, -1)
                StandaloneForecast(times.optString(i), low, high, conditionForWmo(code), mapWmoToCode(code))
            }
    }

    private fun nearestHourlyValue(root: JSONObject, key: String): Float? {
        val hourly = root.optJSONObject("hourly") ?: return null
        val times = hourly.optJSONArray("time") ?: return null
        val values = hourly.optJSONArray(key) ?: return null
        if (times.length() == 0 || values.length() == 0) return null
        val now = System.currentTimeMillis() / 1000L
        var bestIndex = 0
        var bestDistance = Long.MAX_VALUE
        for (i in 0 until minOf(times.length(), values.length())) {
            val timestamp = runCatching {
                java.time.LocalDateTime.parse(times.optString(i)).atZone(
                    java.time.ZoneId.of(root.optString("timezone", "UTC"))
                ).toEpochSecond()
            }.getOrNull() ?: continue
            val delta = kotlin.math.abs(timestamp - now)
            if (delta < bestDistance) {
                bestDistance = delta
                bestIndex = i
            } else break
        }
        return values.optDouble(bestIndex, Double.NaN).toFloat()
    }

    private fun nearestCity(context: Context, latitude: Double, longitude: Double): ChinaCity? {
        if (latitude !in 15.0..55.5 || longitude !in 72.0..136.5) return null
        var nearest: ChinaCity? = null
        var best = Float.MAX_VALUE
        val distance = FloatArray(1)
        for (city in getCities(context)) {
            Location.distanceBetween(latitude, longitude, city.latitude, city.longitude, distance)
            if (distance[0] < best) {
                best = distance[0]
                nearest = city
            }
        }
        return nearest?.takeIf { best <= MAX_CITY_DISTANCE_METERS }
    }

    private fun getCities(context: Context): List<ChinaCity> {
        cities?.let { return it }
        synchronized(lock) {
            cities?.let { return it }
            val parsed = runCatching {
                val output = ByteArrayOutputStream()
                context.assets.open(CITY_ASSET).use { input -> input.copyTo(output) }
                val rows = JSONArray(output.toString(StandardCharsets.UTF_8.name()))
                buildList {
                    for (i in 0 until rows.length()) {
                        val row = rows.optJSONObject(i) ?: continue
                        val latitude = row.optString("latitude").toDoubleOrNull() ?: continue
                        val longitude = row.optString("longitude").toDoubleOrNull() ?: continue
                        val cityId = row.optString("cityId")
                        if (cityId.isNotBlank()) add(
                            ChinaCity(
                                cityId,
                                row.optString("province"),
                                row.optString("city"),
                                row.optString("district"),
                                latitude,
                                longitude
                            )
                        )
                    }
                }
            }.getOrElse {
                Log.e(TAG, "Unable to load local China weather city IDs", it)
                emptyList()
            }
            cities = Collections.unmodifiableList(parsed)
            return cities.orEmpty()
        }
    }

    private fun request(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "OmniJawsStandalone/1.0")
            connection.setRequestProperty("Accept", "application/json")
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "Weather server returned HTTP ${connection.responseCode}"
            }
            return connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                input.copyTo(output)
                output.toString(StandardCharsets.UTF_8.name())
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun mapWmoToCode(code: Int): Int = when (code) {
        0 -> 32
        1 -> 34
        2 -> 30
        3 -> 26
        45, 48 -> 20
        51, 53, 55 -> 9
        56, 57, 66, 67 -> 18
        61, 63, 80, 81 -> 11
        65, 82 -> 12
        71, 85 -> 14
        73, 75, 77, 86 -> 16
        95, 96, 99 -> 4
        else -> -1
    }

    private fun conditionForWmo(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57, 66, 67 -> "Freezing rain"
        61, 63 -> "Rain"
        65 -> "Heavy rain"
        71, 73, 75, 77, 85, 86 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Weather"
    }

    private fun chinaIconCode(icon: String, condition: String): Int = when (icon.trim()) {
        "0", "00" -> 32
        "1", "01" -> 30
        "3", "7", "8", "9", "03", "07", "08", "09", "10", "11", "12",
        "21", "22", "23", "24", "25" -> 11
        "4", "04" -> 4
        "5", "05" -> 17
        "6", "06", "19" -> 18
        "13", "14", "15", "16", "17", "26", "27", "28" -> 14
        "18", "32", "49", "57" -> 20
        "20", "29", "30" -> 24
        "53", "54", "55", "56" -> 21
        else -> when {
            condition.contains("雷") -> 4
            condition.contains("雪") -> 14
            condition.contains("雨") -> 11
            condition.contains("雾") || condition.contains("霾") -> 20
            condition.contains("晴") -> 32
            condition.contains("风") -> 24
            condition.contains("云") -> 30
            else -> -1
        }
    }

    private fun isPrecipCode(code: Int): Boolean = code in 4..18 || code in setOf(40, 41, 42, 43, 45, 47)

    private fun String.containsAny(vararg values: String): Boolean = values.any { contains(it, ignoreCase = true) }

    internal const val SOURCE_OPEN_METEO = "openmeteo"
    internal const val SOURCE_OPEN_METEO_FALLBACK = "openmeteo-fallback"
    internal const val SOURCE_CHINA = "china360"

    private data class ChinaCity(
        val cityId: String,
        val province: String,
        val city: String,
        val district: String,
        val latitude: Double,
        val longitude: Double
    )
}
