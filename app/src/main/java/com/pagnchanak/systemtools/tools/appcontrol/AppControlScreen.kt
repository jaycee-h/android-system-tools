package com.pagnchanak.systemtools.tools.appcontrol

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pagnchanak.systemtools.apps.AppIcon
import com.pagnchanak.systemtools.apps.InstalledApp
import com.pagnchanak.systemtools.tools.appcontrol.AppControl.PackageState
import com.pagnchanak.systemtools.ui.components.EmptyState
import com.pagnchanak.systemtools.ui.components.GroupGap
import com.pagnchanak.systemtools.ui.components.GroupedListItem
import com.pagnchanak.systemtools.ui.components.LoadingState
import com.pagnchanak.systemtools.ui.components.SearchField
import com.pagnchanak.systemtools.ui.components.SectionHeader
import com.pagnchanak.systemtools.ui.components.ToolScaffold

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppControlScreen(onBack: () -> Unit, viewModel: AppControlViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmPreset by remember { mutableStateOf<Preset?>(null) }
    var confirmDisable by remember { mutableStateOf<InstalledApp?>(null) }
    var pickRole by remember { mutableStateOf<AppRole?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    ToolScaffold(
        title = "App Control",
        subtitle = "Enable, disable and default apps",
        onBack = onBack,
        snackbarHostState = snackbar,
    ) { padding ->
        if (state.loading) {
            LoadingState(Modifier.padding(padding))
            return@ToolScaffold
        }
        val labels = state.labels
        val busy = state.busy.isNotEmpty()
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            item { SectionHeader("Phone & messages") }
            itemsIndexed(AppControl.PRESETS, key = { _, p -> "preset-${p.id}" }) { index, preset ->
                GroupedListItem(
                    index = index,
                    count = AppControl.PRESETS.size,
                    headline = { Text(preset.title) },
                    supporting = { Text(preset.description, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailing = {
                        if (preset.id in state.busy) {
                            LoadingIndicator(Modifier.size(36.dp))
                        } else {
                            FilledTonalButton(onClick = { confirmPreset = preset }, enabled = !busy) { Text("Apply") }
                        }
                    },
                )
            }
            state.presetLog?.let { log ->
                item {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        SelectionContainer {
                            Text(log, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }

            item { SectionHeader("Default apps") }
            itemsIndexed(AppControl.ROLES, key = { _, r -> "role-${r.id}" }) { index, role ->
                val holders = state.holders[role.id].orEmpty()
                GroupedListItem(
                    index = index,
                    count = AppControl.ROLES.size,
                    headline = { Text(role.label) },
                    supporting = {
                        Text(
                            holders.joinToString { labels[it] ?: it }.ifEmpty { "None" },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailing = {
                        if (role.id in state.busy) LoadingIndicator(Modifier.size(36.dp)) else Icon(Icons.Filled.ChevronRight, contentDescription = null)
                    },
                    onClick = { if (!busy) pickRole = role },
                )
            }

            item { SectionHeader("Apps") }
            item { SearchField(state.query, viewModel::setQuery, "Search apps") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    items(StateFilter.entries) { filter ->
                        val selected = state.filter == filter
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setFilter(filter) },
                            label = { Text(filter.label) },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Filled.Check, contentDescription = null) }
                            } else {
                                null
                            },
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.showSystem,
                            onClick = { viewModel.setShowSystem(!state.showSystem) },
                            label = { Text("System apps") },
                            leadingIcon = if (state.showSystem) {
                                { Icon(Icons.Filled.Check, contentDescription = null) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            val apps = state.visibleApps
            if (apps.isEmpty()) {
                item { EmptyState(Icons.Filled.SearchOff, "No apps found", "Try another search or filter.") }
            }
            itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                val pkgState = state.states[app.packageName] ?: PackageState.Enabled
                val enabled = pkgState == PackageState.Enabled
                val protected = app.packageName in AppControl.PROTECTED
                GroupedListItem(
                    index = index,
                    count = apps.size,
                    headline = { Text(app.label) },
                    supporting = {
                        Text(
                            "${pkgState.label}${if (app.isSystem) " · system" else ""} · ${app.packageName}",
                            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        )
                    },
                    leading = { AppIcon(app) },
                    trailing = {
                        if (app.packageName in state.busy) {
                            LoadingIndicator(Modifier.size(36.dp))
                        } else {
                            Switch(
                                checked = enabled,
                                enabled = !busy && !(protected && enabled),
                                onCheckedChange = { on ->
                                    when {
                                        on -> viewModel.setEnabled(app, true)
                                        app.isSystem -> confirmDisable = app
                                        else -> viewModel.setEnabled(app, false)
                                    }
                                },
                            )
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    confirmPreset?.let { preset ->
        AlertDialog(
            onDismissRequest = { confirmPreset = null },
            title = { Text(preset.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(preset.description)
                    val steps = buildList {
                        if (preset.enable.isNotEmpty()) add("Enable: ${preset.enable.joinToString()}")
                        preset.roles.forEach { (role, pkg) -> add("${role.substringAfterLast('.')} → $pkg") }
                        if (preset.disable.isNotEmpty()) add("Disable: ${preset.disable.joinToString()}")
                    }
                    Text(steps.joinToString("\n"), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                }
            },
            confirmButton = { TextButton(onClick = { confirmPreset = null; viewModel.apply(preset) }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { confirmPreset = null }) { Text("Cancel") } },
        )
    }

    confirmDisable?.let { app ->
        AlertDialog(
            onDismissRequest = { confirmDisable = null },
            title = { Text("Disable ${app.label}?") },
            text = { Text("${app.packageName} is a system app. Disabling the wrong one can break features until you enable it again here.") },
            confirmButton = { TextButton(onClick = { confirmDisable = null; viewModel.setEnabled(app, false) }) { Text("Disable") } },
            dismissButton = { TextButton(onClick = { confirmDisable = null }) { Text("Cancel") } },
        )
    }

    pickRole?.let { role ->
        RolePicker(
            role = role,
            apps = state.apps,
            current = state.holders[role.id].orEmpty(),
            onPick = { pkg -> pickRole = null; viewModel.setRole(role, pkg) },
            onDismiss = { pickRole = null },
        )
    }
}

@Composable
private fun RolePicker(role: AppRole, apps: List<InstalledApp>, current: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = remember(query, apps) {
        apps.filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Default ${role.label} app") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "The chosen app is restored and enabled first. Android refuses apps that can't fill this role.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SearchField(query, { query = it }, "Search apps")
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { onPick(app.packageName) }.padding(vertical = 8.dp),
                        ) {
                            AppIcon(app, size = 32.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(app.label)
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (app.packageName in current) Icon(Icons.Filled.Check, contentDescription = "Current")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
