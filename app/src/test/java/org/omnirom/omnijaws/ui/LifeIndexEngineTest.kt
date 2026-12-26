/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LifeIndexEngineTest {
    private val snapshot = WeatherSnapshot(
        city = "Zürich",
        condition = "Rain",
        temperatureC = 12f,
        feelsLikeC = 9f,
        humidity = 65f,
        windSpeedKmh = 22f,
        uvIndex = 7f,
        visibilityKm = 8f,
        precipitationLikely = true
    )

    @Test
    fun evaluatesRulesAndHidesDisabledIndexes() {
        val definitions = listOf(
            rule("uv", WeatherMetric.UV_INDEX, RuleOperator.GREATER_OR_EQUAL, 6f, enabled = true),
            rule("wind", WeatherMetric.WIND_SPEED, RuleOperator.GREATER_THAN, 25f, enabled = true),
            rule("hidden", WeatherMetric.HUMIDITY, RuleOperator.GREATER_THAN, 40f, enabled = false)
        )

        val results = LifeIndexEngine.evaluate(snapshot, definitions)

        assertEquals(listOf("uv", "wind"), results.map { it.id })
        assertTrue(results.first().matched)
        assertFalse(results.last().matched)
        assertEquals("matched:uv", results.first().message)
        assertEquals("otherwise:wind", results.last().message)
    }

    @Test
    fun skipsRulesWhoseWeatherValueIsUnavailable() {
        val definitions = listOf(
            rule("precip", WeatherMetric.PRECIPITATION_LIKELY, RuleOperator.EQUALS, 1f, enabled = true),
            rule("uv", WeatherMetric.UV_INDEX, RuleOperator.GREATER_OR_EQUAL, 4f, enabled = true)
        )
        val unavailable = snapshot.copy(precipitationLikely = null, uvIndex = null)

        assertTrue(LifeIndexEngine.evaluate(unavailable, definitions).isEmpty())
    }

    @Test
    fun rendersOnlyLocalRuleTextAndSupportsUserTemplateTokens() {
        val rules = listOf(rule("rain", WeatherMetric.PRECIPITATION_LIKELY, RuleOperator.EQUALS, 1f, true))
        val results = LifeIndexEngine.evaluate(snapshot, rules)
        val text = LifeIndexEngine.renderSummary(
            "{city}: {condition}, {temperature}, {feels_like}; {tips}",
            snapshot,
            "12°C",
            "9°C",
            results
        )

        assertEquals("Zürich: Rain, 12°C, 9°C; matched:rain", text)
    }

    @Test
    fun matchesCalendarKeywordsAndPinsRelevantBuiltinIndexes() {
        val matched = LifeIndexEngine.matchCalendarKeywords(
            listOf("Rainy commute", "Afternoon picnic", "Pack sunscreen", "洗车预约")
        )
        assertEquals(setOf("umbrella", "outdoor", "uv", "carwash"), matched)
        assertEquals(setOf("clothing"), LifeIndexEngine.matchCalendarKeywords(listOf("冬季穿衣提醒")))
        assertEquals(setOf("umbrella", "outdoor"), LifeIndexEngine.matchCalendarKeywords(listOf("雨天徒步")))
        assertTrue(LifeIndexEngine.matchCalendarKeywords(listOf("Brainstorm planning")).isEmpty())

        val results = LifeIndexEngine.evaluate(
            snapshot,
            listOf(
                rule("clothing", WeatherMetric.FEELS_LIKE, RuleOperator.LESS_THAN, 10f, true),
                rule("umbrella", WeatherMetric.PRECIPITATION_LIKELY, RuleOperator.EQUALS, 1f, true),
                rule("uv", WeatherMetric.UV_INDEX, RuleOperator.GREATER_OR_EQUAL, 6f, true)
            )
        )
        assertEquals(
            listOf("umbrella", "uv", "clothing"),
            LifeIndexEngine.prioritizeCalendarMatches(results, setOf("uv", "umbrella")).map { it.id }
        )
    }

    @Test
    fun formatsBooleanAndNumericRuleReadings() {
        assertEquals("是", LifeIndexEngine.formatRuleValue(1f, WeatherMetric.PRECIPITATION_LIKELY))
        assertEquals("18km/h", LifeIndexEngine.formatRuleValue(18f, WeatherMetric.WIND_SPEED))
    }

    private fun rule(
        id: String,
        metric: WeatherMetric,
        operator: RuleOperator,
        threshold: Float,
        enabled: Boolean
    ) = LifeIndexDefinition(
        id = id,
        name = id,
        metric = metric,
        operator = operator,
        threshold = threshold,
        enabled = enabled,
        messageWhenMatched = "matched:$id",
        messageWhenNotMatched = "otherwise:$id",
        builtIn = false
    )
}
