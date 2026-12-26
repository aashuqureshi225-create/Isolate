package io.github.isolate.data

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.CrossProfileApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.UserManager
import android.provider.OpenableColumns
import io.github.isolate.MainActivity
import io.github.isolate.admin.WorkProfilePolicyManager
import io.github.isolate.ipc.WorkProfileBridgeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class DashboardSnapshot(
    val status: ProfileStatusInfo,
    val personalApps: List<AppEntry>,
    val workApps: List<AppEntry>,
    val availableSystemApps: List<AppEntry>
)

data class BatchCloneSummary(
    val succeeded: Int,
    val failed: Int,
    val firstError: String? = null
)

/**
 * Unified repository that operates directly via DevicePolicyManager when running
 * inside the Work Profile, or transparently through the private one-way IPC bridge
 * when running inside the Personal (Main) profile.
 */
class AppRepository(private val appContext: Context) {

    val policyManager = WorkProfilePolicyManager(appContext)
    private val bridgeClient = WorkProfileBridgeClient(appContext)

    fun attachActivity(activity: Activity) {
        bridgeClient.attachActivity(activity)
    }

    fun detachActivity(activity: Activity) {
        bridgeClient.detachActivity(activity)
    }

    fun buildProvisioningIntent(): Intent = policyManager.buildProvisioningIntent()

    fun ensureOwnerSetup(): String {
        return if (policyManager.isProfileOwner) {
            policyManager.ensureInternalBridgeConfigured(force = true)
        } else {
            "owner=false"
        }
    }

    fun repairBridge(): Result<String> {
        if (!policyManager.isProfileOwner) {
            return Result.failure(IllegalStateException("Open Isolate inside Work Space to repair the bridge."))
        }
        val summary = policyManager.ensureInternalBridgeConfigured(force = true)
        return Result.success(
            "$summary v=${io.github.isolate.BuildConfig.VERSION_NAME}(${io.github.isolate.BuildConfig.VERSION_CODE}) sdk=${Build.VERSION.SDK_INT}"
        )
    }

    private fun bridgeUnavailableMessage(): String {
        val reason = bridgeClient.lastError?.takeIf { it.isNotBlank() }
        return reason ?: "Work Space bridge unavailable. Open Isolate in Work Space first."
    }

    suspend fun loadSnapshot(): DashboardSnapshot = withContext(Dispatchers.IO) {
        if (policyManager.isProfileOwner) {
            val setupDiag = policyManager.ensureInternalBridgeConfigured(force = false)
            val workApps = policyManager.listLocalApps(includeHiddenAndDisabled = true)
            val availableSystemApps = policyManager.listAvailableSystemApps()
            val frozenCount = workApps.count { it.isFrozen && !it.isSelf }
            val launchableWorkCount = workApps.count { (it.isLaunchable || it.isFrozen) && !it.isSelf }
            val baseStatus = policyManager.inspectStatus(bridgeConnected = true)
            return@withContext DashboardSnapshot(
                status = baseStatus.copy(
                    totalWorkApps = launchableWorkCount,
                    frozenWorkApps = frozenCount,
                    bridgeDiagnostic = "Direct Profile Owner · $setupDiag · v=${io.github.isolate.BuildConfig.VERSION_NAME}(${io.github.isolate.BuildConfig.VERSION_CODE}) sdk=${Build.VERSION.SDK_INT}",
                    isolationPolicy = policyManager.readIsolationPolicy()
                ),
                personalApps = emptyList(),
                workApps = workApps,
                availableSystemApps = availableSystemApps
            )
        }

        // Running inside Personal (Main) profile.
        var baseStatus = policyManager.inspectStatus(bridgeConnected = false)
        val rawPersonalApps = policyManager.listLocalApps(includeHiddenAndDisabled = false)
        var workApps: List<AppEntry> = emptyList()
        var availableSystemApps: List<AppEntry> = emptyList()
        var policyState = IsolationPolicyState()
        var bridgeUp = false
        var diagnostic = ""

        if (baseStatus.state == ProfileState.ACTIVE) {
            val remote = bridgeClient.getOrConnect()
            if (remote != null) {
                val ownerOk = runCatching { remote.isProfileOwner }.getOrDefault(false)
                if (ownerOk) {
                    bridgeUp = true
                    diagnostic = "Connected via one-way IPC bridge"
                    workApps = runCatching { remote.listWorkApps() }.getOrDefault(emptyList())
                    availableSystemApps = runCatching { remote.listAvailableSystemApps() }.getOrDefault(emptyList())
                    policyState = runCatching {
                        IsolationPolicyState.fromBundle(remote.getIsolationPolicy())
                    }.getOrDefault(IsolationPolicyState())
                } else {
                    diagnostic = "Connected stub reported isProfileOwner == false"
                }
            } else {
                diagnostic = bridgeUnavailableMessage()
            }
        }

        val workByPkg = workApps.associateBy { it.packageName }
        val enrichedPersonal = rawPersonalApps.map { app ->
            val match = workByPkg[app.packageName]
            if (match != null) {
                app.copy(
                    isInstalledInWork = true,
                    isFrozen = match.isFrozen
                )
            } else {
                app
            }
        }

        val frozenCount = workApps.count { it.isFrozen && !it.isSelf }
        val launchableWorkCount = workApps.count { (it.isLaunchable || it.isFrozen) && !it.isSelf }
        baseStatus = baseStatus.copy(
            bridgeConnected = bridgeUp,
            totalWorkApps = launchableWorkCount,
            frozenWorkApps = frozenCount,
            bridgeDiagnostic = diagnostic,
            isolationPolicy = policyState,
            detailMessage = if (baseStatus.state == ProfileState.ACTIVE && !bridgeUp) {
                diagnostic
            } else {
                baseStatus.detailMessage
            }
        )

        DashboardSnapshot(
            status = baseStatus,
            personalApps = enrichedPersonal,
            workApps = workApps,
            availableSystemApps = availableSystemApps
        )
    }

    suspend fun cloneAppToWork(app: AppEntry): Result<String> = withContext(Dispatchers.IO) {
        if (policyManager.isProfileOwner) {
            return@withContext policyManager.cloneOrEnableApp(
                packageName = app.packageName,
                isSystemHint = app.isSystemApp
            )
        }

        val remote = bridgeClient.getOrConnect()
            ?: return@withContext Result.failure(
                IllegalStateException(bridgeUnavailableMessage())
            )

        // If already frozen inside Work Space, just unfreeze it immediately.
        if (app.isInstalledInWork && app.isFrozen) {
            val err = runCatching { remote.setAppFrozen(app.packageName, false) }
                .getOrElse { return@withContext Result.failure(it) }
            return@withContext if (err.isEmpty()) {
                Result.success("Resumed ${app.label} in Work Space")
            } else {
                Result.failure(IllegalStateException(err))
            }
        }

        // For user apps (like Mandi ERP), stream base + split APKs straight into PackageInstaller
        // because personally-owned Work Profiles are unaffiliated (installExistingPackage fails on API 28+).
        if (!app.isSystemApp) {
            val fds = openApkDescriptors(app.packageName)
            if (fds.isNotEmpty()) {
                val streamError = runCatching {
                    remote.installFromDescriptors(app.packageName, fds.toTypedArray())
                }.getOrElse { t ->
                    fds.forEach { runCatching { it.close() } }
                    return@withContext Result.failure(t)
                }
                fds.forEach { runCatching { it.close() } }
                if (streamError.isEmpty()) {
                    return@withContext Result.success("Added ${app.label} to Work Space")
                }
                // Try remote cloneOrEnableApp as secondary fallback (e.g., affiliated devices).
                val fallbackErr = runCatching {
                    remote.cloneOrEnableApp(app.packageName, false)
                }.getOrDefault(streamError)
                return@withContext if (fallbackErr.isEmpty()) {
                    Result.success("Added ${app.label} to Work Space")
                } else {
                    Result.failure(IllegalStateException(streamError))
                }
            }
        }

        // System apps (Play Store, Chrome, Camera, etc.) use enableSystemApp() first.
        val error = runCatching {
            remote.cloneOrEnableApp(app.packageName, app.isSystemApp)
        }.getOrElse { return@withContext Result.failure(it) }

        if (error.isEmpty()) {
            return@withContext Result.success("Added ${app.label} to Work Space")
        }

        // Fallback APK stream if enableSystemApp failed (e.g. Play Store-updated system app).
        val fds = openApkDescriptors(app.packageName)
        if (fds.isNotEmpty()) {
            val streamError = runCatching {
                remote.installFromDescriptors(app.packageName, fds.toTypedArray())
            }.getOrElse { t ->
                fds.forEach { runCatching { it.close() } }
                return@withContext Result.failure(t)
            }
            fds.forEach { runCatching { it.close() } }
            if (streamError.isEmpty()) {
                return@withContext Result.success("Added ${app.label} to Work Space")
            }
            return@withContext Result.failure(IllegalStateException("$streamError (after: $error)"))
        }

        Result.failure(IllegalStateException(error))
    }

    suspend fun cloneMultipleApps(apps: List<AppEntry>): BatchCloneSummary = withContext(Dispatchers.IO) {
        var succeeded = 0
        var failed = 0
        var firstError: String? = null
        apps.forEach { app ->
            val res = cloneAppToWork(app)
            if (res.isSuccess) {
                succeeded++
            } else {
                failed++
                if (firstError == null) {
                    firstError = res.exceptionOrNull()?.message
                }
            }
        }
        BatchCloneSummary(succeeded = succeeded, failed = failed, firstError = firstError)
    }

    suspend fun installApkUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val pfd = runCatching {
            appContext.contentResolver.openFileDescriptor(uri, "r")
        }.getOrNull() ?: return@withContext Result.failure(
            IllegalStateException("Could not open selected APK file.")
        )

        if (policyManager.isProfileOwner) {
            return@withContext policyManager.installApkFromDescriptor(pfd)
        }

        val remote = bridgeClient.getOrConnect()
            ?: run {
                runCatching { pfd.close() }
                return@withContext Result.failure(
                    IllegalStateException(bridgeUnavailableMessage())
                )
            }

        val error = runCatching {
            remote.installApkStream(pfd)
        }.getOrElse { t ->
            runCatching { pfd.close() }
            return@withContext Result.failure(t)
        }
        runCatching { pfd.close() }
        if (error.isEmpty()) {
            Result.success("Installed APK into Work Space")
        } else {
            Result.failure(IllegalStateException(error))
        }
    }

    suspend fun copyFilesToWork(uris: List<Uri>): BatchCloneSummary = withContext(Dispatchers.IO) {
        var succeeded = 0
        var failed = 0
        var firstError: String? = null
        uris.forEach { uri ->
            val displayName = resolveDisplayName(uri)
            val mimeType = runCatching { appContext.contentResolver.getType(uri) }.getOrNull()
            val pfd = runCatching {
                appContext.contentResolver.openFileDescriptor(uri, "r")
            }.getOrNull()
            if (pfd == null) {
                failed++
                if (firstError == null) firstError = "Could not open ${displayName ?: "selected file"}"
                return@forEach
            }

            val res: Result<String> = if (policyManager.isProfileOwner) {
                policyManager.copyFileToWork(displayName, mimeType, pfd)
            } else {
                val remote = bridgeClient.getOrConnect()
                if (remote == null) {
                    runCatching { pfd.close() }
                    Result.failure(IllegalStateException(bridgeUnavailableMessage()))
                } else {
                    val err = runCatching {
                        remote.copyFileToWork(displayName, mimeType, pfd)
                    }.getOrElse { t ->
                        runCatching { pfd.close() }
                        return@forEach run {
                            failed++
                            if (firstError == null) firstError = t.message
                        }
                    }
                    runCatching { pfd.close() }
                    if (err.isEmpty()) Result.success("Copied")
                    else Result.failure(IllegalStateException(err))
                }
            }

            if (res.isSuccess) {
                succeeded++
            } else {
                failed++
                if (firstError == null) firstError = res.exceptionOrNull()?.message
            }
        }
        BatchCloneSummary(succeeded = succeeded, failed = failed, firstError = firstError)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    private fun openApkDescriptors(packageName: String): List<ParcelFileDescriptor> {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getApplicationInfo(packageName, 0)
            }
        }.getOrNull() ?: return emptyList()

        val paths = buildList {
            info.sourceDir?.let(::add)
            info.splitSourceDirs?.forEach(::add)
        }

        return paths.mapNotNull { path ->
            runCatching {
                ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
            }.getOrNull()
        }
    }

    suspend fun setAppFrozen(packageName: String, frozen: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (policyManager.isProfileOwner) {
                return@withContext policyManager.setAppFrozen(packageName, frozen)
            }
            val remote = bridgeClient.getOrConnect()
                ?: return@withContext Result.failure(
                    IllegalStateException("Work Space bridge unavailable.")
                )
            val err = runCatching { remote.setAppFrozen(packageName, frozen) }
                .getOrElse { return@withContext Result.failure(it) }
            if (err.isEmpty()) Result.success(Unit) else Result.failure(IllegalStateException(err))
        }

    suspend fun freezeAllWorkApps(frozen: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (policyManager.isProfileOwner) {
            val apps = policyManager.listLocalApps(includeHiddenAndDisabled = true)
                .filter { !it.isSelf && it.isLaunchable }
            var failures = 0
            apps.forEach { app ->
                if (app.isFrozen != frozen && policyManager.setAppFrozen(app.packageName, frozen).isFailure) {
                    failures++
                }
            }
            return@withContext if (failures == 0) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("Failed to update $failures app(s)"))
            }
        }
        val remote = bridgeClient.getOrConnect()
            ?: return@withContext Result.failure(
                IllegalStateException("Work Space bridge unavailable.")
            )
        val err = runCatching { remote.freezeAllWorkApps(frozen) }
            .getOrElse { return@withContext Result.failure(it) }
        if (err.isEmpty()) Result.success(Unit) else Result.failure(IllegalStateException(err))
    }

    suspend fun removeWorkApp(app: AppEntry): Result<String> = withContext(Dispatchers.IO) {
        if (policyManager.isProfileOwner) {
            return@withContext policyManager.removeWorkApp(app.packageName, app.isSystemApp)
        }
        val remote = bridgeClient.getOrConnect()
            ?: return@withContext Result.failure(
                IllegalStateException("Work Space bridge unavailable.")
            )
        val err = runCatching { remote.removeWorkApp(app.packageName, app.isSystemApp) }
            .getOrElse { return@withContext Result.failure(it) }
        if (err.isEmpty()) {
            Result.success(
                if (app.isSystemApp) "Disabled ${app.label} in Work Space"
                else "Uninstalled ${app.label} from Work Space"
            )
        } else {
            Result.failure(IllegalStateException(err))
        }
    }

    suspend fun launchWorkApp(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (policyManager.isProfileOwner) {
            return@withContext policyManager.launchAppInCurrentProfile(packageName)
        }
        val direct = policyManager.launchAppInWorkProfileFromPersonal(packageName)
        if (direct.isSuccess) return@withContext direct
        val remote = bridgeClient.getOrConnect() ?: return@withContext direct
        val err = runCatching { remote.launchWorkApp(packageName) }
            .getOrElse { return@withContext Result.failure(it) }
        if (err.isEmpty()) Result.success(Unit) else Result.failure(IllegalStateException(err))
    }

    fun openOtherProfileIsolate(): Result<Unit> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val crossProfileApps = appContext.getSystemService(CrossProfileApps::class.java)
            val target = crossProfileApps?.targetUserProfiles?.firstOrNull()
            if (target != null) {
                return runCatching {
                    crossProfileApps.startMainActivity(
                        ComponentName(appContext, MainActivity::class.java),
                        target
                    )
                }
            }
        }
        return policyManager.launchAppInWorkProfileFromPersonal(appContext.packageName)
    }

    fun tryResumeQuietMode(): Result<Unit> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val workUser = policyManager.findWorkUserHandle()
                ?: return Result.failure(IllegalStateException("Work Space profile not found"))
            val um = appContext.getSystemService(UserManager::class.java)
                ?: return Result.failure(IllegalStateException("UserManager unavailable"))
            return runCatching {
                val ok = um.requestQuietModeEnabled(false, workUser)
                if (!ok) error("Android requires unlocking Work Space from Quick Settings or the Work tab.")
            }
        }
        return Result.failure(IllegalStateException("Unpause Work Space from Android Quick Settings."))
    }

    suspend fun updateIsolationPolicy(policyKey: String, value: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (policyManager.isProfileOwner) {
                return@withContext when (policyKey) {
                    "contacts_search_disabled" -> policyManager.setCrossProfileContactsSearchDisabled(value)
                    "caller_id_disabled" -> policyManager.setCrossProfileCallerIdDisabled(value)
                    "bt_contacts_disabled" -> policyManager.setBluetoothContactSharingDisabled(value)
                    "share_into_work_blocked" -> policyManager.setShareIntoWorkBlocked(value)
                    "copy_paste_blocked" -> policyManager.setCrossProfileCopyPasteBlocked(value)
                    else -> Result.failure(IllegalArgumentException("Unknown policy"))
                }
            }
            val remote = bridgeClient.getOrConnect()
                ?: return@withContext Result.failure(
                    IllegalStateException("Work Space bridge unavailable.")
                )
            val err = runCatching { remote.updateIsolationPolicy(policyKey, value) }
                .getOrElse { return@withContext Result.failure(it) }
            if (err.isEmpty()) Result.success(Unit) else Result.failure(IllegalStateException(err))
        }

    suspend fun wipeWorkProfile(): Result<Unit> = withContext(Dispatchers.IO) {
        if (policyManager.isProfileOwner) {
            return@withContext policyManager.destroyWorkProfile()
        }
        val remote = bridgeClient.getOrConnect()
            ?: return@withContext Result.failure(
                IllegalStateException("Open Isolate inside Work Space to delete the profile safely.")
            )
        val err = runCatching { remote.wipeWorkProfile() }
            .getOrElse { return@withContext Result.failure(it) }
        bridgeClient.clear()
        if (err.isEmpty()) Result.success(Unit) else Result.failure(IllegalStateException(err))
    }

    fun getAppPackageManager(): PackageManager = appContext.packageManager

    fun clear() {
        bridgeClient.clear()
    }
}
