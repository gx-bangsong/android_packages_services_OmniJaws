/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.omnirom.omnijaws.R

@RunWith(AndroidJUnit4::class)
class LifeIndexSettingsUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<LifeIndexSettingsActivity>()

    @Test
    fun settingsExposeBuiltinIndexesSummaryStylesAndCustomRuleEditor() {
        val activity = composeRule.activity
        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_life_index_summary_enabled)
        ).assertExists()
        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_life_index_clothing)
        ).assertExists()
        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_life_summary_style)
        ).assertExists()

        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_life_index_add_custom)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText(
            activity.getString(R.string.omnijaws_life_index_create)
        ).assertExists()
    }
}
