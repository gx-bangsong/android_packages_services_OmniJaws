/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import java.util.Calendar
import java.util.Locale

 data class CalendarLocationSuggestion(
    val location: String,
    val startsAt: Long,
    val eventCount: Int
)

/** Reads only the event-location field from the on-device calendar. No calendar data is uploaded. */
object CalendarLocationSuggestionReader {
    private const val TAG = "CalendarLocationReader"
    private const val LOOKAHEAD_DAYS = 7
    private const val MAX_SUGGESTIONS = 6

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun readNextWeek(context: Context, now: Long = System.currentTimeMillis()): List<CalendarLocationSuggestion> {
        if (!hasPermission(context)) return emptyList()
        val endCalendar = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DATE, LOOKAHEAD_DAYS)
        }
        val end = endCalendar.timeInMillis
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(now.toString())
            .appendPath(end.toString())
            .build()
        val projection = arrayOf(
            CalendarContract.Instances.BEGIN,
            CalendarContract.Events.EVENT_LOCATION
        )
        val selection = "${CalendarContract.Events.EVENT_LOCATION} IS NOT NULL AND " +
            "${CalendarContract.Events.EVENT_LOCATION} != ''"
        val grouped = linkedMapOf<String, MutableSuggestion>()

        try {
            context.contentResolver.query(
                uri,
                projection,
                selection,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val locationColumn = cursor.getColumnIndex(CalendarContract.Events.EVENT_LOCATION)
                val beginColumn = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                if (locationColumn < 0 || beginColumn < 0) return emptyList()
                while (cursor.moveToNext()) {
                    val location = cursor.getString(locationColumn)
                        ?.replace(Regex("\\s+"), " ")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() && it.length <= 160 }
                        ?: continue
                    val start = cursor.getLong(beginColumn)
                    if (start < now || start > end) continue
                    val key = location.lowercase(Locale.ROOT)
                    val existing = grouped[key]
                    if (existing == null) {
                        grouped[key] = MutableSuggestion(location, start, 1)
                    } else {
                        existing.count++
                        if (start < existing.startsAt) existing.startsAt = start
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.i(TAG, "Calendar permission was revoked while reading suggestions")
            return emptyList()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read local calendar locations", e)
            return emptyList()
        }

        return grouped.values
            .sortedBy { it.startsAt }
            .take(MAX_SUGGESTIONS)
            .map { CalendarLocationSuggestion(it.location, it.startsAt, it.count) }
    }

    private data class MutableSuggestion(
        val location: String,
        var startsAt: Long,
        var count: Int
    )
}
