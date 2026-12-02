package com.pagnchanak.systemtools.tools.installer

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.pagnchanak.systemtools.root.RootShell
import com.pagnchanak.systemtools.root.shellQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** What the picked APK(s) contain. [files] are local copies; the first one is the base APK. */
data class ApkInfo(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val icon: ImageBitmap?,
    val files: List<File>,
)

data class InstalledInfo(val versionName: String?, val versionCode: Long, val isSystem: Boolean)

enum class SignatureMatch { Same, Different, Unknown }

data class Analysis(val apk: ApkInfo, val installed: InstalledInfo?, val signature: SignatureMatch) {
    val isDowngrade: Boolean get() = installed != null && apk.versionCode < installed.versionCode
}

data class InstallOptions(
    val allowDowngrade: Boolean = true,
    val allowTestOnly: Boolean = true,
    val grantPermissions: Boolean = false,
    val bypassLowTargetSdk: Boolean = true,
)

enum class InstallFailure { Downgrade, Signature, Other }

data class InstallOutcome(val success: Boolean, val failure: InstallFailure?, val output: String)

/**
 * Installs APKs with root through `pm install`, with the flags the normal installer won't use
 * (downgrade, test-only, low target SDK). When Android still refuses, [reinstall] uninstalls
 * first (keeping data, or not) after backing up the installed APKs, and restores that backup if
 * the new install fails.
 */
object ForceInstall {
    private const val STAGE = "/data/local/tmp/systools-install"
    private const val BACKUP = "/data/local/tmp/systools-backup"

    /** Copies the picked documents into the app cache, base APK first. */
    suspend fun copyIn(context: Context, uris: List<Uri>): List<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "force-install").apply { deleteRecursively(); mkdirs() }
        val files = uris.mapIndexed { index, uri ->
            val name = displayName(context, uri)?.replace(Regex("[^A-Za-z0-9._-]"), "_") ?: "file$index.apk"
            val target = File(dir, "%02d_%s".format(index, name.ifBlank { "file$index.apk" }))
            context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
                ?: error("Can't read $uri")
            target
        }
        // Base APK first: a file named like "base", otherwise the largest one.
        val base = files.firstOrNull { it.name.contains("base", ignoreCase = true) } ?: files.maxByOrNull { it.length() }
        listOfNotNull(base) + files.filter { it != base }
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    /** Reads package, version and signature of the base APK and compares them with the installed app. */
    suspend fun analyze(context: Context, files: List<File>): Analysis? = withContext(Dispatchers.IO) {
        val base = files.firstOrNull() ?: return@withContext null
        val pm = context.packageManager
        val archive = pm.archiveInfo(base.path) ?: return@withContext null
        val appInfo = archive.applicationInfo?.apply {
            sourceDir = base.path
            publicSourceDir = base.path
        }
        val apk = ApkInfo(
            packageName = archive.packageName,
            label = appInfo?.loadLabel(pm)?.toString() ?: archive.packageName,
            versionName = archive.versionName,
            versionCode = archive.longVersionCode,
            icon = runCatching { appInfo?.loadIcon(pm)?.toBitmap(128, 128)?.asImageBitmap() }.getOrNull(),
            files = files,
        )
        val installedPkg = runCatching { pm.installedInfo(archive.packageName) }.getOrNull()
        val installed = installedPkg?.let {
            InstalledInfo(
                versionName = it.versionName,
                versionCode = it.longVersionCode,
                isSystem = (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0,
            )
        }
        val signature = when {
            installedPkg == null -> SignatureMatch.Unknown
            else -> {
                val a = signerDigests(archive)
                val b = signerDigests(installedPkg)
                when {
                    a.isEmpty() || b.isEmpty() -> SignatureMatch.Unknown
                    a == b -> SignatureMatch.Same
                    else -> SignatureMatch.Different
                }
            }
        }
        Analysis(apk, installed, signature)
    }

    @Suppress("DEPRECATION") // flags overloads are API 33+, minSdk is 29
    private fun PackageManager.archiveInfo(path: String): PackageInfo? =
        getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)

    @Suppress("DEPRECATION")
    private fun PackageManager.installedInfo(pkg: String): PackageInfo =
        getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)

    private fun signerDigests(info: PackageInfo): Set<String> {
        val signers = info.signingInfo?.apkContentsSigners ?: return emptySet()
        val sha = MessageDigest.getInstance("SHA-256")
        return signers.map { sig -> sha.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    /** `pm install -r` with the chosen flags. */
    suspend fun install(files: List<File>, options: InstallOptions): InstallOutcome {
        val staged = stage(files) ?: return InstallOutcome(false, InstallFailure.Other, "Could not copy the APK(s) to $STAGE")
        val result = RootShell.run("pm install -r ${flags(options)} ${staged.joinToString(" ") { shellQuote(it) }} 2>&1")
        RootShell.run("rm -rf $STAGE")
        return outcome(result.output)
    }

    /**
     * Uninstalls the current app (keeping its data when [keepData]) and installs [files].
     * The installed APKs are backed up first and put back if the new install fails.
     */
    suspend fun reinstall(packageName: String, files: List<File>, options: InstallOptions, keepData: Boolean): InstallOutcome {
        val pkg = shellQuote(packageName)
        val backupDir = "$BACKUP/$packageName"
        val current = RootShell.run("pm path $pkg").out.filter { it.startsWith("package:") }.map { it.removePrefix("package:").trim() }
        if (current.isEmpty()) return InstallOutcome(false, InstallFailure.Other, "Could not find the installed APKs of $packageName")
        val backup = RootShell.run(
            "rm -rf ${shellQuote(backupDir)} && mkdir -p ${shellQuote(backupDir)} && " +
                current.joinToString(" && ") { "cp ${shellQuote(it)} ${shellQuote(backupDir)}/" },
        )
        if (!backup.isSuccess) return InstallOutcome(false, InstallFailure.Other, "Backup of the installed APKs failed, nothing was changed.\n${backup.output}")

        val uninstall = RootShell.run("pm uninstall ${if (keepData) "-k " else ""}$pkg 2>&1")
        if (!uninstall.output.contains("Success")) {
            RootShell.run("rm -rf ${shellQuote(backupDir)}")
            return InstallOutcome(false, InstallFailure.Other, "Uninstall failed, nothing was changed.\n${uninstall.output}")
        }
        val result = install(files, options)
        if (result.success) {
            RootShell.run("rm -rf ${shellQuote(backupDir)}")
            return result.copy(output = "Uninstalled ${if (keepData) "(data kept)" else "(data deleted)"}, then installed.\n${result.output}")
        }
        // Put the previous version back from the backup.
        val restore = RootShell.run(
            "pm install -r -d -t $(ls ${shellQuote(backupDir)}/*.apk | tr '\\n' ' ') 2>&1",
        )
        val restored = restore.output.contains("Success")
        if (restored) RootShell.run("rm -rf ${shellQuote(backupDir)}")
        return InstallOutcome(
            success = false,
            failure = result.failure,
            output = "The new version did not install:\n${result.output}\n\n" +
                if (restored) "The previous version was restored." else "Restoring the previous version failed; its APKs are kept in $backupDir.\n${restore.output}",
        )
    }

    private suspend fun stage(files: List<File>): List<String>? {
        val targets = files.map { "$STAGE/${it.name}" }
        val copy = RootShell.run(
            "rm -rf $STAGE && mkdir -p $STAGE && " +
                files.zip(targets).joinToString(" && ") { (f, t) -> "cp ${shellQuote(f.path)} ${shellQuote(t)}" } +
                " && chmod 644 $STAGE/*",
        )
        return if (copy.isSuccess) targets else null
    }

    private fun flags(o: InstallOptions): String = buildList {
        if (o.allowDowngrade) add("-d")
        if (o.allowTestOnly) add("-t")
        if (o.grantPermissions) add("-g")
        if (o.bypassLowTargetSdk && Build.VERSION.SDK_INT >= 34) add("--bypass-low-target-sdk-block")
    }.joinToString(" ")

    private fun outcome(output: String): InstallOutcome {
        val text = output.trim()
        if (text.lines().any { it.trim() == "Success" }) return InstallOutcome(true, null, text)
        val failure = when {
            "VERSION_DOWNGRADE" in text || "Downgrade detected" in text -> InstallFailure.Downgrade
            "UPDATE_INCOMPATIBLE" in text || "signatures do not match" in text ||
                "INCONSISTENT_CERTIFICATES" in text -> InstallFailure.Signature
            else -> InstallFailure.Other
        }
        return InstallOutcome(false, failure, text.ifBlank { "pm install gave no output" })
    }
}
