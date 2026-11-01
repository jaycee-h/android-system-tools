package com.pagnchanak.systemtools.tools.hyperpower

import android.app.Application
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pagnchanak.systemtools.apps.AppRepository
import com.pagnchanak.systemtools.apps.InstalledApp
import com.pagnchanak.systemtools.root.CommandResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PowerFilter(val label: String) {
    All("All"),
    Unrestricted("No restrictions"),
    Smart("Battery saver"),
    Restricted("Restricted"),
}

data class HyperPowerState(
    val loading: Boolean = true,
    /** False on ROMs without Xiaomi's PowerKeeper (nothing to manage). */
    val supported: Boolean = true,
    val apps: List<InstalledApp> = emptyList(),
    /** `package -> bgControl` for the current user. */
    val modes: Map<String, String> = emptyMap(),
    val filter: PowerFilter = PowerFilter.All,
    val showSystem: Boolean = false,
    val query: String = "",
    /** App whose details dialog is open, with its freshly read state. */
    val selected: InstalledApp? = null,
    val selectedPower: AppPower? = null,
    val busy: Boolean = false,
) {
    val visibleApps: List<InstalledApp>
        get() = apps.filter { app ->
            val mode = BatteryMode.fromValue(modes[app.packageName])
            (showSystem || !app.isSystem) &&
                when (filter) {
                    PowerFilter.All -> true
                    PowerFilter.Unrestricted -> mode == BatteryMode.NoRestrictions
                    PowerFilter.Smart -> mode == BatteryMode.Smart
                    PowerFilter.Restricted -> mode == BatteryMode.CloseAfter10Min || mode == BatteryMode.RestrictBackground
                } &&
                (query.isBlank() || app.label.contains(query, true) || app.packageName.contains(query, true))
        }
}

class HyperPowerViewModel(application: Application) : AndroidViewModel(application) {
    private val userId = Process.myUserHandle().hashCode()

    private val _state = MutableStateFlow(HyperPowerState())
    val state: StateFlow<HyperPowerState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val supported = HyperPower.isAvailable()
            val apps = AppRepository.load(getApplication()).filter { it.installedForMe }
            val modes = if (supported) HyperPower.modes(userId) else emptyMap()
            _state.update { it.copy(loading = false, supported = supported, apps = apps, modes = modes) }
        }
    }

    fun setFilter(filter: PowerFilter) = _state.update { it.copy(filter = filter) }
    fun setShowSystem(show: Boolean) = _state.update { it.copy(showSystem = show) }
    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun open(app: InstalledApp) {
        _state.update { it.copy(selected = app, selectedPower = null) }
        viewModelScope.launch {
            val power = HyperPower.read(app.packageName, userId)
            _state.update { if (it.selected?.packageName == app.packageName) it.copy(selectedPower = power) else it }
        }
    }

    fun close() = _state.update { it.copy(selected = null, selectedPower = null) }

    fun setMode(app: InstalledApp, mode: BatteryMode) =
        change(app, "${app.label}: ${mode.label}") { HyperPower.setMode(app.packageName, userId, mode) }

    fun setAutoStart(app: InstalledApp, allow: Boolean) =
        change(app, "${app.label}: auto-start ${if (allow) "allowed" else "blocked"}") { HyperPower.setAutoStart(app.packageName, userId, allow) }

    fun setBackground(app: InstalledApp, allow: Boolean) =
        change(app, "${app.label}: background ${if (allow) "allowed" else "blocked"}") { HyperPower.setBackground(app.packageName, userId, allow) }

    fun setIdleExempt(app: InstalledApp, exempt: Boolean) =
        change(app, "${app.label}: ${if (exempt) "exempt from" else "subject to"} battery optimization") { HyperPower.setIdleExempt(app.packageName, exempt) }

    private fun change(app: InstalledApp, success: String, action: suspend () -> CommandResult) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = action()
            val power = HyperPower.read(app.packageName, userId)
            val modes = HyperPower.modes(userId)
            _state.update {
                it.copy(
                    busy = false,
                    modes = modes,
                    selectedPower = if (it.selected?.packageName == app.packageName) power else it.selectedPower,
                )
            }
            _messages.send(if (result.isSuccess) success else "Failed: ${result.output.ifBlank { "exit ${result.code}" }}")
        }
    }
}
