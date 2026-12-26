/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import android.content.Context
import android.location.Geocoder
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Coordinates for a calendar place resolved by the Android platform geocoder after a user tap. */
data class ResolvedCalendarLocation(
    val name: String,
    val latitude: Double,
    val longitude: Double
)

object CalendarLocationGeocoder {
    private const val TAG = "CalendarLocationGeocoder"

    /** Run off the main thread. The event title is never passed to this method. */
    suspend fun resolve(context: Context, location: String): ResolvedCalendarLocation? =
        withContext(Dispatchers.IO) {
            val query = location.trim()
                .replace(Regex("\\s+"), " ")
                .take(160)
            if (query.isBlank() || !Geocoder.isPresent()) return@withContext null

            try {
                @Suppress("DEPRECATION")
                val addresses = Geocoder(context.applicationContext, Locale.getDefault())
                    .getFromLocationName(query, 5)
                val address = addresses.orEmpty().firstOrNull {
                    it.hasLatitude() && it.hasLongitude() &&
                        it.latitude.isFinite() && it.longitude.isFinite() &&
                        it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
                } ?: return@withContext null
                ResolvedCalendarLocation(query, address.latitude, address.longitude)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Do not put calendar text or exception details in logs; platform geocoders may use network.
                Log.w(TAG, "Android Geocoder could not resolve a calendar place")
                null
            }
        }
}
