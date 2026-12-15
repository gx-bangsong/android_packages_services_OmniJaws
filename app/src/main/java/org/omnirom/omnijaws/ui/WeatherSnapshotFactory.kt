/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import com.android.internal.util.crdroid.OmniJawsClient

object WeatherSnapshotFactory {
    fun from(weather: OmniJawsClient.WeatherInfo): WeatherSnapshot {
        val isFahrenheit = weather.tempUnits?.contains("F", ignoreCase = true) == true
        val temp = weather.temp?.trim()?.toFloatOrNull()?.let { if (isFahrenheit) (it - 32f) / 1.8f else it }
        val feelsLike = weather.feelsLike.takeIf { it.isFinite() }
            ?.let { if (isFahrenheit) (it - 32f) / 1.8f else it }
        val humidity = weather.humidity?.takeUnless { it.isBlank() || it == "-" }
            ?.replace("%", "")?.trim()?.toFloatOrNull()
        val windSpeed = weather.windSpeed?.trim()?.substringBefore(' ')?.toFloatOrNull()
        val windInKmh = when {
            windSpeed == null -> null
            weather.windUnits?.let { units ->
                units.contains("mph", ignoreCase = true) || units.contains("m/h", ignoreCase = true)
            } == true -> windSpeed * 1.609344f
            weather.windUnits?.contains("m/s", ignoreCase = true) == true -> windSpeed * 3.6f
            weather.windUnits?.contains("knot", ignoreCase = true) == true -> windSpeed * 1.852f
            else -> windSpeed
        }
        val visibility = weather.visibility.takeIf { it.isFinite() }
            ?.let { if (isFahrenheit) it * 1.609344f else it }
        val forecastCodes = buildList<Int> {
            weather.conditionCode.takeIf { it >= 0 }?.let(::add)
            weather.forecasts.orEmpty().take(2).mapNotNullTo(this) { it.conditionCode.takeIf { code -> code >= 0 } }
            weather.hourlyForecasts.orEmpty().take(24).mapNotNullTo(this) { it.conditionCode.takeIf { code -> code >= 0 } }
        }
        val condition = weather.condition.orEmpty()
        val precipitationLikely = if (forecastCodes.isEmpty() && condition.isBlank()) {
            null
        } else {
            forecastCodes.any(::isPrecipitationCode) || condition.containsAny(
                "雨", "雪", "雷", "rain", "snow", "drizzle", "thunder"
            )
        }

        return WeatherSnapshot(
            city = weather.city.orEmpty(),
            condition = weather.condition.orEmpty(),
            temperatureC = temp,
            feelsLikeC = feelsLike,
            humidity = humidity,
            windSpeedKmh = windInKmh,
            uvIndex = weather.uvi.takeIf { it.isFinite() },
            visibilityKm = visibility,
            precipitationLikely = precipitationLikely
        )
    }

    fun displayTemperature(weather: OmniJawsClient.WeatherInfo): String =
        listOfNotNull(weather.temp?.takeIf { it.isNotBlank() }, weather.tempUnits?.takeIf { it.isNotBlank() })
            .joinToString("")

    fun displayFeelsLike(weather: OmniJawsClient.WeatherInfo): String =
        if (weather.feelsLike.isFinite()) "${weather.feelsLike.toInt()}${weather.tempUnits.orEmpty()}" else "–"

    private fun isPrecipitationCode(code: Int): Boolean =
        code in 0..18 || code in setOf(40, 41, 42, 43, 45, 47)

    private fun String.containsAny(vararg values: String): Boolean =
        values.any { contains(it, ignoreCase = true) }
}
