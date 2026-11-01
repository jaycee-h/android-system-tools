package com.pagnchanak.systemtools.tools.hyperpower

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pagnchanak.systemtools.apps.AppIcon
import com.pagnchanak.systemtools.apps.InstalledApp
import com.pagnchanak.systemtools.ui.components.EmptyState
import com.pagnchanak.systemtools.ui.components.GroupGap
import com.pagnchanak.systemtools.ui.components.GroupedListItem
import com.pagnchanak.systemtools.ui.components.LoadingState
import com.pagnchanak.systemtools.ui.components.SearchField
import com.pagnchanak.systemtools.ui.components.ToolScaffold

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HyperPowerScreen(onBack: () -> Unit, viewModel: HyperPowerViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    ToolScaffold(
        title = "HyperOS Power",
        subtitle = "Battery saver, auto-start and background rules",
        onBack = onBack,
        snackbarHostState = snackbar,
        actions = {
            IconButton(onClick = viewModel::refresh) { Icon(Icons.Filled.Refresh, contentDescription = "Reload") }
        },
    ) { padding ->
        if (state.loading) {
            LoadingState(Modifier.padding(padding))
            return@ToolScaffold
        }
        if (!state.supported) {
            Column(Modifier.padding(padding)) {
                EmptyState(
                    Icons.Filled.BatteryAlert,
                    "HyperOS power manager not found",
                    "This tool needs Xiaomi's Security app (com.miui.powerkeeper). It does not work on other ROMs.",
                )
            }
            return@ToolScaffold
        }
        val apps = state.visibleApps
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            item { SearchField(state.query, viewModel::setQuery, "Search apps") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    items(PowerFilter.entries) { filter ->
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
            if (apps.isEmpty()) {
                item { EmptyState(Icons.Filled.SearchOff, "No apps found", "Try another search or filter.") }
            }
            itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                val mode = BatteryMode.fromValue(state.modes[app.packageName])
                GroupedListItem(
                    index = index,
                    count = apps.size,
                    headline = { Text(app.label) },
                    supporting = {
                        Text(
                            "${mode?.label ?: "Default"} · ${app.packageName}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leading = { AppIcon(app) },
                    onClick = { viewModel.open(app) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    state.selected?.let { app ->
        AppPowerDialog(
            app = app,
            power = state.selectedPower,
            busy = state.busy,
            onMode = { viewModel.setMode(app, it) },
            onAutoStart = { viewModel.setAutoStart(app, it) },
            onBackground = { viewModel.setBackground(app, it) },
            onIdleExempt = { viewModel.setIdleExempt(app, it) },
            onDismiss = viewModel::close,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppPowerDialog(
    app: InstalledApp,
    power: AppPower?,
    busy: Boolean,
    onMode: (BatteryMode) -> Unit,
    onAutoStart: (Boolean) -> Unit,
    onBackground: (Boolean) -> Unit,
    onIdleExempt: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(app.label) },
        text = {
            if (power == null) {
                LoadingIndicator(Modifier.size(48.dp))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Battery saver", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    BatteryMode.entries.forEach { mode ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().selectable(
                                selected = power.mode == mode,
                                enabled = !busy,
                                role = Role.RadioButton,
                                onClick = { onMode(mode) },
                            ),
                        ) {
                            RadioButton(selected = power.mode == mode, onClick = null, enabled = !busy)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                                Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (power.mode == null) {
                        Text(
                            "HyperOS has no explicit rule for this app yet (default behaviour).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    PowerSwitch("Auto-start", "Let the app start itself at boot and in the background", power.autoStart, busy, onAutoStart)
                    PowerSwitch("Run in background", "Android background-run permissions", power.runInBackground == true && power.runAnyInBackground == true, busy, onBackground)
                    PowerSwitch("Exempt from battery optimization", "Doze allowlist", power.idleExempt, busy, onIdleExempt)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun PowerSwitch(title: String, description: String, checked: Boolean?, busy: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked == true, onCheckedChange = { if (!busy) onChange(it) }, enabled = checked != null && !busy)
    }
}
