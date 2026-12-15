/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import android.content.Context
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

 data class SavedLocation(
    val name: String,
    val latitude: Double,
    val longitude: Double
) {
    val id: String
        get() = String.format(Locale.US, "%.4f,%.4f", latitude, longitude)
}

object SavedLocationsStore {
    private const val KEY_SAVED_LOCATIONS = "omnijaws_saved_locations_v1"
    private const val MAX_SAVED_LOCATIONS = 12

    fun get(context: Context): List<SavedLocation> {
        val raw = PreferenceManager.getDefaultSharedPreferences(context)
            .getString(KEY_SAVED_LOCATIONS, null) ?: return emptyList()
        return runCatching {
            val values = JSONArray(raw)
            buildList {
                for (i in 0 until values.length()) {
                    val value = values.optJSONObject(i) ?: continue
                    val name = value.optString("name", "").trim()
                    val latitude = value.optDouble("latitude", Double.NaN)
                    val longitude = value.optDouble("longitude", Double.NaN)
                    if (name.isNotEmpty() && latitude.isFinite() && longitude.isFinite()) {
                        add(SavedLocation(name, latitude, longitude))
                    }
                }
            }.distinctBy { it.id }.take(MAX_SAVED_LOCATIONS)
        }.getOrElse { emptyList() }
    }

    fun save(context: Context, location: SavedLocation) {
        val updated = (listOf(location) + get(context).filterNot { it.id == location.id })
            .take(MAX_SAVED_LOCATIONS)
        val values = JSONArray()
        updated.forEach {
            values.put(JSONObject()
                .put("name", it.name)
                .put("latitude", it.latitude)
                .put("longitude", it.longitude))
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(KEY_SAVED_LOCATIONS, values.toString())
            .apply()
    }

    fun remove(context: Context, id: String) {
        val values = JSONArray()
        get(context).filterNot { it.id == id }.forEach {
            values.put(JSONObject()
                .put("name", it.name)
                .put("latitude", it.latitude)
                .put("longitude", it.longitude))
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(KEY_SAVED_LOCATIONS, values.toString())
            .apply()
    }
}
