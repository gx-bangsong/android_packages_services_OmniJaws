/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import android.content.SharedPreferences
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.android.internal.util.crdroid.OmniJawsClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.omnirom.omnijaws.R
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WeatherFeatureCards(
    weather: OmniJawsClient.WeatherInfo?,
    onOpenSettings: () -> Unit,
    onSelectSavedLocation: (SavedLocation) -> Unit,
    onFindCalendarLocationForWeather: (CalendarLocationSuggestion) -> Unit,
    onFindCalendarLocationToSave: (CalendarLocationSuggestion) -> Unit
) {
    val context = LocalContext.current
    val preferences = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var definitions by remember(context) { mutableStateOf(LifeIndexSettingsStore.definitions(context)) }
    var summaryEnabled by remember(context) { mutableStateOf(LifeIndexSettingsStore.summaryEnabled(context)) }
    var template by remember(context) { mutableStateOf(LifeIndexSettingsStore.summaryTemplate(context)) }
    var calendarEnabled by remember(context) {
        mutableStateOf(preferences.getBoolean("calendar_location_suggestions_enabled", false))
    }
    var hasCalendarPermission by remember(context) {
        mutableStateOf(CalendarLocationSuggestionReader.hasPermission(context))
    }
    var suggestions by remember(context) { mutableStateOf(CalendarLocationSuggestions()) }
    var savedLocations by remember(context) { mutableStateOf(SavedLocationsStore.get(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    DisposableEffect(context, lifecycleOwner, calendarEnabled, hasCalendarPermission) {
        val readSuggestions = {
            coroutineScope.launch {
                suggestions = if (calendarEnabled && CalendarLocationSuggestionReader.hasPermission(context)) {
                    withContext(Dispatchers.IO) { CalendarLocationSuggestionReader.readNextWeek(context) }
                } else {
                    CalendarLocationSuggestions()
                }
            }
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                readSuggestions()
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCalendarPermission = CalendarLocationSuggestionReader.hasPermission(context)
                readSuggestions()
            }
        }
        val observerRegistered = calendarEnabled && hasCalendarPermission && runCatching {
            context.contentResolver.registerContentObserver(
                CalendarContract.Events.CONTENT_URI,
                true,
                observer
            )
            true
        }.getOrDefault(false)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            if (observerRegistered) context.contentResolver.unregisterContentObserver(observer)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "life_index_definitions_v1" -> definitions = LifeIndexSettingsStore.definitions(context)
                "life_index_summary_enabled" -> summaryEnabled = LifeIndexSettingsStore.summaryEnabled(context)
                "life_index_summary_style", "life_index_custom_summary_template" ->
                    template = LifeIndexSettingsStore.summaryTemplate(context)
                "calendar_location_suggestions_enabled" ->
                    calendarEnabled = preferences.getBoolean("calendar_location_suggestions_enabled", false)
                "omnijaws_saved_locations_v1" -> savedLocations = SavedLocationsStore.get(context)
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    LaunchedEffect(calendarEnabled) {
        hasCalendarPermission = CalendarLocationSuggestionReader.hasPermission(context)
        suggestions = if (calendarEnabled && hasCalendarPermission) {
            withContext(Dispatchers.IO) { CalendarLocationSuggestionReader.readNextWeek(context) }
        } else {
            CalendarLocationSuggestions()
        }
    }

    if (weather != null) {
        val snapshot = remember(weather) { WeatherSnapshotFactory.from(weather) }
        val results = remember(snapshot, definitions) { LifeIndexEngine.evaluate(snapshot, definitions) }
        val matchedIndexIds = remember(calendarEnabled, suggestions) {
            if (calendarEnabled) suggestions.matchedLifeIndexIds else emptySet()
        }
        val prioritizedResults = remember(results, matchedIndexIds) {
            LifeIndexEngine.prioritizeCalendarMatches(results, matchedIndexIds)
        }
        val summary = remember(snapshot, prioritizedResults, template, weather.temp, weather.tempUnits, weather.feelsLike) {
            LifeIndexEngine.renderSummary(
                template = template,
                snapshot = snapshot,
                displayTemperature = WeatherSnapshotFactory.displayTemperature(weather),
                displayFeelsLike = WeatherSnapshotFactory.displayFeelsLike(weather),
                results = prioritizedResults
            )
        }
        if (summaryEnabled) LifeIndexSummaryCard(summary = summary)
    }

    if (calendarEnabled && (!hasCalendarPermission || suggestions.locations.isNotEmpty())) {
        CalendarLocationCard(
            suggestions = suggestions.locations,
            savedLocations = savedLocations,
            hasPermission = hasCalendarPermission,
            onOpenSettings = onOpenSettings,
            onSelectSavedLocation = onSelectSavedLocation,
            onFindWeatherManually = onFindCalendarLocationForWeather,
            onSaveManually = onFindCalendarLocationToSave
        )
    }

    if (savedLocations.isNotEmpty()) {
        SavedPlacesCard(savedLocations = savedLocations, onSelect = onSelectSavedLocation)
    }
}

@Composable
private fun LifeIndexSummaryCard(summary: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(
                    stringResource(R.string.omnijaws_life_index_settings_title),
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Text(summary, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun CalendarLocationCard(
    suggestions: List<CalendarLocationSuggestion>,
    savedLocations: List<SavedLocation>,
    hasPermission: Boolean,
    onOpenSettings: () -> Unit,
    onSelectSavedLocation: (SavedLocation) -> Unit,
    onFindWeatherManually: (CalendarLocationSuggestion) -> Unit,
    onSaveManually: (CalendarLocationSuggestion) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                Text(
                    stringResource(R.string.omnijaws_calendar_suggestions_title_card),
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Text(
                stringResource(R.string.omnijaws_calendar_privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!hasPermission) {
                Text(stringResource(R.string.omnijaws_calendar_suggestions_permission))
                OutlinedButton(onClick = onOpenSettings) {
                    Text(stringResource(R.string.omnijaws_standalone_settings))
                }
            } else {
                suggestions.forEach { suggestion ->
                    val saved = savedLocations.firstOrNull {
                        normalizePlaceName(it.name) == normalizePlaceName(suggestion.location)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(suggestion.location, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(
                                R.string.omnijaws_calendar_suggestion_event_count,
                                suggestion.eventCount
                            ) + " · " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                .format(Date(suggestion.startsAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (saved != null) {
                                Button(onClick = { onSelectSavedLocation(saved) }) {
                                    Text(stringResource(R.string.omnijaws_calendar_show_weather))
                                }
                                Text(
                                    stringResource(R.string.omnijaws_saved_place_added),
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                Button(onClick = { onFindWeatherManually(suggestion) }) {
                                    Text(stringResource(R.string.omnijaws_calendar_show_weather))
                                }
                                OutlinedButton(onClick = { onSaveManually(suggestion) }) {
                                    Text(stringResource(R.string.omnijaws_calendar_save_place))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedPlacesCard(
    savedLocations: List<SavedLocation>,
    onSelect: (SavedLocation) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null)
                Text(
                    stringResource(R.string.omnijaws_saved_places),
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            savedLocations.forEach { place ->
                TextButton(
                    onClick = { onSelect(place) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(place.name, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.omnijaws_calendar_show_weather))
                }
            }
        }
    }
}

private fun normalizePlaceName(name: String): String =
    name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
