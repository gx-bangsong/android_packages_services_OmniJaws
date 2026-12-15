/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.standalone

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.preference.PreferenceManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.omnirom.omnijaws.R

@RunWith(AndroidJUnit4::class)
class StandaloneHomeUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<StandaloneMainActivity>()

    @Test
    fun homeShowsActionsAndCalendarAccessRemainsOptIn() {
        val activity = composeRule.activity
        composeRule.onNodeWithContentDescription(
            activity.getString(R.string.omnijaws_standalone_pick_city)
        ).assertExists()
        composeRule.onNodeWithContentDescription(
            activity.getString(R.string.omnijaws_standalone_settings)
        ).assertExists().performClick()
        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_calendar_suggestions_title)
        ).assertExists()
        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_standalone_provider_openmeteo)
        ).assertExists()
        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_standalone_provider_china)
        ).assertExists()
        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_life_index_settings_title)
        ).assertExists()
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            activity.checkSelfPermission(Manifest.permission.READ_CALENDAR)
        )
        assertFalse(
            PreferenceManager.getDefaultSharedPreferences(activity)
                .getBoolean("calendar_location_suggestions_enabled", false)
        )
    }
}
