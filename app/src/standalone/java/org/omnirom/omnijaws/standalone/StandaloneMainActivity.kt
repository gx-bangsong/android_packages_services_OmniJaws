/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.standalone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.preference.PreferenceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.omnirom.omnijaws.R
import org.omnirom.omnijaws.ui.CalendarLocationSuggestion
import org.omnirom.omnijaws.ui.CalendarLocationGeocoder
import org.omnirom.omnijaws.ui.CalendarLocationSuggestionReader
import org.omnirom.omnijaws.ui.CalendarLocationSuggestions
import org.omnirom.omnijaws.ui.LifeIndexEngine
import org.omnirom.omnijaws.ui.LifeIndexSettingsActivity
import org.omnirom.omnijaws.ui.LifeIndexSettingsStore
import org.omnirom.omnijaws.ui.SavedLocation
import org.omnirom.omnijaws.ui.SavedLocationsStore
import org.omnirom.omnijaws.ui.WeatherSnapshot
import org.omnirom.omnijaws.ui.OmniJawsPortableTheme
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.function.Consumer

private enum class PickerPurpose { CURRENT, SAVE_ONLY }

private data class StandaloneUiState(
    val activePlace: SavedPlace? = null,
    val weather: StandaloneWeather? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val sourcePreference: String = StandaloneWeatherRepository.SOURCE_OPEN_METEO,
    val calendarEnabled: Boolean = false,
    val calendarPermission: Boolean = false,
    val calendarSuggestions: CalendarLocationSuggestions = CalendarLocationSuggestions(),
    val savedPlaces: List<SavedLocation> = emptyList(),
    val showSettings: Boolean = false
)

class StandaloneMainActivity : ComponentActivity() {
    private val state = MutableStateFlow(StandaloneUiState())
    private var pickerPurpose = PickerPurpose.CURRENT

    private val locationPicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val purpose = pickerPurpose
        pickerPurpose = PickerPurpose.CURRENT
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        val name = data.getStringExtra(StandaloneLocationPickerActivity.EXTRA_NAME) ?: return@registerForActivityResult
        val lat = data.getDoubleExtra(StandaloneLocationPickerActivity.EXTRA_LATITUDE, Double.NaN)
        val lon = data.getDoubleExtra(StandaloneLocationPickerActivity.EXTRA_LONGITUDE, Double.NaN)
        if (!lat.isFinite() || !lon.isFinite()) return@registerForActivityResult
        val place = SavedPlace(name, lat, lon)
        when (purpose) {
            PickerPurpose.SAVE_ONLY -> {
                SavedLocationsStore.save(this, SavedLocation(name, lat, lon))
                state.update { it.copy(savedPlaces = SavedLocationsStore.get(this)) }
            }
            PickerPurpose.CURRENT -> activate(place)
        }
    }

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) requestDeviceLocation()
        else state.update { it.copy(error = getString(R.string.omnijaws_standalone_permission)) }
    }

    private val calendarPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        StandalonePreferences.setCalendarEnabled(this, granted)
        state.update {
            it.copy(
                calendarEnabled = granted,
                calendarPermission = granted,
                calendarSuggestions = if (granted) it.calendarSuggestions else CalendarLocationSuggestions()
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val currentPlace = StandalonePreferences.activePlace(this)
        state.value = StandaloneUiState(
            activePlace = currentPlace,
            sourcePreference = StandalonePreferences.source(this),
            calendarEnabled = StandalonePreferences.calendarEnabled(this),
            calendarPermission = CalendarLocationSuggestionReader.hasPermission(this),
            savedPlaces = SavedLocationsStore.get(this)
        )
        setContent {
            OmniJawsPortableTheme {
                val current by state.asStateFlow().collectAsState()
                StandaloneHomeScreen(
                    state = current,
                    onRefresh = { current.activePlace?.let(::refreshWeather) },
                    onPickLocation = { launchLocationPicker(PickerPurpose.CURRENT) },
                    onUseDeviceLocation = ::useDeviceLocation,
                    onSettings = { state.update { it.copy(showSettings = true) } },
                    onCloseSettings = { state.update { it.copy(showSettings = false) } },
                    onSourceChanged = ::setSource,
                    onCalendarToggle = ::setCalendarSuggestionsEnabled,
                    onCalendarSuggestionsChanged = { suggestions ->
                        state.update { currentState -> currentState.copy(calendarSuggestions = suggestions) }
                    },
                    onOpenLifeIndexes = {
                        state.update { it.copy(showSettings = false) }
                        startActivity(Intent(this, LifeIndexSettingsActivity::class.java))
                    },
                    onSelectSavedPlace = { activate(SavedPlace(it.name, it.latitude, it.longitude)) },
                    onRemoveSavedPlace = {
                        SavedLocationsStore.remove(this, it.id)
                        state.update { currentState -> currentState.copy(savedPlaces = SavedLocationsStore.get(this)) }
                    },
                    onFindCalendarWeather = { openCalendarLocation(it) },
                    onSaveCalendarPlace = { launchLocationPicker(PickerPurpose.SAVE_ONLY) }
                )
            }
        }
        if (currentPlace != null) refreshWeather(currentPlace)
    }

    override fun onResume() {
        super.onResume()
        val granted = CalendarLocationSuggestionReader.hasPermission(this)
        val enabled = StandalonePreferences.calendarEnabled(this) && granted
        if (!granted && StandalonePreferences.calendarEnabled(this)) {
            StandalonePreferences.setCalendarEnabled(this, false)
        }
        val saved = SavedLocationsStore.get(this)
        state.update { current ->
            current.copy(
                calendarPermission = granted,
                calendarEnabled = enabled,
                calendarSuggestions = if (enabled) current.calendarSuggestions else CalendarLocationSuggestions(),
                savedPlaces = saved
            )
        }
    }

    private fun launchLocationPicker(purpose: PickerPurpose) {
        pickerPurpose = purpose
        locationPicker.launch(Intent(this, StandaloneLocationPickerActivity::class.java))
    }

    private fun activate(place: SavedPlace) {
        StandalonePreferences.saveActivePlace(this, place)
        state.update { it.copy(activePlace = place, weather = null, error = null) }
        refreshWeather(place)
    }

    private fun refreshWeather(place: SavedPlace) {
        state.update { it.copy(activePlace = place, isLoading = true, error = null) }
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    StandaloneWeatherRepository.load(
                        applicationContext,
                        place,
                        state.value.sourcePreference
                    )
                }
            }
            result.onSuccess { weather ->
                state.update { it.copy(weather = weather, isLoading = false, error = null) }
            }.onFailure {
                state.update { it.copy(weather = null, isLoading = false, error = getString(R.string.omnijaws_standalone_load_error)) }
            }
        }
    }

    private fun setSource(source: String) {
        StandalonePreferences.setSource(this, source)
        state.update { it.copy(sourcePreference = source, showSettings = false) }
        state.value.activePlace?.let(::refreshWeather)
    }

    private fun setCalendarSuggestionsEnabled(enabled: Boolean) {
        if (!enabled) {
            StandalonePreferences.setCalendarEnabled(this, false)
            state.update {
                it.copy(calendarEnabled = false, calendarSuggestions = CalendarLocationSuggestions())
            }
            return
        }
        if (CalendarLocationSuggestionReader.hasPermission(this)) {
            StandalonePreferences.setCalendarEnabled(this, true)
            state.update { it.copy(calendarEnabled = true, calendarPermission = true) }
        } else {
            calendarPermission.launch(Manifest.permission.READ_CALENDAR)
        }
    }

    private fun openCalendarLocation(suggestion: CalendarLocationSuggestion) {
        lifecycleScope.launch {
            val resolved = CalendarLocationGeocoder.resolve(applicationContext, suggestion.location)
            if (resolved == null) {
                Toast.makeText(
                    this@StandaloneMainActivity,
                    R.string.omnijaws_calendar_location_unresolved,
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val place = SavedPlace(resolved.name, resolved.latitude, resolved.longitude)
            SavedLocationsStore.save(
                this@StandaloneMainActivity,
                SavedLocation(place.name, place.latitude, place.longitude)
            )
            state.update { it.copy(savedPlaces = SavedLocationsStore.get(this@StandaloneMainActivity)) }
            activate(place)
        }
    }

    private fun useDeviceLocation() {
        val fineGranted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) {
            locationPermission.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ))
            return
        }
        requestDeviceLocation()
    }

    private fun requestDeviceLocation() {
        val manager = getSystemService(LocationManager::class.java)
        if (manager == null) {
            state.update { it.copy(error = getString(R.string.omnijaws_standalone_permission)) }
            return
        }
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        val last = providers.asSequence().filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
        if (last != null) {
            activate(SavedPlace(getString(R.string.omnijaws_standalone_current_location), last.latitude, last.longitude))
            return
        }
        val provider = providers.firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        if (provider == null) {
            state.update { it.copy(error = getString(R.string.omnijaws_standalone_permission)) }
            return
        }
        try {
            manager.getCurrentLocation(provider, null, mainExecutor, Consumer<Location?> { location ->
                if (location == null) {
                    state.update { it.copy(error = getString(R.string.omnijaws_standalone_permission)) }
                } else {
                    activate(SavedPlace(getString(R.string.omnijaws_standalone_current_location), location.latitude, location.longitude))
                }
            })
        } catch (e: SecurityException) {
            state.update { it.copy(error = getString(R.string.omnijaws_standalone_permission)) }
        }
    }
}

private object StandalonePreferences {
    private const val KEY_ACTIVE_NAME = "standalone_active_location_name"
    private const val KEY_ACTIVE_LATITUDE = "standalone_active_location_latitude"
    private const val KEY_ACTIVE_LONGITUDE = "standalone_active_location_longitude"
    private const val KEY_SOURCE = "standalone_weather_source"
    private const val KEY_CALENDAR = "calendar_location_suggestions_enabled"

    fun activePlace(context: Context): SavedPlace? {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val name = prefs.getString(KEY_ACTIVE_NAME, null)?.takeIf { it.isNotBlank() } ?: return null
        if (!prefs.contains(KEY_ACTIVE_LATITUDE) || !prefs.contains(KEY_ACTIVE_LONGITUDE)) return null
        val lat = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_ACTIVE_LATITUDE, 0L))
        val lon = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_ACTIVE_LONGITUDE, 0L))
        return if (lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) {
            SavedPlace(name, lat, lon)
        } else null
    }

    fun saveActivePlace(context: Context, place: SavedPlace) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(KEY_ACTIVE_NAME, place.name)
            .putLong(KEY_ACTIVE_LATITUDE, java.lang.Double.doubleToRawLongBits(place.latitude))
            .putLong(KEY_ACTIVE_LONGITUDE, java.lang.Double.doubleToRawLongBits(place.longitude))
            .apply()
    }

    fun source(context: Context): String = PreferenceManager.getDefaultSharedPreferences(context)
        .getString(KEY_SOURCE, StandaloneWeatherRepository.SOURCE_OPEN_METEO)
        ?: StandaloneWeatherRepository.SOURCE_OPEN_METEO

    fun setSource(context: Context, source: String) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString(KEY_SOURCE, source).apply()
    }

    fun calendarEnabled(context: Context): Boolean = PreferenceManager.getDefaultSharedPreferences(context)
        .getBoolean(KEY_CALENDAR, false)

    fun setCalendarEnabled(context: Context, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY_CALENDAR, enabled).apply()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StandaloneHomeScreen(
    state: StandaloneUiState,
    onRefresh: () -> Unit,
    onPickLocation: () -> Unit,
    onUseDeviceLocation: () -> Unit,
    onSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onSourceChanged: (String) -> Unit,
    onCalendarToggle: (Boolean) -> Unit,
    onCalendarSuggestionsChanged: (CalendarLocationSuggestions) -> Unit,
    onOpenLifeIndexes: () -> Unit,
    onSelectSavedPlace: (SavedLocation) -> Unit,
    onRemoveSavedPlace: (SavedLocation) -> Unit,
    onFindCalendarWeather: (CalendarLocationSuggestion) -> Unit,
    onSaveCalendarPlace: (CalendarLocationSuggestion) -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = {
            TopAppBar(
                title = { Text(state.activePlace?.name ?: stringResource(R.string.standalone_app_name)) },
                actions = {
                    IconButton(onClick = onPickLocation) {
                        Icon(Icons.Outlined.AddLocationAlt, contentDescription = stringResource(R.string.omnijaws_standalone_pick_city))
                    }
                    IconButton(onClick = onRefresh, enabled = state.activePlace != null && !state.isLoading) {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.omnijaws_standalone_refresh))
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.omnijaws_standalone_settings))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.activePlace == null) {
                EmptyLocationCard(onUseDeviceLocation, onPickLocation)
            }
            if (state.isLoading) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
                    shape = MaterialTheme.shapes.extraLarge
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator()
                        Text("  ${stringResource(R.string.omnijaws_standalone_refresh)}…")
                    }
                }
            }
            state.error?.let { error ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = MaterialTheme.shapes.extraLarge
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(error, color = MaterialTheme.colorScheme.onErrorContainer)
                        OutlinedButton(onClick = onPickLocation) {
                            Text(stringResource(R.string.omnijaws_standalone_search_location))
                        }
                    }
                }
            }
            state.weather?.let { weather ->
                StandaloneWeatherSummary(weather)
                StandaloneLifeIndexCard(weather.snapshot, state.calendarSuggestions)
            }
            StandaloneCalendarSuggestions(
                enabled = state.calendarEnabled,
                hasPermission = state.calendarPermission,
                suggestions = state.calendarSuggestions,
                savedPlaces = state.savedPlaces,
                onSuggestionsChanged = onCalendarSuggestionsChanged,
                onOpenSettings = onSettings,
                onSelectSavedPlace = onSelectSavedPlace,
                onFindWeatherManually = onFindCalendarWeather,
                onSaveManually = onSaveCalendarPlace
            )
            if (state.savedPlaces.isNotEmpty()) {
                SavedPlacesSection(state.savedPlaces, onSelectSavedPlace, onRemoveSavedPlace)
            }
            state.weather?.let { weather ->
                StandaloneHourlyForecastCard(weather.hourly)
                StandaloneDailyForecastCard(weather)
                StandaloneDetailCardsGrid(weather)
                Text(
                    when (weather.source) {
                        StandaloneWeatherRepository.SOURCE_CHINA -> stringResource(R.string.omnijaws_standalone_unofficial_note)
                        StandaloneWeatherRepository.SOURCE_OPEN_METEO_FALLBACK -> stringResource(R.string.omnijaws_standalone_fallback_note)
                        else -> stringResource(R.string.omnijaws_standalone_openmeteo_attribution)
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    if (state.showSettings) {
        StandaloneSettingsDialog(
            source = state.sourcePreference,
            calendarEnabled = state.calendarEnabled,
            onDismiss = onCloseSettings,
            onSourceChanged = onSourceChanged,
            onCalendarToggle = onCalendarToggle,
            onOpenLifeIndexes = onOpenLifeIndexes
        )
    }
}

@Composable
private fun EmptyLocationCard(onUseDeviceLocation: () -> Unit, onPickLocation: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.omnijaws_standalone_permission))
            Button(onClick = onUseDeviceLocation, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null)
                Text("  ${stringResource(R.string.omnijaws_standalone_current_location)}")
            }
            OutlinedButton(onClick = onPickLocation, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.omnijaws_standalone_search_location))
            }
        }
    }
}

@Composable
private fun StandaloneLifeIndexCard(
    snapshot: WeatherSnapshot,
    calendarSuggestions: CalendarLocationSuggestions
) {
    val context = LocalContext.current
    val preferences = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var definitions by remember(context) { mutableStateOf(LifeIndexSettingsStore.definitions(context)) }
    var summaryEnabled by remember(context) { mutableStateOf(LifeIndexSettingsStore.summaryEnabled(context)) }
    var template by remember(context) { mutableStateOf(LifeIndexSettingsStore.summaryTemplate(context)) }
    DisposableEffect(preferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "life_index_definitions_v1" -> definitions = LifeIndexSettingsStore.definitions(context)
                "life_index_summary_enabled" -> summaryEnabled = LifeIndexSettingsStore.summaryEnabled(context)
                "life_index_summary_style", "life_index_custom_summary_template" -> template = LifeIndexSettingsStore.summaryTemplate(context)
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    if (!summaryEnabled) return
    val results = remember(snapshot, definitions) { LifeIndexEngine.evaluate(snapshot, definitions) }
    val matchedIndexIds = remember(calendarSuggestions) { calendarSuggestions.matchedLifeIndexIds }
    val prioritizedResults = remember(results, matchedIndexIds) {
        LifeIndexEngine.prioritizeCalendarMatches(results, matchedIndexIds)
    }
    val summary = remember(snapshot, prioritizedResults, template) {
        LifeIndexEngine.renderSummary(
            template,
            snapshot,
            snapshot.temperatureC?.let { "${it.toInt()}°C" }.orEmpty(),
            snapshot.feelsLikeC?.let { "${it.toInt()}°C" }.orEmpty(),
            prioritizedResults
        )
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Lightbulb,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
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
private fun StandaloneCalendarSuggestions(
    enabled: Boolean,
    hasPermission: Boolean,
    suggestions: CalendarLocationSuggestions,
    savedPlaces: List<SavedLocation>,
    onSuggestionsChanged: (CalendarLocationSuggestions) -> Unit,
    onOpenSettings: () -> Unit,
    onSelectSavedPlace: (SavedLocation) -> Unit,
    onFindWeatherManually: (CalendarLocationSuggestion) -> Unit,
    onSaveManually: (CalendarLocationSuggestion) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    DisposableEffect(context, lifecycleOwner, enabled, hasPermission) {
        val readSuggestions = {
            coroutineScope.launch {
                val updated = if (enabled && CalendarLocationSuggestionReader.hasPermission(context)) {
                    withContext(Dispatchers.IO) { CalendarLocationSuggestionReader.readNextWeek(context) }
                } else CalendarLocationSuggestions()
                onSuggestionsChanged(updated)
            }
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                readSuggestions()
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) readSuggestions()
        }
        val observerRegistered = enabled && hasPermission && runCatching {
            context.contentResolver.registerContentObserver(
                CalendarContract.Events.CONTENT_URI,
                true,
                observer
            )
            true
        }.getOrDefault(false)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        readSuggestions()
        onDispose {
            if (observerRegistered) context.contentResolver.unregisterContentObserver(observer)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }
    if (!enabled || (hasPermission && suggestions.locations.isEmpty())) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.omnijaws_calendar_suggestions_title_card), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.omnijaws_calendar_privacy_note), style = MaterialTheme.typography.bodySmall)
            if (!hasPermission) {
                Text(stringResource(R.string.omnijaws_calendar_suggestions_permission))
                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.omnijaws_standalone_settings)) }
            } else {
                suggestions.locations.forEach { suggestion ->
                    val saved = savedPlaces.firstOrNull { normalizeName(it.name) == normalizeName(suggestion.location) }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(suggestion.location, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.omnijaws_calendar_suggestion_event_count, suggestion.eventCount) +
                                " · " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(suggestion.startsAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (saved != null) {
                                Button(onClick = { onSelectSavedPlace(saved) }) { Text(stringResource(R.string.omnijaws_calendar_show_weather)) }
                                Text(stringResource(R.string.omnijaws_saved_place_added), modifier = Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodySmall)
                            } else {
                                Button(onClick = { onFindWeatherManually(suggestion) }) { Text(stringResource(R.string.omnijaws_calendar_show_weather)) }
                                OutlinedButton(onClick = { onSaveManually(suggestion) }) { Text(stringResource(R.string.omnijaws_calendar_save_place)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedPlacesSection(
    places: List<SavedLocation>,
    onSelect: (SavedLocation) -> Unit,
    onRemove: (SavedLocation) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.omnijaws_saved_places), style = MaterialTheme.typography.titleMedium)
            places.forEach { place ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onSelect(place) }, modifier = Modifier.weight(1f)) {
                        Text(place.name, modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                        Text(stringResource(R.string.omnijaws_calendar_show_weather))
                    }
                    TextButton(onClick = { onRemove(place) }) { Text(stringResource(R.string.omnijaws_standalone_remove)) }
                }
            }
        }
    }
}

@Composable
private fun StandaloneSettingsDialog(
    source: String,
    calendarEnabled: Boolean,
    onDismiss: () -> Unit,
    onSourceChanged: (String) -> Unit,
    onCalendarToggle: (Boolean) -> Unit,
    onOpenLifeIndexes: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.omnijaws_standalone_settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.omnijaws_standalone_provider), style = MaterialTheme.typography.titleSmall)
                SourceChoice(
                    title = stringResource(R.string.omnijaws_standalone_provider_openmeteo),
                    selected = source == StandaloneWeatherRepository.SOURCE_OPEN_METEO,
                    onClick = { onSourceChanged(StandaloneWeatherRepository.SOURCE_OPEN_METEO) }
                )
                SourceChoice(
                    title = stringResource(R.string.omnijaws_standalone_provider_china),
                    selected = source == StandaloneWeatherRepository.SOURCE_CHINA,
                    onClick = { onSourceChanged(StandaloneWeatherRepository.SOURCE_CHINA) }
                )
                if (source == StandaloneWeatherRepository.SOURCE_CHINA) {
                    Text(stringResource(R.string.omnijaws_standalone_unofficial_note), style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.omnijaws_calendar_suggestions_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.omnijaws_calendar_suggestions_summary), style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = calendarEnabled, onCheckedChange = onCalendarToggle)
                }
                TextButton(onClick = onOpenLifeIndexes) {
                    Text(stringResource(R.string.omnijaws_life_index_settings_title))
                }
                Text(stringResource(R.string.omnijaws_life_index_disclaimer), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.omnijaws_life_index_cancel)) } }
    )
}

@Composable
private fun SourceChoice(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(title, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun normalizeName(value: String): String = value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

