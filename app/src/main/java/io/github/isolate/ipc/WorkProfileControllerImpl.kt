package io.github.isolate.ipc

import android.content.Context
import android.os.Bundle
import android.os.ParcelFileDescriptor
import io.github.isolate.admin.WorkProfilePolicyManager
import io.github.isolate.data.AppEntry
import kotlinx.coroutines.runBlocking

/**
 * Binder stub hosted exclusively inside the Work Profile (Profile Owner) process.
 * Returns empty strings on success, or a human-readable error message on failure.
 */
class WorkProfileControllerImpl(
    private val appContext: Context
) : IWorkProfileController.Stub() {

    private val policyManager = WorkProfilePolicyManager(appContext)

    override fun isProfileOwner(): Boolean = policyManager.isProfileOwner

    override fun listWorkApps(): List<AppEntry> {
        if (!policyManager.isProfileOwner) return emptyList()
        return policyManager.listLocalApps(includeHiddenAndDisabled = true)
    }

    override fun listAvailableSystemApps(): List<AppEntry> {
        if (!policyManager.isProfileOwner) return emptyList()
        return policyManager.listAvailableSystemApps()
    }

    override fun getIsolationPolicy(): Bundle {
        return policyManager.readIsolationPolicy().toBundle()
    }

    private fun formatFailure(result: Result<*>): String {
        val err = result.exceptionOrNull() ?: return ""
        return err.message?.takeIf { it.isNotBlank() }
            ?: "${err.javaClass.simpleName}: (no message)"
    }

    override fun updateIsolationPolicy(policyKey: String?, value: Boolean): String {
        val result = when (policyKey) {
            KEY_CONTACTS_SEARCH -> policyManager.setCrossProfileContactsSearchDisabled(value)
            KEY_CALLER_ID -> policyManager.setCrossProfileCallerIdDisabled(value)
            KEY_BT_CONTACTS -> policyManager.setBluetoothContactSharingDisabled(value)
            KEY_SHARE_INTO_WORK -> policyManager.setShareIntoWorkBlocked(value)
            KEY_COPY_PASTE -> policyManager.setCrossProfileCopyPasteBlocked(value)
            else -> Result.failure(IllegalArgumentException("Unknown policy: $policyKey"))
        }
        return formatFailure(result)
    }

    override fun cloneOrEnableApp(packageName: String?, isSystemHint: Boolean): String {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return "Invalid package name"
        val result = runCatching {
            runBlocking {
                policyManager.cloneOrEnableApp(pkg, isSystemHint)
            }
        }.getOrElse { t -> Result.failure(t) }
        return formatFailure(result)
    }

    override fun installFromDescriptors(
        packageName: String?,
        apkDescriptors: Array<ParcelFileDescriptor>?
    ): String {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return "Invalid package name"
        val descriptors = apkDescriptors?.toList().orEmpty()
        val result = runCatching {
            runBlocking {
                policyManager.cloneOrEnableApp(pkg, isSystemHint = false, apkDescriptors = descriptors)
            }
        }.getOrElse { t ->
            descriptors.forEach { runCatching { it.close() } }
            Result.failure(t)
        }
        return formatFailure(result)
    }

    override fun installApkStream(apkDescriptor: ParcelFileDescriptor?): String {
        val fd = apkDescriptor ?: return "No APK file supplied"
        val result = runCatching {
            runBlocking {
                policyManager.installApkFromDescriptor(fd)
            }
        }.getOrElse { t ->
            runCatching { fd.close() }
            Result.failure(t)
        }
        return formatFailure(result)
    }

    override fun copyFileToWork(
        displayName: String?,
        mimeType: String?,
        fileDescriptor: ParcelFileDescriptor?
    ): String {
        val fd = fileDescriptor ?: return "No file descriptor supplied"
        val result = runCatching {
            policyManager.copyFileToWork(displayName, mimeType, fd)
        }.getOrElse { t ->
            runCatching { fd.close() }
            Result.failure(t)
        }
        return formatFailure(result)
    }

    override fun setAppFrozen(packageName: String?, frozen: Boolean): String {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return "Invalid package name"
        val result = policyManager.setAppFrozen(pkg, frozen)
        return formatFailure(result)
    }

    override fun removeWorkApp(packageName: String?, isSystemApp: Boolean): String {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return "Invalid package name"
        val result = runCatching {
            runBlocking {
                policyManager.removeWorkApp(pkg, isSystemApp)
            }
        }.getOrElse { t -> Result.failure(t) }
        return formatFailure(result)
    }

    override fun launchWorkApp(packageName: String?): String {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return "Invalid package name"
        val result = policyManager.launchAppInCurrentProfile(pkg)
        return formatFailure(result)
    }

    override fun freezeAllWorkApps(frozen: Boolean): String {
        if (!policyManager.isProfileOwner) return "Not running as Profile Owner"
        val apps = policyManager.listLocalApps(includeHiddenAndDisabled = true)
            .filter { !it.isSelf && it.isLaunchable }
        var failedCount = 0
        apps.forEach { app ->
            if (app.isFrozen != frozen && policyManager.setAppFrozen(app.packageName, frozen).isFailure) {
                failedCount++
            }
        }
        return if (failedCount > 0) {
            "Could not ${if (frozen) "freeze" else "unfreeze"} $failedCount app(s)"
        } else {
            ""
        }
    }

    override fun wipeWorkProfile(): String {
        val result = policyManager.destroyWorkProfile()
        return formatFailure(result)
    }

    override fun takePendingInstallConfirmation(): android.app.PendingIntent? {
        if (!policyManager.isProfileOwner) return null
        return io.github.isolate.installer.ApkSessionInstaller.takePendingConfirmationPendingIntent()
    }

    companion object {
        const val KEY_CONTACTS_SEARCH = "contacts_search_disabled"
        const val KEY_CALLER_ID = "caller_id_disabled"
        const val KEY_BT_CONTACTS = "bt_contacts_disabled"
        const val KEY_SHARE_INTO_WORK = "share_into_work_blocked"
        const val KEY_COPY_PASTE = "copy_paste_blocked"
    }
}
