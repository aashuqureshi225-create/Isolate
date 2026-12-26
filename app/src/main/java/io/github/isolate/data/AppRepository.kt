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
            val installDiag = buildOwnerInstallSummary()
            val workApps = policyManager.listLocalApps(includeHiddenAndDisabled = true)
            val availableSystemApps = policyManager.listAvailableSystemApps()
            val frozenCount = workApps.count { it.isFrozen && !it.isSelf }
            val launchableWorkCount = workApps.count { (it.isLaunchable || it.isFrozen) && !it.isSelf }
            val baseStatus = policyManager.inspectStatus(bridgeConnected = true)
            return@withContext DashboardSnapshot(
                status = baseStatus.copy(
                    totalWorkApps = launchableWorkCount,
                    frozenWorkApps = frozenCount,
                    bridgeDiagnostic = "Direct Profile Owner · $setupDiag · $installDiag · v=${io.github.isolate.BuildConfig.VERSION_NAME}(${io.github.isolate.BuildConfig.VERSION_CODE}) sdk=${Build.VERSION.SDK_INT}",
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

    private fun buildOwnerInstallSummary(): String {
        val canInstall = runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrNull()
        val um = appContext.getSystemService(UserManager::class.java)
        val restrictions = runCatching { um?.userRestrictions }.getOrNull()
        val noUnknown = restrictions?.getBoolean(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, false)
        val noUnknownG = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            restrictions?.getBoolean(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, false)
        } else {
            null
        }
        val noApps = restrictions?.getBoolean(UserManager.DISALLOW_INSTALL_APPS, false)
        return "canInstall=$canInstall noUnknown=$noUnknown noUnknownG=$noUnknownG noApps=$noApps"
    }

    private fun formatError(t: Throwable, stage: String, extra: String = ""): String {
        val msg = t.message?.takeIf { it.isNotBlank() } ?: "(no message)"
        val suffix = if (extra.isNotBlank()) " [$extra]" else ""
        return "stage=$stage ${t.javaClass.simpleName}: $msg$suffix"
    }

    private fun launchPendingInstallConfirmation(
        remote: io.github.isolate.ipc.IWorkProfileController,
        appLabel: String
    ): Result<String> {
        val pi = runCatching { remote.takePendingInstallConfirmation() }.getOrNull()
            ?: return Result.failure(
                IllegalStateException(
                    "${io.github.isolate.installer.ApkSessionInstaller.PENDING_USER_ACTION_PREFIX}Android asked to confirm installing $appLabel inside Work Space. Tap \"Open Work\" to complete."
                )
            )
        val activity = bridgeClient.getActiveActivity()
        val launched = runCatching {
            val optionsBundle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                android.app.ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                }.toBundle()
            } else {
                null
            }
            if (activity != null) {
                pi.send(activity, 0, null, null, null, null, optionsBundle)
            } else {
                pi.send(appContext, 0, null, null, null, null, optionsBundle)
            }
        }
        return if (launched.isSuccess) {
            Result.success("Confirm $appLabel installation in the popup")
        } else {
            val err = launched.exceptionOrNull()
            Result.failure(
                IllegalStateException(
                    "${io.github.isolate.installer.ApkSessionInstaller.PENDING_USER_ACTION_PREFIX}Tap \"Open Work\" to confirm $appLabel (${err?.javaClass?.simpleName}: ${err?.message ?: "(no message)"})"
                )
            )
        }
    }

    suspend fun cloneAppToWork(app: AppEntry): Result<String> = withContext(Dispatchers.IO) {
        if (policyManager.isProfileOwner) {
            val res = policyManager.cloneOrEnableApp(
                packageName = app.packageName,
                isSystemHint = app.isSystemApp
            )
            return@withContext res.recoverCatching { err ->
                throw IllegalStateException(formatError(err, "owner_clone", "pkg=${app.packageName}"))
            }
        }

        var remote = bridgeClient.getOrConnect()
            ?: return@withContext Result.failure(
                IllegalStateException("stage=bridge_connect ${bridgeUnavailableMessage()}")
            )

        // If already frozen inside Work Space, just unfreeze it immediately.
        if (app.isInstalledInWork && app.isFrozen) {
            val err = runCatching { remote.setAppFrozen(app.packageName, false) }
                .getOrElse { t -> return@withContext Result.failure(IllegalStateException(formatError(t, "unfreeze", "pkg=${app.packageName}"))) }
            return@withContext if (err.isEmpty()) {
                Result.success("Resumed ${app.label} in Work Space")
            } else {
                Result.failure(IllegalStateException(err))
            }
        }

        // For user apps (like Mandi ERP), stream base + split APKs straight into PackageInstaller
        // because personally-owned Work Profiles are unaffiliated (installExistingPackage fails on API 28+).
        if (!app.isSystemApp) {
            val paths = listApkPaths(app.packageName)
            if (paths.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("stage=open_apk No readable APK paths found for ${app.label} (${app.packageName})")
                )
            }

            var lastBinderError: String? = null
            for (attempt in 0..1) {
                val fds = openDescriptorsFromPaths(paths)
                if (fds.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException("stage=open_fd Could not open APK files for ${app.label} (${app.packageName}, paths=${paths.size})")
                    )
                }
                val streamResult = runCatching {
                    remote.installFromDescriptors(app.packageName, fds.toTypedArray())
                }
                fds.forEach { runCatching { it.close() } }

                if (streamResult.isSuccess) {
                    val streamError = streamResult.getOrNull().orEmpty()
                    if (streamError.isEmpty()) {
                        return@withContext Result.success("Added ${app.label} to Work Space")
                    }
                    if (streamError.startsWith(io.github.isolate.installer.ApkSessionInstaller.PENDING_USER_ACTION_PREFIX)) {
                        return@withContext launchPendingInstallConfirmation(remote, app.label)
                    }
                    // Secondary fallback only if device reports affiliated Work Profile.
                    val fallbackErr = runCatching {
                        remote.cloneOrEnableApp(app.packageName, false)
                    }.getOrDefault(streamError)
                    return@withContext if (fallbackErr.isEmpty()) {
                        Result.success("Added ${app.label} to Work Space")
                    } else {
                        Result.failure(IllegalStateException(streamError))
                    }
                }

                val t = streamResult.exceptionOrNull()!!
                lastBinderError = formatError(
                    t,
                    stage = "binder_stream_try${attempt + 1}",
                    extra = "pkg=${app.packageName} fds=${fds.size} paths=${paths.size} sdk=${Build.VERSION.SDK_INT}"
                )
                if (attempt == 0 && t is android.os.DeadObjectException) {
                    remote = bridgeClient.forceReconnect() ?: break
                    continue
                }
                break
            }
            return@withContext Result.failure(IllegalStateException(lastBinderError ?: "Unknown Binder failure"))
        }

        // System apps (Play Store, Chrome, Camera, etc.) use enableSystemApp() first.
        val error = runCatching {
            remote.cloneOrEnableApp(app.packageName, app.isSystemApp)
        }.getOrElse { t ->
            return@withContext Result.failure(IllegalStateException(formatError(t, "enable_system", "pkg=${app.packageName}")))
        }

        if (error.isEmpty()) {
            return@withContext Result.success("Added ${app.label} to Work Space")
        }

        // Fallback APK stream if enableSystemApp failed (e.g. Play Store-updated system app).
        val paths = listApkPaths(app.packageName)
        val fds = openDescriptorsFromPaths(paths)
        if (fds.isNotEmpty()) {
            val streamResult = runCatching {
                remote.installFromDescriptors(app.packageName, fds.toTypedArray())
            }
            fds.forEach { runCatching { it.close() } }
            val streamError = streamResult.getOrElse { t ->
                return@withContext Result.failure(IllegalStateException(formatError(t, "system_stream", "pkg=${app.packageName} after=$error")))
            }
            if (streamError.isEmpty()) {
                return@withContext Result.success("Added ${app.label} to Work Space")
            }
            if (streamError.startsWith(io.github.isolate.installer.ApkSessionInstaller.PENDING_USER_ACTION_PREFIX)) {
                return@withContext launchPendingInstallConfirmation(remote, app.label)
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
            IllegalStateException("stage=open_uri Could not open selected APK file.")
        )

        if (policyManager.isProfileOwner) {
            return@withContext policyManager.installApkFromDescriptor(pfd)
        }

        val remote = bridgeClient.getOrConnect()
            ?: run {
                runCatching { pfd.close() }
                return@withContext Result.failure(
                    IllegalStateException("stage=bridge_connect ${bridgeUnavailableMessage()}")
                )
            }

        val streamResult = runCatching {
            remote.installApkStream(pfd)
        }
        runCatching { pfd.close() }
        val error = streamResult.getOrElse { t ->
            return@withContext Result.failure(IllegalStateException(formatError(t, "binder_apk_uri")))
        }
        when {
            error.isEmpty() -> Result.success("Installed APK into Work Space")
            error.startsWith(io.github.isolate.installer.ApkSessionInstaller.PENDING_USER_ACTION_PREFIX) ->
                launchPendingInstallConfirmation(remote, "APK")
            else -> Result.failure(IllegalStateException(error))
        }
    }

    fun openUnknownAppSourcesSettings(): Result<Unit> {
        return runCatching {
            val intent = Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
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

    private fun listApkPaths(packageName: String): List<String> {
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

        return buildList {
            info.sourceDir?.let(::add)
            info.splitSourceDirs?.forEach(::add)
        }
    }

    private fun openDescriptorsFromPaths(paths: List<String>): List<ParcelFileDescriptor> {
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
