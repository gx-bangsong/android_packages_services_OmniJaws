/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/** A small local rule language; user-authored entries are data, never executable code. */
enum class WeatherMetric(val id: String, val unit: String, val isBoolean: Boolean = false) {
    TEMPERATURE("temperature", "°C"),
    FEELS_LIKE("feels_like", "°C"),
    HUMIDITY("humidity", "%"),
    WIND_SPEED("wind_speed", "km/h"),
    UV_INDEX("uv_index", ""),
    VISIBILITY("visibility", "km"),
    PRECIPITATION_LIKELY("precipitation_likely", "", isBoolean = true);

    companion object {
        fun fromId(id: String): WeatherMetric? = entries.firstOrNull { it.id == id }
    }
}

enum class RuleOperator(val id: String, val symbol: String) {
    LESS_THAN("lt", "<"),
    LESS_OR_EQUAL("lte", "≤"),
    GREATER_THAN("gt", ">"),
    GREATER_OR_EQUAL("gte", "≥"),
    EQUALS("eq", "=");

    companion object {
        fun fromId(id: String): RuleOperator = entries.firstOrNull { it.id == id } ?: GREATER_OR_EQUAL
    }
}

data class LifeIndexDefinition(
    val id: String,
    val name: String,
    val metric: WeatherMetric,
    val operator: RuleOperator,
    val threshold: Float,
    val enabled: Boolean,
    val messageWhenMatched: String,
    val messageWhenNotMatched: String,
    val builtIn: Boolean
)

data class WeatherSnapshot(
    val city: String,
    val condition: String,
    val temperatureC: Float?,
    val feelsLikeC: Float?,
    val humidity: Float?,
    val windSpeedKmh: Float?,
    val uvIndex: Float?,
    val visibilityKm: Float?,
    val precipitationLikely: Boolean?
) {
    fun valueFor(metric: WeatherMetric): Float? = when (metric) {
        WeatherMetric.TEMPERATURE -> temperatureC
        WeatherMetric.FEELS_LIKE -> feelsLikeC
        WeatherMetric.HUMIDITY -> humidity
        WeatherMetric.WIND_SPEED -> windSpeedKmh
        WeatherMetric.UV_INDEX -> uvIndex
        WeatherMetric.VISIBILITY -> visibilityKm
        WeatherMetric.PRECIPITATION_LIKELY -> precipitationLikely?.let { if (it) 1f else 0f }
    }
}

data class LifeIndexResult(
    val id: String,
    val name: String,
    val metric: WeatherMetric,
    val matched: Boolean,
    val value: Float,
    val message: String,
    val builtIn: Boolean
)

object LifeIndexEngine {
    private val calendarKeywordsByIndex = linkedMapOf(
        "clothing" to listOf(
            "clothing", "what to wear", "outfit", "dress code", "jacket", "coat", "warm clothes",
            "穿衣", "穿搭", "衣服", "外套", "保暖"
        ),
        "umbrella" to listOf(
            "umbrella", "rain", "rainy", "rainstorm", "showers", "wet weather",
            "雨伞", "下雨", "雨天", "降雨", "雷雨", "暴雨", "雨衣", "雨具"
        ),
        "uv" to listOf(
            "uv", "ultraviolet", "sunscreen", "sunblock", "spf", "sun protection", "sunburn",
            "防晒", "紫外线", "日晒", "晒太阳"
        ),
        "outdoor" to listOf(
            "outdoor", "picnic", "hike", "hiking", "trek", "camp", "camping", "jog", "jogging",
            "run", "running", "walk", "walking", "cycling", "bike ride", "gardening",
            "野餐", "露营", "徒步", "登山", "户外", "慢跑", "骑行", "散步"
        ),
        "carwash" to listOf(
            "car wash", "carwash", "wash the car", "wash car", "clean the car", "vehicle wash",
            "洗车", "汽车清洗"
        )
    )

    fun evaluate(
        snapshot: WeatherSnapshot,
        definitions: List<LifeIndexDefinition>
    ): List<LifeIndexResult> = definitions.asSequence()
        .filter { it.enabled }
        .mapNotNull { definition ->
            val value = snapshot.valueFor(definition.metric)?.takeIf { it.isFinite() }
                ?: return@mapNotNull null
            val matched = compare(value, definition.threshold, definition.operator)
            LifeIndexResult(
                id = definition.id,
                name = definition.name,
                metric = definition.metric,
                matched = matched,
                value = value,
                message = if (matched) definition.messageWhenMatched else definition.messageWhenNotMatched,
                builtIn = definition.builtIn
            )
        }
        .toList()

    /** Match event titles locally; only built-in index IDs are returned, never the title text. */
    fun matchCalendarKeywords(titles: Iterable<String>): Set<String> {
        val normalizedTitles = titles.asSequence()
            .map(::normalizeCalendarTitle)
            .filter { it.isNotEmpty() }
            .toList()
        if (normalizedTitles.isEmpty()) return emptySet()

        return calendarKeywordsByIndex.mapNotNullTo(linkedSetOf()) { (indexId, keywords) ->
            indexId.takeIf {
                normalizedTitles.any { title -> keywords.any { title.containsCalendarKeyword(it) } }
            }
        }
    }

    /** Keep matching indexes first while preserving the configured order within each group. */
    fun prioritizeCalendarMatches(
        results: List<LifeIndexResult>,
        matchedIndexIds: Set<String>
    ): List<LifeIndexResult> = results.withIndex()
        .sortedWith(
            compareBy<IndexedValue<LifeIndexResult>> { if (it.value.id in matchedIndexIds) 0 else 1 }
                .thenBy { it.index }
        )
        .map { it.value }

    private fun normalizeCalendarTitle(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun String.containsCalendarKeyword(keyword: String): Boolean {
        val normalizedKeyword = normalizeCalendarTitle(keyword)
        if (normalizedKeyword.firstOrNull()?.code?.let { it > 127 } == true) {
            return contains(normalizedKeyword)
        }
        val pattern = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(normalizedKeyword)}(?![\\p{L}\\p{N}])")
        return pattern.containsMatchIn(this)
    }

    fun renderSummary(
        template: String,
        snapshot: WeatherSnapshot,
        displayTemperature: String,
        displayFeelsLike: String,
        results: List<LifeIndexResult>
    ): String {
        val tips = results.take(3).map { it.message.trim() }.filter { it.isNotEmpty() }
            .joinToString("；")
        val rendered = template
            .replace("{city}", snapshot.city.ifBlank { "–" })
            .replace("{condition}", snapshot.condition.ifBlank { "–" })
            .replace("{temperature}", displayTemperature.ifBlank { "–" })
            .replace("{feels_like}", displayFeelsLike.ifBlank { "–" })
            .replace("{tips}", tips.ifBlank { "–" })
            .trim()
        return rendered.ifBlank { snapshot.condition.ifBlank { "–" } }
    }

    fun formatRuleValue(value: Float, metric: WeatherMetric): String {
        val number = if (metric.isBoolean) {
            if (value >= 0.5f) "是" else "否"
        } else {
            val rounded = if (metric == WeatherMetric.UV_INDEX) {
                String.format(Locale.getDefault(), "%.1f", value)
            } else {
                value.roundToInt().toString()
            }
            rounded + metric.unit
        }
        return number
    }

    private fun compare(value: Float, threshold: Float, operator: RuleOperator): Boolean = when (operator) {
        RuleOperator.LESS_THAN -> value < threshold
        RuleOperator.LESS_OR_EQUAL -> value <= threshold
        RuleOperator.GREATER_THAN -> value > threshold
        RuleOperator.GREATER_OR_EQUAL -> value >= threshold
        RuleOperator.EQUALS -> value == threshold
    }
}
