package com.pagnchanak.systemtools.tools.shell

import android.graphics.Typeface
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.termux.view.TerminalView

/**
 * Root shell as a real terminal (Termux's emulator on a PTY running `su`),
 * with Termux-style extra keys under it. Pinch to zoom, long-press to select.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShellScreen(onBack: () -> Unit, viewModel: ShellViewModel = viewModel()) {
    val session = viewModel.session

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Root Shell") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = viewModel::paste) { Icon(Icons.Filled.ContentPaste, contentDescription = "Paste") }
                    IconButton(onClick = viewModel::restart) { Icon(Icons.Filled.RestartAlt, contentDescription = "New session") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
        ) {
            AndroidView(
                factory = { context ->
                    TerminalView(context, null).apply {
                        setTerminalViewClient(viewModel.viewClient)
                        setTypeface(Typeface.MONOSPACE)
                        viewModel.applyTextSize(this)
                        isFocusable = true
                        isFocusableInTouchMode = true
                        viewModel.view = this
                        attachSession(viewModel.session)
                        post {
                            requestFocus()
                            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, 0)
                        }
                    }
                },
                update = { view ->
                    viewModel.view = view
                    if (view.currentSession !== viewModel.session) view.attachSession(viewModel.session)
                    view.onScreenUpdated()
                },
                onRelease = { view -> if (viewModel.view === view) viewModel.view = null },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Color.Black),
            )
            if (viewModel.finished) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text("Session ended (exit ${session.exitStatus})", color = MaterialTheme.colorScheme.error)
                    Button(onClick = viewModel::restart) { Text("Restart") }
                }
            }
            ExtraKeys(viewModel)
        }
    }
}

/** Termux-style extra keys. Ctrl and Alt are sticky for the next key. */
@Composable
private fun ExtraKeys(vm: ShellViewModel) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Key("ESC") { vm.key(KeyEvent.KEYCODE_ESCAPE) }
        Key("TAB") { vm.key(KeyEvent.KEYCODE_TAB) }
        Toggle("CTRL", vm.ctrl) { vm.ctrl = !vm.ctrl; vm.view?.requestFocus() }
        Toggle("ALT", vm.alt) { vm.alt = !vm.alt; vm.view?.requestFocus() }
        Key("←") { vm.key(KeyEvent.KEYCODE_DPAD_LEFT) }
        Key("↑") { vm.key(KeyEvent.KEYCODE_DPAD_UP) }
        Key("↓") { vm.key(KeyEvent.KEYCODE_DPAD_DOWN) }
        Key("→") { vm.key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        Key("-") { vm.char('-') }
        Key("/") { vm.char('/') }
        Key("|") { vm.char('|') }
        Key("~") { vm.char('~') }
        Key("HOME") { vm.key(KeyEvent.KEYCODE_MOVE_HOME) }
        Key("END") { vm.key(KeyEvent.KEYCODE_MOVE_END) }
        Key("PGUP") { vm.key(KeyEvent.KEYCODE_PAGE_UP) }
        Key("PGDN") { vm.key(KeyEvent.KEYCODE_PAGE_DOWN) }
    }
}

@Composable
private fun Key(label: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier.height(38.dp),
    ) { Text(label, maxLines = 1) }
}

@Composable
private fun Toggle(label: String, on: Boolean, onClick: () -> Unit) {
    if (on) {
        Button(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(38.dp)) {
            Text(label, maxLines = 1)
        }
    } else {
        OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(38.dp)) {
            Text(label, maxLines = 1)
        }
    }
}
