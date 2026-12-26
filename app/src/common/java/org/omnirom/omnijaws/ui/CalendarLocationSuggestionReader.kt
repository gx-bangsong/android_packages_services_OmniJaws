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

/** Title matches include all upcoming events; [locations] contains only non-empty event locations. */
data class CalendarLocationSuggestions(
    val locations: List<CalendarLocationSuggestion> = emptyList(),
    val matchedLifeIndexIds: Set<String> = emptySet()
)

/** Reads event locations and titles locally; titles are immediately reduced to built-in index IDs. */
object CalendarLocationSuggestionReader {
    private const val TAG = "CalendarLocationReader"
    private const val LOOKAHEAD_DAYS = 7
    private const val MAX_SUGGESTIONS = 6

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun readNextWeek(context: Context, now: Long = System.currentTimeMillis()): CalendarLocationSuggestions {
        if (!hasPermission(context)) return CalendarLocationSuggestions()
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
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.TITLE
        )
        val grouped = linkedMapOf<String, MutableSuggestion>()
        val matchedLifeIndexIds = linkedSetOf<String>()

        try {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val locationColumn = cursor.getColumnIndex(CalendarContract.Events.EVENT_LOCATION)
                val titleColumn = cursor.getColumnIndex(CalendarContract.Events.TITLE)
                val beginColumn = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                if (beginColumn < 0) return CalendarLocationSuggestions()
                while (cursor.moveToNext()) {
                    val start = cursor.getLong(beginColumn)
                    if (start < now || start > end) continue
                    val title = if (titleColumn >= 0) cursor.getString(titleColumn).orEmpty().take(200) else ""
                    matchedLifeIndexIds.addAll(LifeIndexEngine.matchCalendarKeywords(listOf(title)))
                    if (locationColumn < 0) continue
                    val location = cursor.getString(locationColumn)
                        ?.replace(Regex("\\s+"), " ")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() && it.length <= 160 }
                        ?: continue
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
            return CalendarLocationSuggestions()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read local calendar locations", e)
            return CalendarLocationSuggestions()
        }

        return CalendarLocationSuggestions(
            locations = grouped.values
                .sortedBy { it.startsAt }
                .take(MAX_SUGGESTIONS)
                .map { CalendarLocationSuggestion(it.location, it.startsAt, it.count) },
            matchedLifeIndexIds = matchedLifeIndexIds
        )
    }

    private data class MutableSuggestion(
        val location: String,
        var startsAt: Long,
        var count: Int
    )
}
