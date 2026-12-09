package com.pagnchanak.systemtools.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AppSettingsAlt
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GetApp
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Work
import com.pagnchanak.systemtools.tools.appcontrol.AppControlScreen
import com.pagnchanak.systemtools.tools.hyperpower.HyperPowerScreen
import com.pagnchanak.systemtools.tools.installer.ForceInstallScreen
import com.pagnchanak.systemtools.tools.profiles.ProfileAppsScreen
import com.pagnchanak.systemtools.tools.restartui.RestartUiScreen
import com.pagnchanak.systemtools.tools.restartui.UiTarget
import com.pagnchanak.systemtools.tools.shell.ShellScreen
import com.pagnchanak.systemtools.tools.systemizer.SystemizerScreen

/** Every tool shown on the home screen, in display order. */
object ToolRegistry {
    val tools: List<Tool> = listOf(
        Tool(
            id = "systemizer",
            title = "App Systemizer",
            description = "Turn user apps into system apps and back",
            icon = Icons.Filled.InstallMobile,
            content = { SystemizerScreen(onBack = it) },
        ),
        Tool(
            id = "appcontrol",
            title = "App Control",
            description = "Force enable or disable apps and set default Phone/SMS apps",
            icon = Icons.Filled.AppSettingsAlt,
            content = { AppControlScreen(onBack = it) },
        ),
        Tool(
            id = "forceinstall",
            title = "Force Install APK",
            description = "Install downgrades, test-only and old-target APKs",
            icon = Icons.Filled.GetApp,
            content = { ForceInstallScreen(onBack = it) },
        ),
        Tool(
            id = "profiles",
            title = "Work Profile Apps",
            description = "Add installed apps to your work profile",
            icon = Icons.Filled.Work,
            content = { ProfileAppsScreen(onBack = it) },
        ),
        Tool(
            id = "hyperpower",
            title = "HyperOS Power",
            description = "Battery saver, auto-start and background rules per app",
            icon = Icons.Filled.BatteryChargingFull,
            content = { HyperPowerScreen(onBack = it) },
        ),
        Tool(
            id = "restart_systemui",
            title = "Restart System UI",
            description = "Restart the status bar, notification shade and lock screen",
            icon = Icons.Filled.Dashboard,
            content = { RestartUiScreen(target = UiTarget.SystemUi, onBack = it) },
        ),
        Tool(
            id = "restart_launcher",
            title = "Restart launcher",
            description = "Restart the home screen and Recents (default launcher)",
            icon = Icons.Filled.Home,
            content = { RestartUiScreen(target = UiTarget.Launcher, onBack = it) },
        ),
        Tool(
            id = "shell",
            title = "Root Shell",
            description = "Run commands as root and view the output",
            icon = Icons.Filled.Terminal,
            content = { ShellScreen(onBack = it) },
        ),
    )

    fun find(id: String): Tool? = tools.firstOrNull { it.id == id }
}
