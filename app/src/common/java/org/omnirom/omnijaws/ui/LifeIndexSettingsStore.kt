/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import android.content.Context
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject
import org.omnirom.omnijaws.R

object LifeIndexSettingsStore {
    private const val KEY_DEFINITIONS = "life_index_definitions_v1"
    private const val KEY_SUMMARY_ENABLED = "life_index_summary_enabled"
    private const val KEY_SUMMARY_STYLE = "life_index_summary_style"
    private const val KEY_CUSTOM_TEMPLATE = "life_index_custom_summary_template"

    const val STYLE_SHORT = "short"
    const val STYLE_FRIENDLY = "friendly"
    const val STYLE_FORMAL = "formal"
    const val STYLE_PLAYFUL = "playful"
    const val STYLE_CUSTOM = "custom"

    fun definitions(context: Context): List<LifeIndexDefinition> {
        val defaults = defaultDefinitions(context)
        val raw = PreferenceManager.getDefaultSharedPreferences(context)
            .getString(KEY_DEFINITIONS, null) ?: return defaults
        return runCatching {
            val array = JSONArray(raw)
            val stored = mutableListOf<LifeIndexDefinition>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id", "").trim()
                val metric = WeatherMetric.fromId(item.optString("metric", "")) ?: continue
                if (id.isBlank()) continue
                val default = defaults.firstOrNull { it.id == id }
                val isBuiltIn = default != null || item.optBoolean("builtIn", false)
                stored += LifeIndexDefinition(
                    id = id,
                    name = if (default != null) default.name else item.optString("name", "").trim(),
                    metric = metric,
                    operator = RuleOperator.fromId(item.optString("operator", "gte")),
                    threshold = item.optDouble("threshold", 0.0).toFloat(),
                    enabled = item.optBoolean("enabled", true),
                    messageWhenMatched = item.optString("match", "").trim(),
                    messageWhenNotMatched = item.optString("otherwise", "").trim(),
                    builtIn = isBuiltIn
                )
            }
            val storedIds = stored.mapTo(mutableSetOf()) { it.id }
            stored + defaults.filterNot { it.id in storedIds }
        }.getOrElse { defaults }
    }

    fun saveDefinitions(context: Context, definitions: List<LifeIndexDefinition>) {
        val array = JSONArray()
        definitions.forEach { definition ->
            array.put(JSONObject()
                .put("id", definition.id)
                .put("name", definition.name)
                .put("metric", definition.metric.id)
                .put("operator", definition.operator.id)
                .put("threshold", definition.threshold.toDouble())
                .put("enabled", definition.enabled)
                .put("match", definition.messageWhenMatched)
                .put("otherwise", definition.messageWhenNotMatched)
                .put("builtIn", definition.builtIn))
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(KEY_DEFINITIONS, array.toString())
            .apply()
    }

    fun summaryEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(KEY_SUMMARY_ENABLED, true)

    fun setSummaryEnabled(context: Context, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean(KEY_SUMMARY_ENABLED, enabled)
            .apply()
    }

    fun summaryStyle(context: Context): String =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getString(KEY_SUMMARY_STYLE, STYLE_FRIENDLY) ?: STYLE_FRIENDLY

    fun setSummaryStyle(context: Context, style: String) {
        val allowed = setOf(STYLE_SHORT, STYLE_FRIENDLY, STYLE_FORMAL, STYLE_PLAYFUL, STYLE_CUSTOM)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(KEY_SUMMARY_STYLE, if (style in allowed) style else STYLE_FRIENDLY)
            .apply()
    }

    fun customTemplate(context: Context): String =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getString(KEY_CUSTOM_TEMPLATE, "") ?: ""

    fun setCustomTemplate(context: Context, template: String) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(KEY_CUSTOM_TEMPLATE, template)
            .apply()
    }

    fun summaryTemplate(context: Context): String = when (summaryStyle(context)) {
        STYLE_SHORT -> context.getString(R.string.omnijaws_life_summary_template_short)
        STYLE_FORMAL -> context.getString(R.string.omnijaws_life_summary_template_formal)
        STYLE_PLAYFUL -> context.getString(R.string.omnijaws_life_summary_template_playful)
        STYLE_CUSTOM -> customTemplate(context).ifBlank {
            context.getString(R.string.omnijaws_life_summary_template_friendly)
        }
        else -> context.getString(R.string.omnijaws_life_summary_template_friendly)
    }

    private fun defaultDefinitions(context: Context) = listOf(
        LifeIndexDefinition(
            id = "clothing",
            name = context.getString(R.string.omnijaws_life_index_clothing),
            metric = WeatherMetric.FEELS_LIKE,
            operator = RuleOperator.LESS_THAN,
            threshold = 8f,
            enabled = true,
            messageWhenMatched = context.getString(R.string.omnijaws_life_index_clothing_cold),
            messageWhenNotMatched = context.getString(R.string.omnijaws_life_index_clothing_mild),
            builtIn = true
        ),
        LifeIndexDefinition(
            id = "umbrella",
            name = context.getString(R.string.omnijaws_life_index_umbrella),
            metric = WeatherMetric.PRECIPITATION_LIKELY,
            operator = RuleOperator.EQUALS,
            threshold = 1f,
            enabled = true,
            messageWhenMatched = context.getString(R.string.omnijaws_life_index_umbrella_rain),
            messageWhenNotMatched = context.getString(R.string.omnijaws_life_index_umbrella_clear),
            builtIn = true
        ),
        LifeIndexDefinition(
            id = "uv",
            name = context.getString(R.string.omnijaws_life_index_uv),
            metric = WeatherMetric.UV_INDEX,
            operator = RuleOperator.GREATER_OR_EQUAL,
            threshold = 6f,
            enabled = true,
            messageWhenMatched = context.getString(R.string.omnijaws_life_index_uv_high),
            messageWhenNotMatched = context.getString(R.string.omnijaws_life_index_uv_low),
            builtIn = true
        ),
        LifeIndexDefinition(
            id = "outdoor",
            name = context.getString(R.string.omnijaws_life_index_outdoor),
            metric = WeatherMetric.WIND_SPEED,
            operator = RuleOperator.GREATER_OR_EQUAL,
            threshold = 35f,
            enabled = true,
            messageWhenMatched = context.getString(R.string.omnijaws_life_index_outdoor_windy),
            messageWhenNotMatched = context.getString(R.string.omnijaws_life_index_outdoor_ok),
            builtIn = true
        ),
        LifeIndexDefinition(
            id = "carwash",
            name = context.getString(R.string.omnijaws_life_index_carwash),
            metric = WeatherMetric.PRECIPITATION_LIKELY,
            operator = RuleOperator.EQUALS,
            threshold = 1f,
            enabled = true,
            messageWhenMatched = context.getString(R.string.omnijaws_life_index_carwash_rain),
            messageWhenNotMatched = context.getString(R.string.omnijaws_life_index_carwash_ok),
            builtIn = true
        )
    )
}
