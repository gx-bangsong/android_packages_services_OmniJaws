/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.standalone

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.omnirom.omnijaws.R
import org.omnirom.omnijaws.ui.OmniJawsPortableTheme
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

internal data class SearchPlace(val name: String, val detail: String, val latitude: Double, val longitude: Double)

class StandaloneLocationPickerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_NAME = "standalone_location_name"
        const val EXTRA_LATITUDE = "standalone_location_latitude"
        const val EXTRA_LONGITUDE = "standalone_location_longitude"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OmniJawsPortableTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    LocationSearchScreen(
                        onBack = { finish() },
                        onSelected = { result ->
                            setResult(Activity.RESULT_OK, Intent().apply {
                                putExtra(EXTRA_NAME, result.name)
                                putExtra(EXTRA_LATITUDE, result.latitude)
                                putExtra(EXTRA_LONGITUDE, result.longitude)
                            })
                            finish()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocationSearchScreen(onBack: () -> Unit, onSelected: (SearchPlace) -> Unit) {
    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    val results = remember { mutableStateListOf<SearchPlace>() }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = { Text(stringResource(R.string.omnijaws_standalone_pick_city)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { value ->
                    query = value
                    job?.cancel()
                    if (value.isBlank()) {
                        results.clear()
                        isSearching = false
                    } else {
                        isSearching = true
                        job = scope.launch {
                            delay(400)
                            val found = withContext(Dispatchers.IO) { searchPlaces(value) }
                            results.clear()
                            results.addAll(found)
                            isSearching = false
                        }
                    }
                },
                label = { Text(stringResource(R.string.omnijaws_standalone_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            if (isSearching) CircularProgressIndicator()
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(results) { place ->
                    Card(modifier = Modifier.fillMaxWidth().clickable { onSelected(place) }) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(place.name, style = MaterialTheme.typography.titleMedium)
                            Text(place.detail, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private fun searchPlaces(input: String): List<SearchPlace> {
    val result = mutableListOf<SearchPlace>()
    return runCatching {
        val language = Locale.getDefault().language
        val encoded = URLEncoder.encode(input.trim(), Charsets.UTF_8.name())
        val url = "https://secure.geonames.org/searchJSON?name_startsWith=$encoded" +
            "&lang=$language&username=omnijaws&maxRows=20"
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 12_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "OmniJawsStandalone/1.0")
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val entries = JSONObject(response).optJSONArray("geonames") ?: return emptyList()
            val seen = mutableSetOf<String>()
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                if (entry.optInt("population", 0) <= 0) continue
                val name = entry.optString("name")
                val country = entry.optString("countryName")
                val region = entry.optString("adminName1")
                val latitude = entry.optString("lat").toDoubleOrNull() ?: continue
                val longitude = entry.optString("lng").toDoubleOrNull() ?: continue
                val key = "$name,${entry.optString("countryId")}".lowercase(Locale.ROOT)
                if (!seen.add(key)) continue
                result.add(SearchPlace(name, listOf(region, country).filter { it.isNotBlank() }.joinToString(", "), latitude, longitude))
                if (result.size >= 6) break
            }
            result
        } finally {
            connection.disconnect()
        }
    }.getOrElse { emptyList() }
}
