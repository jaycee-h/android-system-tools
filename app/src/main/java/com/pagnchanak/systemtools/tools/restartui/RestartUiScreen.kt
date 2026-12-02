package com.pagnchanak.systemtools.tools.restartui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pagnchanak.systemtools.ui.components.ShapedIcon
import com.pagnchanak.systemtools.ui.components.ToolScaffold

/** One restart action on its own screen. Each target is a separate tool on the home screen. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RestartUiScreen(target: UiTarget, onBack: () -> Unit, viewModel: RestartUiViewModel = viewModel()) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    val (title, description) = when (target) {
        UiTarget.SystemUi -> "Restart System UI" to
            "Restarts the status bar, notification shade and lock screen. Android starts it again within a second or two."
        UiTarget.Launcher -> "Restart launcher" to
            "Restarts the default home app (home screen and Recents), then returns to the home screen."
    }

    ToolScaffold(title = title, onBack = onBack, snackbarHostState = snackbar) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ShapedIcon(
                    if (target == UiTarget.SystemUi) Icons.Filled.Dashboard else Icons.Filled.Home,
                    size = 96.dp,
                )
                Text(
                    description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (busy == target) {
                    LoadingIndicator(Modifier.size(48.dp))
                } else {
                    Button(onClick = { viewModel.restart(target) }, enabled = busy == null) { Text("Restart") }
                }
            }
        }
    }
}
