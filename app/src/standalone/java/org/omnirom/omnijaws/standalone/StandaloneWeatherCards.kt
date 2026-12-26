/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.standalone

import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Thunderstorm
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.omnirom.omnijaws.R
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val HOURLY_ITEM_WIDTH = 64.dp
private val HOURLY_ITEM_SPACING = 4.dp
private const val MAX_HOURLY_ITEMS = 24
private const val ONE_HOUR_MILLIS = 60L * 60L * 1000L

/** A standalone equivalent of the crDroid 16.0 dashboard's unboxed weather summary. */
@Composable
internal fun StandaloneWeatherSummary(weather: StandaloneWeather) {
    val unknownCondition = stringResource(R.string.omnijaws_standalone_unknown_condition)
    val condition = weather.snapshot.condition.ifBlank { unknownCondition }
    val currentTemperature = weather.snapshot.temperatureC?.takeIf { it.isFinite() }
    val temperatureText = currentTemperature?.let { "${it.roundToInt()}°C" } ?: "–"
    val today = weather.daily.firstOrNull { it.lowC.isFinite() && it.highC.isFinite() }
    val enterScale = remember(weather.conditionCode) { Animatable(0.5f) }
    val enterAlpha = remember(weather.conditionCode) { Animatable(0f) }
    val icon = weatherIcon(weather.conditionCode, condition)

    LaunchedEffect(weather.conditionCode) {
        enterScale.snapTo(0.5f)
        enterAlpha.snapTo(0f)
        launch { enterScale.animateTo(1f, tween(450)) }
        launch { enterAlpha.animateTo(1f, tween(400)) }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = temperatureText,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Light),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = condition,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    textAlign = TextAlign.End,
                    overflow = TextOverflow.Ellipsis
                )
                if (today != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.ArrowDownward,
                            contentDescription = stringResource(R.string.omnijaws_standalone_low),
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${today.lowC.roundToInt()}°",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Outlined.ArrowUpward,
                            contentDescription = stringResource(R.string.omnijaws_standalone_high),
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "${today.highC.roundToInt()}°",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Icon(
            imageVector = icon,
            contentDescription = condition,
            modifier = Modifier
                .size(160.dp)
                .graphicsLayer {
                    scaleX = enterScale.value
                    scaleY = enterScale.value
                    alpha = enterAlpha.value
                },
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
internal fun StandaloneHourlyForecastCard(hourlyForecasts: List<StandaloneHourlyForecast>) {
    val items = remember(hourlyForecasts) { hourlyForecasts.take(MAX_HOURLY_ITEMS) }
    if (items.isEmpty()) return

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val is24Hour = AndroidDateFormat.is24HourFormat(context)
    val hourFormat = remember(configuration, is24Hour) {
        val locale = Locale.getDefault()
        SimpleDateFormat(AndroidDateFormat.getBestDateTimePattern(locale, "j"), locale)
    }
    val nowLabel = stringResource(R.string.omnijaws_standalone_hour_now)
    val currentHourStart = remember(items) {
        System.currentTimeMillis() / ONE_HOUR_MILLIS * ONE_HOUR_MILLIS
    }
    val contentWidth = HOURLY_ITEM_WIDTH * items.size + HOURLY_ITEM_SPACING * (items.size - 1)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)) {
            Text(
                text = stringResource(R.string.omnijaws_standalone_hourly_forecast),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(HOURLY_ITEM_SPACING)) {
                    items.forEach { hourly ->
                        val timeText = remember(hourly.timestampMillis, hourFormat, currentHourStart, nowLabel) {
                            when {
                                hourly.timestampMillis <= 0L -> nowLabel
                                hourly.timestampMillis >= currentHourStart &&
                                    hourly.timestampMillis < currentHourStart + ONE_HOUR_MILLIS -> nowLabel
                                else -> hourFormat.format(Date(hourly.timestampMillis))
                            }
                        }
                        Column(
                            modifier = Modifier
                                .width(HOURLY_ITEM_WIDTH)
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = hourly.temperatureC?.takeIf { it.isFinite() }
                                    ?.let { "${it.roundToInt()}°" } ?: "–",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Icon(
                                imageVector = weatherIcon(hourly.conditionCode, hourly.condition),
                                contentDescription = hourly.condition.takeIf { it.isNotBlank() },
                                modifier = Modifier.size(28.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (items.count { it.temperatureC?.isFinite() == true } > 1) {
                    Spacer(modifier = Modifier.height(8.dp))
                    HourlyTemperatureGraph(
                        temperatures = items.map { it.temperatureC },
                        modifier = Modifier
                            .width(contentWidth)
                            .height(48.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HourlyTemperatureGraph(
    temperatures: List<Float?>,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val density = androidx.compose.ui.platform.LocalDensity.current
    val itemWidthPx = with(density) { HOURLY_ITEM_WIDTH.toPx() }
    val cellStepPx = with(density) { (HOURLY_ITEM_WIDTH + HOURLY_ITEM_SPACING).toPx() }

    Canvas(modifier = modifier) {
        val finite = temperatures.filterNotNull().filter { it.isFinite() }
        if (finite.size < 2) return@Canvas

        val minTemperature = finite.minOrNull() ?: return@Canvas
        val maxTemperature = finite.maxOrNull() ?: return@Canvas
        val range = (maxTemperature - minTemperature).coerceAtLeast(1f)
        val paddingY = 6.dp.toPx()
        val path = Path()
        var hasPoint = false
        temperatures.forEachIndexed { index, temperature ->
            if (temperature == null || !temperature.isFinite()) return@forEachIndexed
            val x = index * cellStepPx + itemWidthPx / 2f
            val y = paddingY + (1f - (temperature - minTemperature) / range) * (size.height - 2 * paddingY)
            if (hasPoint) path.lineTo(x, y) else path.moveTo(x, y)
            hasPoint = true
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
internal fun StandaloneDailyForecastCard(weather: StandaloneWeather) {
    val forecasts = remember(weather.daily) {
        weather.daily.filter { it.date.isNotBlank() && it.lowC.isFinite() && it.highC.isFinite() }
    }
    if (forecasts.isEmpty()) return

    var expanded by remember(forecasts) { mutableStateOf(false) }
    val todayLabel = stringResource(R.string.omnijaws_standalone_today)
    val showMoreLabel = stringResource(R.string.omnijaws_standalone_show_more)
    val showLessLabel = stringResource(R.string.omnijaws_standalone_show_less)
    val collapsedCount = 3.coerceAtMost(forecasts.size)
    val globalMin = forecasts.minOf { it.lowC }
    val globalMax = forecasts.maxOf { it.highC }
    val currentTemperature = weather.snapshot.temperatureC?.takeIf { it.isFinite() }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(modifier = Modifier.padding(vertical = 16.dp)) {
            Text(
                text = stringResource(R.string.omnijaws_standalone_daily_forecast),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))

            forecasts.take(collapsedCount).forEachIndexed { index, forecast ->
                DailyForecastRow(
                    forecast = forecast,
                    isToday = index == 0,
                    todayLabel = todayLabel,
                    globalMin = globalMin,
                    globalMax = globalMax,
                    currentTemperature = if (index == 0) currentTemperature else null
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column {
                    forecasts.drop(collapsedCount).forEach { forecast ->
                        DailyForecastRow(
                            forecast = forecast,
                            isToday = false,
                            todayLabel = todayLabel,
                            globalMin = globalMin,
                            globalMax = globalMax,
                            currentTemperature = null
                        )
                    }
                }
            }

            if (forecasts.size > collapsedCount) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (expanded) showLessLabel else showMoreLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyForecastRow(
    forecast: StandaloneForecast,
    isToday: Boolean,
    todayLabel: String,
    globalMin: Float,
    globalMax: Float,
    currentTemperature: Float?
) {
    val dayName = remember(forecast.date, isToday, todayLabel) {
        if (isToday) todayLabel else formatDayName(forecast.date)
    }
    val icon = weatherIcon(forecast.conditionCode, forecast.condition)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = dayName,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(min = 56.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = icon,
            contentDescription = forecast.condition.takeIf { it.isNotBlank() },
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "${forecast.lowC.roundToInt()}°",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp)
        )
        TemperatureRangeBar(
            low = forecast.lowC,
            high = forecast.highC,
            globalMin = globalMin,
            globalMax = globalMax,
            currentTemperature = currentTemperature,
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .padding(horizontal = 8.dp)
        )
        Text(
            text = "${forecast.highC.roundToInt()}°",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp)
        )
    }
}

@Composable
private fun TemperatureRangeBar(
    low: Float,
    high: Float,
    globalMin: Float,
    globalMax: Float,
    currentTemperature: Float?,
    modifier: Modifier = Modifier
) {
    val range = (globalMax - globalMin).coerceAtLeast(1f)
    val startFraction = ((low - globalMin) / range).coerceIn(0f, 1f)
    val endFraction = ((high - globalMin) / range).coerceIn(0f, 1f)
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val markerRing = MaterialTheme.colorScheme.surfaceBright
    val markerColor = MaterialTheme.colorScheme.onSurface

    Canvas(modifier = modifier) {
        val radius = size.height / 2
        val usableWidth = size.width - 2 * radius
        drawLine(
            color = trackColor,
            start = Offset(radius, size.height / 2),
            end = Offset(size.width - radius, size.height / 2),
            strokeWidth = size.height,
            cap = StrokeCap.Round
        )
        val barStart = radius + usableWidth * startFraction
        val barEnd = (radius + usableWidth * endFraction).coerceAtLeast(barStart)
        drawLine(
            color = activeColor,
            start = Offset(barStart, size.height / 2),
            end = Offset(barEnd, size.height / 2),
            strokeWidth = size.height,
            cap = StrokeCap.Round
        )
        currentTemperature?.takeIf { it.isFinite() }?.let { temperature ->
            val fraction = ((temperature - globalMin) / range).coerceIn(0f, 1f)
            val centerX = radius + usableWidth * fraction
            drawCircle(markerRing, radius, Offset(centerX, size.height / 2))
            drawCircle(markerColor, radius * 0.6f, Offset(centerX, size.height / 2))
        }
    }
}

private data class StandaloneWeatherDetail(
    val icon: ImageVector,
    val title: String,
    val value: String,
    val subtitle: String? = null,
    val progress: Float? = null,
    val progressColor: Color? = null
)

@Composable
internal fun StandaloneDetailCardsGrid(weather: StandaloneWeather) {
    val snapshot = weather.snapshot
    val feelsLikeTitle = stringResource(R.string.omnijaws_standalone_feels_like)
    val uvTitle = stringResource(R.string.omnijaws_standalone_uv_index)
    val humidityTitle = stringResource(R.string.omnijaws_standalone_humidity)
    val windTitle = stringResource(R.string.omnijaws_standalone_wind)
    val visibilityTitle = stringResource(R.string.omnijaws_standalone_visibility)
    val precipitationTitle = stringResource(R.string.omnijaws_standalone_precipitation)
    val precipitationLikely = stringResource(R.string.omnijaws_standalone_precipitation_likely)
    val precipitationUnlikely = stringResource(R.string.omnijaws_standalone_precipitation_unlikely)
    val uvLow = stringResource(R.string.omnijaws_standalone_uv_low)
    val uvModerate = stringResource(R.string.omnijaws_standalone_uv_moderate)
    val uvHigh = stringResource(R.string.omnijaws_standalone_uv_high)
    val uvVeryHigh = stringResource(R.string.omnijaws_standalone_uv_very_high)
    val uvExtreme = stringResource(R.string.omnijaws_standalone_uv_extreme)
    val feelsLike = snapshot.feelsLikeC?.takeIf { it.isFinite() }
    val actualTemperature = snapshot.temperatureC?.takeIf { it.isFinite() }
    val uv = snapshot.uvIndex?.takeIf { it.isFinite() }
    val humidity = snapshot.humidity?.takeIf { it.isFinite() }
    val wind = snapshot.windSpeedKmh?.takeIf { it.isFinite() }
    val visibility = snapshot.visibilityKm?.takeIf { it.isFinite() }
    val details = mutableListOf<StandaloneWeatherDetail>()

    if (feelsLike != null) {
        val delta = actualTemperature?.let { (feelsLike - it).roundToInt() }
        val deltaText = when {
            delta == null -> null
            delta > 0 -> "Δ +$delta°"
            delta < 0 -> "Δ −${abs(delta)}°"
            else -> "Δ 0°"
        }
        details += StandaloneWeatherDetail(
            icon = Icons.Outlined.DeviceThermostat,
            title = feelsLikeTitle,
            value = "${feelsLike.roundToInt()}°C",
            subtitle = deltaText
        )
    }
    if (uv != null) {
        val level = when {
            uv <= 2f -> uvLow
            uv <= 5f -> uvModerate
            uv <= 7f -> uvHigh
            uv <= 10f -> uvVeryHigh
            else -> uvExtreme
        }
        val uvColor = when {
            uv <= 2f -> MaterialTheme.colorScheme.tertiary
            uv <= 5f -> MaterialTheme.colorScheme.secondary
            uv <= 7f -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.error
        }
        details += StandaloneWeatherDetail(
            icon = Icons.Outlined.WbSunny,
            title = uvTitle,
            value = uv.roundToInt().toString(),
            subtitle = level,
            progress = (uv / 11f).coerceIn(0f, 1f),
            progressColor = uvColor
        )
    }
    if (humidity != null) {
        details += StandaloneWeatherDetail(
            icon = Icons.Outlined.WaterDrop,
            title = humidityTitle,
            value = "${humidity.roundToInt()}%",
            progress = (humidity / 100f).coerceIn(0f, 1f)
        )
    }
    if (wind != null) {
        details += StandaloneWeatherDetail(
            icon = Icons.Outlined.Air,
            title = windTitle,
            value = "${wind.roundToInt()} km/h"
        )
    }
    if (visibility != null) {
        val visibilityText = if (visibility >= 10f) {
            "${visibility.roundToInt()} km"
        } else {
            String.format(Locale.getDefault(), "%.1f km", visibility)
        }
        details += StandaloneWeatherDetail(
            icon = Icons.Outlined.Visibility,
            title = visibilityTitle,
            value = visibilityText
        )
    }
    val precipitation = snapshot.precipitationLikely
    if (precipitation != null) {
        details += StandaloneWeatherDetail(
            icon = Icons.Outlined.WaterDrop,
            title = precipitationTitle,
            value = if (precipitation) precipitationLikely else precipitationUnlikely
        )
    }
    if (details.isEmpty()) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        details.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { detail ->
                    StandaloneDetailCard(
                        detail = detail,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StandaloneDetailCard(detail: StandaloneWeatherDetail, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.heightIn(min = 160.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = detail.icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = detail.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = detail.value,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            detail.subtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            detail.progress?.let { progress ->
                DetailProgressBar(
                    fraction = progress,
                    activeColor = detail.progressColor ?: MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
            }
        }
    }
}

@Composable
private fun DetailProgressBar(
    fraction: Float,
    activeColor: Color,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val clamped = fraction.coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        val centerY = size.height / 2
        drawLine(
            color = trackColor,
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = size.height,
            cap = StrokeCap.Round
        )
        if (clamped > 0f) {
            drawLine(
                color = activeColor,
                start = Offset(0f, centerY),
                end = Offset(size.width * clamped, centerY),
                strokeWidth = size.height,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun weatherIcon(conditionCode: Int, condition: String): ImageVector {
    val normalized = condition.lowercase(Locale.ROOT)
    return when {
        conditionCode in setOf(3, 4, 37, 38, 39, 45, 47) ||
            normalized.contains("thunder") || normalized.contains("雷") -> Icons.Outlined.Thunderstorm
        conditionCode in 13..18 || conditionCode == 5 || conditionCode == 6 ||
            normalized.contains("snow") || normalized.contains("雪") -> Icons.Outlined.AcUnit
        conditionCode in 9..12 || conditionCode in 40..43 || conditionCode == 8 || conditionCode == 10 ||
            normalized.contains("rain") || normalized.contains("drizzle") || normalized.contains("雨") -> Icons.Outlined.WaterDrop
        conditionCode == 24 || conditionCode == 23 || normalized.contains("wind") || normalized.contains("风") -> Icons.Outlined.Air
        conditionCode in setOf(31, 32, 33, 34) || normalized.contains("sun") || normalized.contains("晴") -> Icons.Outlined.WbSunny
        else -> Icons.Outlined.Cloud
    }
}

private fun formatDayName(date: String): String = runCatching {
    LocalDate.parse(date).format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
}.getOrElse { date }
