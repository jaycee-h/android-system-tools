package com.pagnchanak.systemtools.tools.restartui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pagnchanak.systemtools.ui.components.GroupGap
import com.pagnchanak.systemtools.ui.components.GroupedListItem
import com.pagnchanak.systemtools.ui.components.ShapedIcon
import com.pagnchanak.systemtools.ui.components.ToolScaffold

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RestartUiScreen(onBack: () -> Unit, viewModel: RestartUiViewModel = viewModel()) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    ToolScaffold(
        title = "Restart UI",
        subtitle = "Restart system parts without a reboot",
        onBack = onBack,
        snackbarHostState = snackbar,
    ) { padding ->
        val rows = listOf(
            Triple(UiTarget.SystemUi, "Restart System UI", "Status bar, notification shade and lock screen"),
            Triple(UiTarget.Launcher, "Restart launcher", "Home screen and Recents (the default home app)"),
        )
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            rows.forEachIndexed { index, (target, title, description) ->
                item(key = target.name) {
                    GroupedListItem(
                        index = index,
                        count = rows.size,
                        headline = { Text(title) },
                        supporting = { Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        leading = {
                            ShapedIcon(if (target == UiTarget.SystemUi) Icons.Filled.Dashboard else Icons.Filled.Home)
                        },
                        trailing = {
                            if (busy == target) {
                                LoadingIndicator(Modifier.size(36.dp))
                            } else {
                                FilledTonalButton(onClick = { viewModel.restart(target) }, enabled = busy == null) {
                                    Text("Restart")
                                }
                            }
                        },
                        onClick = { if (busy == null) viewModel.restart(target) },
                    )
                }
            }
        }
    }
}
