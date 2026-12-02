package com.pagnchanak.systemtools.tools.restartui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class UiTarget { SystemUi, Launcher }

class RestartUiViewModel : ViewModel() {
    private val _busy = MutableStateFlow<UiTarget?>(null)
    val busy: StateFlow<UiTarget?> = _busy.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun restart(target: UiTarget) {
        if (_busy.value != null) return
        _busy.update { target }
        viewModelScope.launch {
            val result = when (target) {
                UiTarget.SystemUi -> RestartUi.restartSystemUi()
                UiTarget.Launcher -> RestartUi.restartLauncher()
            }
            _busy.update { null }
            _messages.send(
                when {
                    !result.isSuccess -> "Failed: ${result.output.ifBlank { "exit ${result.code}" }}"
                    target == UiTarget.SystemUi -> "System UI restarted"
                    else -> "Launcher restarted (${result.out.firstOrNull() ?: "home"})"
                },
            )
        }
    }
}
