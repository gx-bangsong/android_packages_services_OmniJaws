/*
 * Copyright 2026 The OmniROM Project
 * Licensed under the Apache License, Version 2.0.
 */
package org.omnirom.omnijaws.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallTopAppBar
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.omnirom.omnijaws.R
import java.util.UUID

class LifeIndexSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OmniJawsPortableTheme {
                LifeIndexSettingsScreen(
                    onBack = { finish() },
                    loadDefinitions = { LifeIndexSettingsStore.definitions(this) },
                    saveDefinitions = { LifeIndexSettingsStore.saveDefinitions(this, it) },
                    initialSummaryEnabled = LifeIndexSettingsStore.summaryEnabled(this),
                    initialStyle = LifeIndexSettingsStore.summaryStyle(this),
                    initialTemplate = LifeIndexSettingsStore.customTemplate(this),
                    saveSummaryEnabled = { LifeIndexSettingsStore.setSummaryEnabled(this, it) },
                    saveStyle = { LifeIndexSettingsStore.setSummaryStyle(this, it) },
                    saveTemplate = { LifeIndexSettingsStore.setCustomTemplate(this, it) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LifeIndexSettingsScreen(
    onBack: () -> Unit,
    loadDefinitions: () -> List<LifeIndexDefinition>,
    saveDefinitions: (List<LifeIndexDefinition>) -> Unit,
    initialSummaryEnabled: Boolean,
    initialStyle: String,
    initialTemplate: String,
    saveSummaryEnabled: (Boolean) -> Unit,
    saveStyle: (String) -> Unit,
    saveTemplate: (String) -> Unit
) {
    val definitions = remember { mutableStateListOf<LifeIndexDefinition>() }
    var summaryEnabled by remember { mutableStateOf(initialSummaryEnabled) }
    var style by remember { mutableStateOf(initialStyle) }
    var template by remember { mutableStateOf(initialTemplate) }
    var showCreateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        definitions.clear()
        definitions.addAll(loadDefinitions())
    }

    fun update(index: Int, transform: (LifeIndexDefinition) -> LifeIndexDefinition) {
        if (index !in definitions.indices) return
        definitions[index] = transform(definitions[index])
        saveDefinitions(definitions.toList())
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = { Text(stringResource(R.string.omnijaws_life_index_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.omnijaws_life_index_settings_summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stringResource(R.string.omnijaws_life_index_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.omnijaws_life_index_summary_enabled),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall
                )
                Switch(
                    checked = summaryEnabled,
                    onCheckedChange = {
                        summaryEnabled = it
                        saveSummaryEnabled(it)
                    }
                )
            }
            Text(
                stringResource(R.string.omnijaws_life_index_order),
                style = MaterialTheme.typography.titleMedium
            )

            definitions.forEachIndexed { index, definition ->
                LifeIndexEditorCard(
                    definition = definition,
                    canMoveUp = index > 0,
                    canMoveDown = index < definitions.lastIndex,
                    onEnabledChanged = { enabled -> update(index) { it.copy(enabled = enabled) } },
                    onThresholdChanged = { text ->
                        text.toFloatOrNull()?.takeIf { it.isFinite() }?.let { value ->
                            update(index) { it.copy(threshold = value) }
                        }
                    },
                    onMatchChanged = { value -> update(index) { it.copy(messageWhenMatched = value) } },
                    onOtherwiseChanged = { value -> update(index) { it.copy(messageWhenNotMatched = value) } },
                    onMoveUp = {
                        if (index > 0) {
                            val current = definitions.removeAt(index)
                            definitions.add(index - 1, current)
                            saveDefinitions(definitions.toList())
                        }
                    },
                    onMoveDown = {
                        if (index < definitions.lastIndex) {
                            val current = definitions.removeAt(index)
                            definitions.add(index + 1, current)
                            saveDefinitions(definitions.toList())
                        }
                    },
                    onDelete = {
                        definitions.removeAt(index)
                        saveDefinitions(definitions.toList())
                    }
                )
            }

            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text(stringResource(R.string.omnijaws_life_index_add_custom))
            }

            Text(stringResource(R.string.omnijaws_life_summary_style), style = MaterialTheme.typography.titleMedium)
            SummaryStylePicker(
                value = style,
                onValueChange = {
                    style = it
                    saveStyle(it)
                }
            )
            if (style == LifeIndexSettingsStore.STYLE_CUSTOM) {
                Text(
                    stringResource(R.string.omnijaws_life_summary_template_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = template,
                    onValueChange = {
                        template = it
                        saveTemplate(it)
                    },
                    label = { Text(stringResource(R.string.omnijaws_life_summary_custom_template)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateLifeIndexDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, metric, operator, threshold, matched, notMatched ->
                definitions.add(
                    LifeIndexDefinition(
                        id = "custom-${UUID.randomUUID()}",
                        name = name,
                        metric = metric,
                        operator = operator,
                        threshold = threshold,
                        enabled = true,
                        messageWhenMatched = matched,
                        messageWhenNotMatched = notMatched,
                        builtIn = false
                    )
                )
                saveDefinitions(definitions.toList())
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun LifeIndexEditorCard(
    definition: LifeIndexDefinition,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEnabledChanged: (Boolean) -> Unit,
    onThresholdChanged: (String) -> Unit,
    onMatchChanged: (String) -> Unit,
    onOtherwiseChanged: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    var thresholdText by remember(definition.id) { mutableStateOf(definition.threshold.toString()) }
    var matchText by remember(definition.id) { mutableStateOf(definition.messageWhenMatched) }
    var otherwiseText by remember(definition.id) { mutableStateOf(definition.messageWhenNotMatched) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = definition.enabled, onCheckedChange = onEnabledChanged)
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(definition.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${metricLabel(definition.metric)} ${definition.operator.symbol} ${definition.threshold}${definition.metric.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = stringResource(R.string.omnijaws_life_index_move_up))
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.omnijaws_life_index_move_down))
                }
                if (!definition.builtIn) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = stringResource(R.string.omnijaws_life_index_delete))
                    }
                }
            }
            OutlinedTextField(
                value = thresholdText,
                onValueChange = { text ->
                    thresholdText = text
                    onThresholdChanged(text)
                },
                label = { Text(stringResource(R.string.omnijaws_life_index_threshold)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = definition.enabled
            )
            OutlinedTextField(
                value = matchText,
                onValueChange = {
                    matchText = it
                    onMatchChanged(it)
                },
                label = { Text(stringResource(R.string.omnijaws_life_index_when_matched)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                enabled = definition.enabled
            )
            OutlinedTextField(
                value = otherwiseText,
                onValueChange = {
                    otherwiseText = it
                    onOtherwiseChanged(it)
                },
                label = { Text(stringResource(R.string.omnijaws_life_index_when_not_matched)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                enabled = definition.enabled
            )
        }
    }
}

@Composable
private fun SummaryStylePicker(value: String, onValueChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val styles = listOf(
        LifeIndexSettingsStore.STYLE_SHORT to stringResource(R.string.omnijaws_life_summary_style_short),
        LifeIndexSettingsStore.STYLE_FRIENDLY to stringResource(R.string.omnijaws_life_summary_style_friendly),
        LifeIndexSettingsStore.STYLE_FORMAL to stringResource(R.string.omnijaws_life_summary_style_formal),
        LifeIndexSettingsStore.STYLE_PLAYFUL to stringResource(R.string.omnijaws_life_summary_style_playful),
        LifeIndexSettingsStore.STYLE_CUSTOM to stringResource(R.string.omnijaws_life_summary_style_custom)
    )
    val selected = styles.firstOrNull { it.first == value }?.second ?: styles[1].second
    androidx.compose.material3.OutlinedButton(
        onClick = { expanded = true },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(selected)
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        styles.forEach { (key, label) ->
            DropdownMenuItem(
                text = { Text(label) },
                onClick = {
                    expanded = false
                    onValueChange(key)
                }
            )
        }
    }
}

@Composable
private fun CreateLifeIndexDialog(
    onDismiss: () -> Unit,
    onCreate: (String, WeatherMetric, RuleOperator, Float, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var threshold by remember { mutableStateOf("0") }
    var matched by remember { mutableStateOf("") }
    var notMatched by remember { mutableStateOf("") }
    var metric by remember { mutableStateOf(WeatherMetric.TEMPERATURE) }
    var ruleOperator by remember { mutableStateOf(RuleOperator.GREATER_OR_EQUAL) }
    var metricMenu by remember { mutableStateOf(false) }
    var operatorMenu by remember { mutableStateOf(false) }
    val thresholdValue = threshold.toFloatOrNull()?.takeIf { it.isFinite() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.omnijaws_life_index_add_custom)) },
        text = {
            Column(
                modifier = Modifier.height(460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.omnijaws_life_index_name)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                SelectionButton(metricLabel(metric), onClick = { metricMenu = true })
                DropdownMenu(expanded = metricMenu, onDismissRequest = { metricMenu = false }) {
                    WeatherMetric.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(metricLabel(option)) },
                            onClick = { metric = option; metricMenu = false }
                        )
                    }
                }
                SelectionButton(ruleOperator.symbol, onClick = { operatorMenu = true })
                DropdownMenu(expanded = operatorMenu, onDismissRequest = { operatorMenu = false }) {
                    RuleOperator.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text("${option.symbol}  (${option.id})") },
                            onClick = {
                                ruleOperator = option
                                operatorMenu = false
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = threshold,
                    onValueChange = { threshold = it },
                    label = { Text(stringResource(R.string.omnijaws_life_index_threshold)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = matched,
                    onValueChange = { matched = it },
                    label = { Text(stringResource(R.string.omnijaws_life_index_when_matched)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                OutlinedTextField(
                    value = notMatched,
                    onValueChange = { notMatched = it },
                    label = { Text(stringResource(R.string.omnijaws_life_index_when_not_matched)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && thresholdValue != null && matched.isNotBlank(),
                onClick = {
                    onCreate(
                        name.trim(), metric, ruleOperator, thresholdValue!!,
                        matched.trim(),
                        notMatched.ifBlank { matched }.trim()
                    )
                }
            ) { Text(stringResource(R.string.omnijaws_life_index_create)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.omnijaws_life_index_cancel)) }
        }
    )
}

@Composable
private fun SelectionButton(label: String, onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(label)
    }
}

@Composable
private fun metricLabel(metric: WeatherMetric): String = when (metric) {
    WeatherMetric.TEMPERATURE -> stringResource(R.string.omnijaws_metric_temperature)
    WeatherMetric.FEELS_LIKE -> stringResource(R.string.omnijaws_metric_feels_like)
    WeatherMetric.HUMIDITY -> stringResource(R.string.omnijaws_metric_humidity)
    WeatherMetric.WIND_SPEED -> stringResource(R.string.omnijaws_metric_wind_speed)
    WeatherMetric.UV_INDEX -> stringResource(R.string.omnijaws_metric_uv_index)
    WeatherMetric.VISIBILITY -> stringResource(R.string.omnijaws_metric_visibility)
    WeatherMetric.PRECIPITATION_LIKELY -> stringResource(R.string.omnijaws_metric_precipitation)
}
