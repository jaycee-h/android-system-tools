package com.pagnchanak.systemtools.tools.installer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.pagnchanak.systemtools.ui.components.GroupGap
import com.pagnchanak.systemtools.ui.components.GroupedListItem
import com.pagnchanak.systemtools.ui.components.SectionHeader
import com.pagnchanak.systemtools.ui.components.ShapedIcon
import com.pagnchanak.systemtools.ui.components.ToolScaffold

private val APK_TYPES = arrayOf("application/vnd.android.package-archive", "application/octet-stream")

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ForceInstallScreen(onBack: () -> Unit, viewModel: ForceInstallViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { viewModel.pick(it) }
    var confirm by remember { mutableStateOf<Boolean?>(null) } // keepData for the pending fallback

    ToolScaffold(
        title = "Force Install APK",
        subtitle = "Downgrades, test-only and old-target APKs",
        onBack = onBack,
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            item {
                OutlinedButton(onClick = { picker.launch(APK_TYPES) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(if (state.analysis == null) "Choose APK" else "Choose another APK")
                }
                Text(
                    "For a split app, select the base APK and all its split APKs together.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
            }
            if (state.loading) {
                item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(48.dp)) } }
            }
            state.error?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }

            val analysis = state.analysis ?: return@LazyColumn
            val apk = analysis.apk
            val installed = analysis.installed
            val rows = buildList {
                add("Package" to apk.packageName)
                add("New version" to "${apk.versionName ?: "?"} (${apk.versionCode})")
                add("Installed" to (installed?.let { "${it.versionName ?: "?"} (${it.versionCode})${if (it.isSystem) " · system app" else ""}" } ?: "Not installed"))
                add(
                    "Change" to when {
                        installed == null -> "New install"
                        apk.versionCode > installed.versionCode -> "Upgrade"
                        apk.versionCode == installed.versionCode -> "Same version (reinstall)"
                        else -> "Downgrade"
                    },
                )
                if (installed != null) {
                    add(
                        "Signature" to when (analysis.signature) {
                            SignatureMatch.Same -> "Matches the installed app"
                            SignatureMatch.Different -> "Different from the installed app"
                            SignatureMatch.Unknown -> "Could not compare"
                        },
                    )
                }
                if (apk.files.size > 1) add("Files" to "${apk.files.size} APKs (base + splits)")
            }
            item {
                GroupedListItem(
                    index = 0,
                    count = rows.size + 1,
                    headline = { Text(apk.label, style = MaterialTheme.typography.titleMedium) },
                    leading = {
                        apk.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) }
                            ?: ShapedIcon(Icons.Filled.Android, size = 40.dp)
                    },
                )
            }
            rows.forEachIndexed { i, (label, value) ->
                item {
                    GroupedListItem(
                        index = i + 1,
                        count = rows.size + 1,
                        headline = { Text(label) },
                        supporting = { Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    )
                }
            }

            item { SectionHeader("Options") }
            val o = state.options
            val switches = listOf(
                Triple("Allow downgrade", "pm install -d", o.allowDowngrade) to { v: Boolean -> o.copy(allowDowngrade = v) },
                Triple("Allow test-only APKs", "pm install -t", o.allowTestOnly) to { v: Boolean -> o.copy(allowTestOnly = v) },
                Triple("Grant all runtime permissions", "pm install -g", o.grantPermissions) to { v: Boolean -> o.copy(grantPermissions = v) },
                Triple("Allow old target SDK", "Bypass Android 14+'s block on very old apps", o.bypassLowTargetSdk) to { v: Boolean -> o.copy(bypassLowTargetSdk = v) },
            )
            switches.forEachIndexed { i, (info, update) ->
                val (title, desc, checked) = info
                item {
                    GroupedListItem(
                        index = i,
                        count = switches.size,
                        headline = { Text(title) },
                        supporting = { Text(desc, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailing = { Switch(checked = checked, onCheckedChange = { viewModel.setOptions(update(it)) }, enabled = !state.busy) },
                        onClick = { if (!state.busy) viewModel.setOptions(update(!checked)) },
                    )
                }
            }

            item {
                Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                    if (state.busy) {
                        LoadingIndicator(Modifier.size(48.dp))
                    } else {
                        Button(onClick = viewModel::install, modifier = Modifier.fillMaxWidth()) { Text("Install") }
                    }
                }
            }

            state.outcome?.let { outcome ->
                item {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (outcome.success) "Installed" else "Install failed",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (outcome.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            SelectionContainer {
                                Text(
                                    outcome.output,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                        val isSystem = installed?.isSystem == true
                        if ("CONFLICTING_PROVIDER" in outcome.output) {
                            Text(
                                "Another installed app already declares the same content provider, so Android allows only one of the two. " +
                                    "This usually means the APK is meant to replace that app (for example POCO Launcher replaces the HyperOS launcher). " +
                                    "No install option can get around it; the other app would have to be removed first.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when {
                            outcome.success || outcome.failure == InstallFailure.Other -> Unit
                            isSystem -> Text(
                                "This is a system app. Android won't install a version older than the one in the system image, " +
                                    "and uninstalling it here would only remove its updates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            outcome.failure == InstallFailure.Downgrade ->
                                OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Reinstall, keeping data") }
                            outcome.failure == InstallFailure.Signature ->
                                OutlinedButton(onClick = { confirm = false }, modifier = Modifier.fillMaxWidth()) { Text("Uninstall, then install (deletes data)") }
                        }
                    }
                }
            }
        }
    }

    confirm?.let { keepData ->
        val label = state.analysis?.apk?.label ?: "the app"
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (keepData) "Reinstall $label, keeping data?" else "Uninstall $label first?") },
            text = {
                Text(
                    if (keepData) {
                        "Android refused the downgrade. This uninstalls the app but keeps its data, then installs this version. " +
                            "An older version may not understand newer data and could crash; clearing its data fixes that. " +
                            "The installed APKs are backed up first and put back if the install fails."
                    } else {
                        "The APK is signed with a different key, so Android won't update over the installed app. " +
                            "This uninstalls it, which DELETES its data, then installs this APK. " +
                            "The installed APKs are backed up first and put back if the install fails (the data can't be restored)."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { confirm = null; viewModel.reinstall(keepData) }) { Text(if (keepData) "Reinstall" else "Uninstall and install") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}
