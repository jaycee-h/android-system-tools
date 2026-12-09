package com.pagnchanak.systemtools.tools.appcontrol

import android.app.Application
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pagnchanak.systemtools.apps.AppRepository
import com.pagnchanak.systemtools.apps.InstalledApp
import com.pagnchanak.systemtools.tools.appcontrol.AppControl.PackageState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StateFilter(val label: String) { All("All"), Disabled("Disabled"), NotInstalled("Not installed") }

data class AppControlState(
    val loading: Boolean = true,
    val apps: List<InstalledApp> = emptyList(),
    val states: Map<String, PackageState> = emptyMap(),
    /** role id -> holder packages. */
    val holders: Map<String, List<String>> = emptyMap(),
    val filter: StateFilter = StateFilter.All,
    val showSystem: Boolean = true,
    val query: String = "",
    /** Packages, role ids or preset ids with an action in flight. */
    val busy: Set<String> = emptySet(),
    /** Result log of the last preset run. */
    val presetLog: String? = null,
) {
    val labels: Map<String, String> get() = apps.associate { it.packageName to it.label }

    val visibleApps: List<InstalledApp>
        get() = apps.filter { app ->
            val state = states[app.packageName]
            (showSystem || !app.isSystem) &&
                when (filter) {
                    StateFilter.All -> true
                    StateFilter.Disabled -> state == PackageState.Disabled
                    StateFilter.NotInstalled -> state == PackageState.NotInstalled
                } &&
                (query.isBlank() || app.label.contains(query, true) || app.packageName.contains(query, true))
        }
}

class AppControlViewModel(application: Application) : AndroidViewModel(application) {
    private val userId = Process.myUserHandle().hashCode()

    private val _state = MutableStateFlow(AppControlState())
    val state: StateFlow<AppControlState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val apps = AppRepository.load(getApplication())
            val states = apps.associate { it.packageName to it.localState() }
            _state.update { it.copy(loading = false, apps = apps, states = states, holders = loadHolders()) }
        }
    }

    private fun InstalledApp.localState(): PackageState = when {
        !installedForMe -> PackageState.NotInstalled
        !info.enabled -> PackageState.Disabled
        else -> PackageState.Enabled
    }

    private suspend fun loadHolders(): Map<String, List<String>> =
        AppControl.ROLES.associate { it.id to AppControl.holders(it.id, userId) }

    fun setFilter(filter: StateFilter) = _state.update { it.copy(filter = filter) }
    fun setShowSystem(show: Boolean) = _state.update { it.copy(showSystem = show) }
    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setEnabled(app: InstalledApp, enabled: Boolean) = act(app.packageName) {
        val result = if (enabled) AppControl.enable(app.packageName, userId) else AppControl.disable(app.packageName, userId)
        if (result.isSuccess) "${app.label} ${if (enabled) "enabled" else "disabled"}" else "Failed: ${result.output}"
    }

    fun setRole(role: AppRole, pkg: String) = act(role.id) {
        val result = AppControl.setRole(role.id, pkg, userId)
        val label = _state.value.labels[pkg] ?: pkg
        if (result.isSuccess) "$label is now the default ${role.label} app" else "Failed: ${result.output}"
    }

    fun apply(preset: Preset) = act(preset.id) {
        val result = AppControl.apply(preset, userId)
        _state.update { it.copy(presetLog = result.output) }
        if (result.isSuccess) "${preset.title}: done" else "${preset.title}: some steps failed (see the log)"
    }

    private fun act(key: String, action: suspend () -> String) {
        if (_state.value.busy.isNotEmpty()) return
        _state.update { it.copy(busy = it.busy + key) }
        viewModelScope.launch {
            val message = action()
            // Re-read states and role holders: one action can change several packages.
            val apps = AppRepository.load(getApplication())
            val states = apps.associate { it.packageName to it.localState() }
            _state.update { it.copy(busy = it.busy - key, apps = apps, states = states, holders = loadHolders()) }
            _messages.send(message)
        }
    }
}
