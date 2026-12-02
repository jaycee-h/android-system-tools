package com.pagnchanak.systemtools.tools.installer

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ForceInstallState(
    val loading: Boolean = false,
    val analysis: Analysis? = null,
    /** Set when the picked files are not a readable APK. */
    val error: String? = null,
    val options: InstallOptions = InstallOptions(),
    val busy: Boolean = false,
    val outcome: InstallOutcome? = null,
)

class ForceInstallViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(ForceInstallState())
    val state: StateFlow<ForceInstallState> = _state.asStateFlow()

    fun pick(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.update { ForceInstallState(loading = true, options = it.options) }
        viewModelScope.launch {
            val result = runCatching {
                val files = ForceInstall.copyIn(getApplication(), uris)
                ForceInstall.analyze(getApplication(), files)
            }
            val analysis = result.getOrNull()
            _state.update {
                it.copy(
                    loading = false,
                    analysis = analysis,
                    error = when {
                        result.isFailure -> "Could not read the file: ${result.exceptionOrNull()?.message}"
                        analysis == null -> "That is not an APK Android can read. Pick a .apk file (for split apps, the base APK and its splits)."
                        else -> null
                    },
                )
            }
        }
    }

    fun setOptions(options: InstallOptions) = _state.update { it.copy(options = options) }

    fun install() = run { a, o -> ForceInstall.install(a.apk.files, o) }

    /** Fallback when Android refuses: uninstall first (keeping data or not), with automatic backup/restore. */
    fun reinstall(keepData: Boolean) = run { a, o -> ForceInstall.reinstall(a.apk.packageName, a.apk.files, o, keepData) }

    private fun run(action: suspend (Analysis, InstallOptions) -> InstallOutcome) {
        val current = _state.value
        val analysis = current.analysis ?: return
        if (current.busy) return
        _state.update { it.copy(busy = true, outcome = null) }
        viewModelScope.launch {
            val outcome = action(analysis, current.options)
            // Re-read the installed version so the screen shows the result.
            val refreshed = ForceInstall.analyze(getApplication(), analysis.apk.files) ?: analysis
            _state.update { it.copy(busy = false, outcome = outcome, analysis = refreshed) }
        }
    }
}
