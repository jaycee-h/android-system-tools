package com.pagnchanak.systemtools.tools.restartui

import com.pagnchanak.systemtools.root.CommandResult
import com.pagnchanak.systemtools.root.RootShell
import com.pagnchanak.systemtools.root.shellQuote

/**
 * Restarts the system UI pieces without a reboot. Both are persistent system
 * processes, so Android starts them again as soon as they are killed.
 */
object RestartUi {
    const val SYSTEM_UI = "com.android.systemui"

    /** Used when the default home app can't be worked out (HyperOS launcher). */
    private const val FALLBACK_LAUNCHER = "com.miui.home"

    /** Kills SystemUI (status bar, notification shade, lock screen); Android brings it back. */
    suspend fun restartSystemUi(): CommandResult = kill(SYSTEM_UI)

    /** Kills the current home app, then asks for the home screen so a launcher is running again. */
    suspend fun restartLauncher(): CommandResult {
        val pkg = homePackage()
        val result = kill(pkg)
        RootShell.run("am start -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null 2>&1")
        return if (result.isSuccess) {
            result.copy(out = listOf(pkg))
        } else {
            result
        }
    }

    /** Package of the default home app, e.g. com.miui.home. */
    suspend fun homePackage(): String {
        val line = RootShell.run(
            "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME",
        ).out.lastOrNull { it.contains('/') }?.trim().orEmpty()
        val pkg = line.substringBefore('/')
        // "android" is the chooser, which means no default home app is set.
        return if (pkg.isBlank() || pkg == "android" || !pkg.matches(PACKAGE)) FALLBACK_LAUNCHER else pkg
    }

    private val PACKAGE = Regex("""[A-Za-z0-9_.]+""")

    private suspend fun kill(pkg: String): CommandResult {
        val q = shellQuote(pkg)
        // force-stop works for persistent apps too; the others are fallbacks for odd ROMs.
        return RootShell.run("am force-stop $q || pkill -f $q || killall $q")
    }
}
