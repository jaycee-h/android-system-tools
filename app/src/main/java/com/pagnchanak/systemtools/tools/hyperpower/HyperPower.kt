package com.pagnchanak.systemtools.tools.hyperpower

import com.pagnchanak.systemtools.root.CommandResult
import com.pagnchanak.systemtools.root.RootShell
import com.pagnchanak.systemtools.root.shellQuote

/** HyperOS "Battery saver" mode of an app (Settings > Apps > App > Battery saver). */
enum class BatteryMode(val value: String, val label: String, val description: String) {
    NoRestrictions("noRestrict", "No restrictions", "Battery saver doesn't restrict the app's activity"),
    Smart("miuiAuto", "Battery saver (recommended)", "HyperOS decides per app and keeps important processes going"),
    CloseAfter10Min("restrictBg", "Close after 10 minutes", "Close the app after 10 minutes of background activity"),
    RestrictBackground("noBg", "Restrict background apps", "Block the app's background activity");

    companion object {
        fun fromValue(value: String?): BatteryMode? = entries.firstOrNull { it.value == value }
    }
}

/** Everything the tool knows about one app's power rules. */
data class AppPower(
    /** Raw `bgControl` value; null when HyperOS has no row for the app yet. */
    val rawMode: String?,
    val autoStart: Boolean?,
    val runInBackground: Boolean?,
    val runAnyInBackground: Boolean?,
    val idleExempt: Boolean,
) {
    val mode: BatteryMode? get() = BatteryMode.fromValue(rawMode)
}

/**
 * HyperOS power rules. Xiaomi's Security app keeps a per-app "Battery saver"
 * mode in the `userTable` of its PowerKeeper provider and mirrors the
 * "No restrictions" apps into the system setting [NO_RESTRICT_KEY]. Auto-start
 * is the MIUI app-op 10008. Android's own background ops and the doze
 * allowlist are also managed here, since HyperOS checks them too.
 *
 * Writes are always read back: PowerKeeper owns this data and may refuse or
 * revert a change, and the UI must not claim success in that case.
 */
object HyperPower {
    private const val TABLE = "content://com.miui.powerkeeper.configure/userTable"
    private const val NO_RESTRICT_KEY = "MILLET_NO_RESTRICT_APP"
    private const val OP_AUTO_START = "10008"

    private val rowRegex = Regex("""pkgName=([^,]+),.*?bgControl=([^,]+)""")

    /** Whether this ROM has the PowerKeeper provider (HyperOS / MIUI). */
    suspend fun isAvailable(): Boolean =
        RootShell.run("content query --uri $TABLE --projection _id --where \"_id=-1\" 2>&1").let {
            it.isSuccess && !it.output.contains("Error", ignoreCase = true) && !it.output.contains("Unknown", ignoreCase = true)
        }

    /** `package -> bgControl` for [userId]. */
    suspend fun modes(userId: Int): Map<String, String> =
        RootShell.run("content query --uri $TABLE --projection pkgName:bgControl --where \"userId=$userId\"").out
            .mapNotNull { line -> rowRegex.find(line)?.let { it.groupValues[1].trim() to it.groupValues[2].trim() } }
            .toMap()

    /** Full state of one app (a handful of quick shell calls). */
    suspend fun read(pkg: String, userId: Int): AppPower {
        val q = shellQuote(pkg)
        val result = RootShell.run(
            "echo MODE=\$(content query --uri $TABLE --projection bgControl --where \"pkgName='$pkg' AND userId=$userId\" | sed -n 's/.*bgControl=//p' | head -1)",
            "echo AUTO=\$(cmd appops get --user $userId $q $OP_AUTO_START 2>&1 | head -1)",
            "echo RIB=\$(cmd appops get --user $userId $q RUN_IN_BACKGROUND 2>&1 | head -1)",
            "echo RAIB=\$(cmd appops get --user $userId $q RUN_ANY_IN_BACKGROUND 2>&1 | head -1)",
            "echo IDLE=\$(cmd deviceidle whitelist | grep -c ',$pkg,')",
        )
        fun field(name: String) = result.out.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.trim().orEmpty()
        fun allowed(text: String): Boolean? = when {
            text.contains(": allow") || text.contains("; allow") -> true
            text.contains(": ignore") || text.contains(": deny") || text.contains(": errored") ||
                text.contains("; ignore") || text.contains("; deny") -> false
            // "default": the OS default for these ops is allow.
            text.contains("default") -> true
            else -> null
        }
        return AppPower(
            rawMode = field("MODE").ifBlank { null },
            autoStart = allowed(field("AUTO")),
            runInBackground = allowed(field("RIB")),
            runAnyInBackground = allowed(field("RAIB")),
            idleExempt = field("IDLE").toIntOrNull()?.let { it > 0 } ?: false,
        )
    }

    /**
     * Sets the Battery saver mode and keeps [NO_RESTRICT_KEY] in step. The result
     * is only a success if the mode reads back as requested.
     */
    suspend fun setMode(pkg: String, userId: Int, mode: BatteryMode): CommandResult {
        val where = "\"pkgName='$pkg' AND userId=$userId\""
        val now = System.currentTimeMillis()
        val existing = read(pkg, userId).rawMode != null
        // "Close after 10 minutes" is stored with its delay in bgDelayMin.
        val delay = if (mode == BatteryMode.CloseAfter10Min) " --bind bgDelayMin:i:10" else ""
        val write = if (existing) {
            RootShell.run("content update --uri $TABLE --bind bgControl:s:${mode.value} --bind lastConfigured:l:$now$delay --where $where")
        } else {
            RootShell.run("content insert --uri $TABLE --bind userId:i:$userId --bind pkgName:s:$pkg --bind bgControl:s:${mode.value} --bind lastConfigured:l:$now$delay")
        }
        // Only the main user's list is mirrored in the system setting.
        if (userId == 0) updateNoRestrictList(pkg, add = mode == BatteryMode.NoRestrictions)
        val now2 = read(pkg, userId).rawMode
        return if (now2 == mode.value) {
            CommandResult(0, listOf("ok"), emptyList())
        } else {
            CommandResult(1, emptyList(), listOf("PowerKeeper did not accept the change (reads back '${now2 ?: "none"}'). ${write.output}".trim()))
        }
    }

    private suspend fun updateNoRestrictList(pkg: String, add: Boolean) {
        val current = RootShell.run("settings get system $NO_RESTRICT_KEY").out.firstOrNull().orEmpty().trim()
        val items = if (current.isEmpty() || current == "null") emptyList() else current.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val updated = if (add) (items + pkg).distinct() else items.filter { it != pkg }
        if (updated == items) return
        RootShell.run("settings put system $NO_RESTRICT_KEY ${shellQuote(updated.joinToString(", "))}")
    }

    /** MIUI auto-start permission. */
    suspend fun setAutoStart(pkg: String, userId: Int, allow: Boolean): CommandResult =
        RootShell.run("cmd appops set --user $userId ${shellQuote(pkg)} $OP_AUTO_START ${if (allow) "allow" else "ignore"}")

    /** Android background-run ops, both at once (what the "background" toggles mean). */
    suspend fun setBackground(pkg: String, userId: Int, allow: Boolean): CommandResult {
        val value = if (allow) "allow" else "ignore"
        val q = shellQuote(pkg)
        return RootShell.run(
            "cmd appops set --user $userId $q RUN_IN_BACKGROUND $value",
            "cmd appops set --user $userId $q RUN_ANY_IN_BACKGROUND $value",
        )
    }

    /** Doze / battery-optimization allowlist. */
    suspend fun setIdleExempt(pkg: String, exempt: Boolean): CommandResult =
        RootShell.run("cmd deviceidle whitelist ${if (exempt) "+" else "-"}${shellQuote(pkg)}")
}
