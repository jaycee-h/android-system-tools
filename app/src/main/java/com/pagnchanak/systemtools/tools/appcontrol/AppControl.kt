package com.pagnchanak.systemtools.tools.appcontrol

import com.pagnchanak.systemtools.root.CommandResult
import com.pagnchanak.systemtools.root.RootShell
import com.pagnchanak.systemtools.root.shellQuote

/** A default-app role (Settings > Default apps). */
data class AppRole(val id: String, val label: String)

/** A one-tap switch between sets of apps (e.g. Xiaomi vs Google phone and messages). */
data class Preset(
    val id: String,
    val title: String,
    val description: String,
    /** Apps made present and enabled (install-existing + enable). */
    val enable: List<String>,
    /** Apps disabled for the user. */
    val disable: List<String>,
    /** role id -> package that should hold it. */
    val roles: Map<String, String>,
)

/**
 * Enables, disables and restores apps for a user, and sets default-app role holders,
 * all through root `pm` / `cmd`. Every change is read back before it is reported as done.
 */
object AppControl {
    const val ROLE_DIALER = "android.app.role.DIALER"
    const val ROLE_SMS = "android.app.role.SMS"

    val ROLES = listOf(
        AppRole(ROLE_DIALER, "Phone"),
        AppRole(ROLE_SMS, "SMS"),
        AppRole("android.app.role.HOME", "Home"),
        AppRole("android.app.role.BROWSER", "Browser"),
        AppRole("android.app.role.ASSISTANT", "Assistant"),
    )

    private const val XIAOMI_CONTACTS = "com.android.contacts"
    private const val XIAOMI_INCALLUI = "com.android.incallui"
    private const val XIAOMI_MMS = "com.android.mms"
    private const val GOOGLE_DIALER = "com.google.android.dialer"
    private const val GOOGLE_MESSAGES = "com.google.android.apps.messaging"

    val PRESETS = listOf(
        Preset(
            id = "xiaomi",
            title = "Use Xiaomi Phone & Messages",
            description = "Restores Xiaomi's Phone (with its in-call screen) and Messages, makes them the default Phone and SMS apps, " +
                "and disables Google Phone and Google Messages.",
            enable = listOf(XIAOMI_CONTACTS, XIAOMI_INCALLUI, XIAOMI_MMS),
            disable = listOf(GOOGLE_DIALER, GOOGLE_MESSAGES),
            roles = mapOf(ROLE_DIALER to XIAOMI_CONTACTS, ROLE_SMS to XIAOMI_MMS),
        ),
        Preset(
            id = "google",
            title = "Use Google Phone & Messages",
            description = "Re-enables Google Phone and Google Messages and makes them the default Phone and SMS apps. " +
                "Xiaomi's apps are left installed.",
            enable = listOf(GOOGLE_DIALER, GOOGLE_MESSAGES),
            disable = emptyList(),
            roles = mapOf(ROLE_DIALER to GOOGLE_DIALER, ROLE_SMS to GOOGLE_MESSAGES),
        ),
    )

    /** Never disabled from here: doing so can leave the phone unusable. */
    val PROTECTED = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.providers.settings",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "me.weishu.kernelsu",
        "com.topjohnwu.magisk",
        "com.pagnchanak.systemtools",
    )

    /** Packages a role holder needs to work: Xiaomi's dialer shows calls with its separate in-call UI. */
    private val COMPANIONS = mapOf(XIAOMI_CONTACTS to listOf(XIAOMI_INCALLUI))

    private val PACKAGE = Regex("""[A-Za-z0-9_.]+""")

    suspend fun holders(roleId: String, userId: Int): List<String> =
        RootShell.run("cmd role get-role-holders --user $userId $roleId").out
            .flatMap { it.split(';', ',', ' ') }
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.matches(PACKAGE) }

    /** Makes the package present for the user (if it was uninstalled for them) and enabled. */
    suspend fun enable(pkg: String, userId: Int): CommandResult {
        val q = shellQuote(pkg)
        val result = RootShell.run(
            "cmd package install-existing --user $userId $q 2>&1",
            "pm enable --user $userId $q 2>&1",
        )
        val state = state(pkg, userId)
        return if (state == PackageState.Enabled) result.copy(code = 0) else result.copy(code = 1, err = result.err + "Still ${state.label.lowercase()}")
    }

    suspend fun disable(pkg: String, userId: Int): CommandResult {
        if (pkg in PROTECTED) return CommandResult(1, emptyList(), listOf("$pkg is protected: disabling it can make the phone unusable"))
        val result = RootShell.run("pm disable-user --user $userId ${shellQuote(pkg)} 2>&1")
        val state = state(pkg, userId)
        return if (state != PackageState.Enabled) result.copy(code = 0) else result.copy(code = 1, err = result.err + "Still enabled")
    }

    /** Sets [pkg] as the role holder, enabling it (and anything it needs) first. */
    suspend fun setRole(roleId: String, pkg: String, userId: Int): CommandResult {
        val log = mutableListOf<String>()
        (COMPANIONS[pkg].orEmpty() + pkg).forEach { p ->
            val r = enable(p, userId)
            if (!r.isSuccess) log += "enable $p: ${r.output}"
        }
        val add = RootShell.run("cmd role add-role-holder --user $userId $roleId ${shellQuote(pkg)} 0 2>&1")
        log += add.output.ifBlank { "" }
        val now = holders(roleId, userId)
        return if (pkg in now) {
            CommandResult(0, listOf("$roleId: ${now.joinToString()}"), emptyList())
        } else {
            CommandResult(1, emptyList(), log.filter { it.isNotBlank() } + "Role is held by: ${now.joinToString().ifEmpty { "nobody" }}")
        }
    }

    /** Runs a preset; the log lists each step and the final role holders. */
    suspend fun apply(preset: Preset, userId: Int): CommandResult {
        val log = mutableListOf<String>()
        var ok = true
        preset.enable.forEach { pkg ->
            val r = enable(pkg, userId)
            log += "enable $pkg: ${if (r.isSuccess) "ok" else "FAILED ${r.output}"}"
            ok = ok && r.isSuccess
        }
        preset.roles.forEach { (role, pkg) ->
            val r = setRole(role, pkg, userId)
            log += "${role.substringAfterLast('.')} -> $pkg: ${if (r.isSuccess) "ok" else "FAILED ${r.output}"}"
            ok = ok && r.isSuccess
        }
        preset.disable.forEach { pkg ->
            if (state(pkg, userId) == PackageState.NotInstalled) {
                log += "disable $pkg: not installed, skipped"
            } else {
                val r = disable(pkg, userId)
                log += "disable $pkg: ${if (r.isSuccess) "ok" else "FAILED ${r.output}"}"
                ok = ok && r.isSuccess
            }
        }
        return CommandResult(if (ok) 0 else 1, log, emptyList())
    }

    enum class PackageState(val label: String) { Enabled("Enabled"), Disabled("Disabled"), NotInstalled("Not installed") }

    suspend fun state(pkg: String, userId: Int): PackageState {
        val q = shellQuote(pkg)
        val r = RootShell.run(
            "pm list packages --user $userId $q | grep -qx \"package:$pkg\" && echo I || echo N",
            "pm list packages -d --user $userId $q | grep -qx \"package:$pkg\" && echo D || echo E",
        ).out
        return when {
            r.getOrNull(0) != "I" -> PackageState.NotInstalled
            r.getOrNull(1) == "D" -> PackageState.Disabled
            else -> PackageState.Enabled
        }
    }
}
