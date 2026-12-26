package io.github.isolate.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import io.github.isolate.data.AppEntry
import io.github.isolate.data.CloneStrategy
import io.github.isolate.data.IsolateRules
import io.github.isolate.data.IsolationPolicyState
import io.github.isolate.data.ProfileState
import io.github.isolate.data.ProfileStatusInfo
import io.github.isolate.installer.ApkSessionInstaller
import io.github.isolate.ipc.WorkProfileBridgeActivity

/**
 * Encapsulates all DevicePolicyManager, UserManager, and PackageManager operations
 * for provisioning, isolating, cloning, freezing, and destroying the managed Work Profile.
 */
class WorkProfilePolicyManager(private val context: Context) {

    private val dpm: DevicePolicyManager =
        context.getSystemService(DevicePolicyManager::class.java)
            ?: error("DevicePolicyManager unavailable")
    private val userManager: UserManager =
        context.getSystemService(UserManager::class.java)
            ?: error("UserManager unavailable")
    private val launcherApps: LauncherApps? =
        context.getSystemService(LauncherApps::class.java)
    private val packageManager: PackageManager = context.packageManager
    private val apkInstaller = ApkSessionInstaller(context.applicationContext)

    val adminComponent: ComponentName =
        ComponentName(context, MyDeviceAdminReceiver::class.java)

    val isProfileOwner: Boolean
        get() = runCatching { dpm.isProfileOwnerApp(context.packageName) }.getOrDefault(false)

    val hasManagedUsersFeature: Boolean
        get() = packageManager.hasSystemFeature(PackageManager.FEATURE_MANAGED_USERS)

    val isProvisioningAllowed: Boolean
        get() = runCatching {
            dpm.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)
        }.getOrDefault(false)

    /**
     * Builds the system provisioning intent using ComponentName (API 26+).
     * Keeps encryption enabled and leaves non-essential system apps disabled for minimal attack surface.
     */
    fun buildProvisioningIntent(): Intent {
        return Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).apply {
            putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
                adminComponent
            )
            putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED,
                false
            )
        }
    }

    /**
     * Finds any UserHandle on this device that is not the calling process's user profile.
     * Note: on Android 15 this may include Private Space, so callers pair this with
     * [isIsolateInstalledInProfile] and [isProvisioningAllowed] to avoid false positives.
     */
    fun findWorkUserHandle(): UserHandle? {
        val current = Process.myUserHandle()
        val others = userManager.userProfiles.filter { it != current }
        if (others.isEmpty()) return null
        return others.firstOrNull { isIsolateInstalledInProfile(it) } ?: others.first()
    }

    private fun isIsolateInstalledInProfile(profile: UserHandle): Boolean {
        return runCatching {
            launcherApps?.getActivityList(context.packageName, profile)?.isNotEmpty() == true
        }.getOrDefault(false)
    }

    fun isProfileQuietMode(profile: UserHandle): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { userManager.isQuietModeEnabled(profile) }.getOrDefault(false)
        } else {
            !runCatching { userManager.isUserRunning(profile) }.getOrDefault(true)
        }
    }

    fun inspectStatus(bridgeConnected: Boolean = false): ProfileStatusInfo {
        val owner = isProfileOwner
        val feature = hasManagedUsersFeature
        val allowed = isProvisioningAllowed
        val currentUser = Process.myUserHandle()
        val otherProfiles = runCatching {
            userManager.userProfiles.filter { it != currentUser }
        }.getOrDefault(emptyList())

        val isolateProfile = otherProfiles.firstOrNull { isIsolateInstalledInProfile(it) }
        val quiet = when {
            owner -> isProfileQuietMode(currentUser)
            isolateProfile != null -> isProfileQuietMode(isolateProfile)
            else -> false
        }
        val running = when {
            owner -> true
            isolateProfile != null -> runCatching {
                userManager.isUserRunning(isolateProfile)
            }.getOrDefault(true)
            else -> false
        }

        val state = IsolateRules.resolveProfileState(
            isProfileOwner = owner,
            hasManagedUsersFeature = feature,
            isProvisioningAllowed = allowed,
            hasOtherProfile = otherProfiles.isNotEmpty(),
            isIsolateInstalledInOtherProfile = isolateProfile != null,
            isQuietModeEnabled = quiet,
            isWorkUserRunning = running
        )

        val detail = when (state) {
            ProfileState.ACTIVE -> if (owner) {
                "Running inside isolated Work Space with Profile Owner control."
            } else {
                "Work Space is active and isolated from your personal profile."
            }
            ProfileState.PAUSED ->
                "Work Space is paused via Android Quiet Mode. Unpause it from the Work tab or Quick Settings."
            ProfileState.NOT_SET_UP ->
                "Create a separate encrypted Work Space with zero access to personal files, photos, or contacts."
            ProfileState.OTHER_PROFILE_EXISTS ->
                "Another Work Profile already exists on this device. Android permits only one managed profile per device."
            ProfileState.UNSUPPORTED ->
                if (!feature) {
                    "This device or user account does not advertise FEATURE_MANAGED_USERS."
                } else {
                    "Managed profile provisioning is blocked (e.g. Device Owner active or secondary user)."
                }
            ProfileState.CHECKING -> "Inspecting profile state…"
        }

        val localPolicy = if (owner) readIsolationPolicy() else IsolationPolicyState()

        return ProfileStatusInfo(
            state = state,
            isRunningInWorkProfile = owner,
            isQuietModeEnabled = quiet,
            isProvisioningAllowed = allowed,
            hasManagedUsersFeature = feature,
            bridgeConnected = owner || bridgeConnected,
            detailMessage = detail,
            isolationPolicy = localPolicy
        )
    }

    /**
     * Enables the private one-way Personal -> Work control bridge strictly inside
     * the Work Profile so Personal launches never show a disambiguation dialog.
     *
     * Direction note: Android's FLAG_MANAGED_CAN_ACCESS_PARENT allows activities
     * inside the managed (Work) profile to receive intents sent from the parent
     * (Personal) profile.
     *
     * No ACTION_SEND, ACTION_VIEW, or file-sharing intent filters are added.
     */
    fun ensureInternalBridgeConfigured(force: Boolean = false): String {
        if (!isProfileOwner) {
            return "owner=false"
        }

        val bridgeComponent = ComponentName(context, WorkProfileBridgeActivity::class.java)
        val currentState = runCatching {
            packageManager.getComponentEnabledSetting(bridgeComponent)
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

        if (!force &&
            bridgeConfiguredInProcess &&
            currentState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED &&
            lastBridgeSetupDiagnostic.isNotBlank()
        ) {
            return lastBridgeSetupDiagnostic
        }

        val enableResult = runCatching {
            packageManager.setComponentEnabledSetting(
                bridgeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        val postState = runCatching {
            packageManager.getComponentEnabledSetting(bridgeComponent)
        }.getOrDefault(currentState)

        // Reset any filters previously added by this Profile Owner, then add only our single control action.
        val clearResult = runCatching { dpm.clearCrossProfileIntentFilters(adminComponent) }
        val controlFilter = IntentFilter(ACTION_WORK_IPC_BRIDGE).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        val addFilterResult = runCatching {
            dpm.addCrossProfileIntentFilter(
                adminComponent,
                controlFilter,
                DevicePolicyManager.FLAG_MANAGED_CAN_ACCESS_PARENT
            )
        }

        val compLabel = when (postState) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> "ENABLED"
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> "DISABLED"
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER -> "DISABLED_USER"
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> "DISABLED_UNTIL_USED"
            else -> "DEFAULT"
        }
        val enableStatus = if (enableResult.isSuccess) {
            "comp=$compLabel"
        } else {
            val err = enableResult.exceptionOrNull()
            "comp=ERR(${err?.javaClass?.simpleName}: ${err?.message})"
        }
        val clearStatus = if (clearResult.isSuccess) {
            "clear=OK"
        } else {
            "clear=ERR(${clearResult.exceptionOrNull()?.javaClass?.simpleName})"
        }
        val filterStatus = if (addFilterResult.isSuccess) {
            "filter=OK(parent->work)"
        } else {
            val err = addFilterResult.exceptionOrNull()
            "filter=ERR(${err?.javaClass?.simpleName}: ${err?.message})"
        }
        val userCount = runCatching { userManager.userProfiles.size }.getOrDefault(-1)

        val summary = "owner=true $enableStatus $clearStatus $filterStatus users=$userCount"
        lastBridgeSetupDiagnostic = summary
        bridgeConfiguredInProcess = enableResult.isSuccess &&
            addFilterResult.isSuccess &&
            postState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        return summary
    }

    /**
     * Applies strict fail-closed privacy isolation defaults for the Work Profile.
     */
    fun applyStrictIsolationDefaults(): Result<IsolationPolicyState> {
        if (!isProfileOwner) {
            return Result.failure(SecurityException("Not running as Profile Owner"))
        }
        return runCatching {
            dpm.setCrossProfileContactsSearchDisabled(adminComponent, true)
            dpm.setCrossProfileCallerIdDisabled(adminComponent, true)
            dpm.setBluetoothContactSharingDisabled(adminComponent, true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                dpm.setCrossProfileCalendarPackages(adminComponent, emptySet())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm.addUserRestriction(
                    adminComponent,
                    UserManager.DISALLOW_SHARE_INTO_MANAGED_PROFILE
                )
            }
            dpm.addUserRestriction(
                adminComponent,
                UserManager.DISALLOW_CROSS_PROFILE_COPY_PASTE
            )
            readIsolationPolicy()
        }
    }

    fun readIsolationPolicy(): IsolationPolicyState {
        if (!isProfileOwner) return IsolationPolicyState()
        val restrictions = runCatching { dpm.getUserRestrictions(adminComponent) }.getOrNull()
        val calendarEmpty = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                dpm.getCrossProfileCalendarPackages(adminComponent)?.isEmpty() ?: true
            }.getOrDefault(true)
        } else {
            true
        }
        val shareIntoWorkBlocked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            restrictions?.getBoolean(UserManager.DISALLOW_SHARE_INTO_MANAGED_PROFILE, false) ?: false
        } else {
            true
        }
        val copyPasteBlocked =
            restrictions?.getBoolean(UserManager.DISALLOW_CROSS_PROFILE_COPY_PASTE, false) ?: false

        return IsolationPolicyState(
            contactsSearchDisabled = runCatching {
                dpm.getCrossProfileContactsSearchDisabled(adminComponent)
            }.getOrDefault(true),
            callerIdDisabled = runCatching {
                dpm.getCrossProfileCallerIdDisabled(adminComponent)
            }.getOrDefault(true),
            bluetoothContactSharingDisabled = runCatching {
                dpm.getBluetoothContactSharingDisabled(adminComponent)
            }.getOrDefault(true),
            crossProfileCalendarDisabled = calendarEmpty,
            shareIntoWorkBlocked = shareIntoWorkBlocked,
            crossProfileCopyPasteBlocked = copyPasteBlocked
        )
    }

    fun setCrossProfileContactsSearchDisabled(disabled: Boolean): Result<Unit> =
        runAsOwner { dpm.setCrossProfileContactsSearchDisabled(adminComponent, disabled) }

    fun setCrossProfileCallerIdDisabled(disabled: Boolean): Result<Unit> =
        runAsOwner { dpm.setCrossProfileCallerIdDisabled(adminComponent, disabled) }

    fun setBluetoothContactSharingDisabled(disabled: Boolean): Result<Unit> =
        runAsOwner { dpm.setBluetoothContactSharingDisabled(adminComponent, disabled) }

    fun setCrossProfileCopyPasteBlocked(blocked: Boolean): Result<Unit> = runAsOwner {
        if (blocked) {
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_CROSS_PROFILE_COPY_PASTE)
        } else {
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_CROSS_PROFILE_COPY_PASTE)
        }
    }

    fun setShareIntoWorkBlocked(blocked: Boolean): Result<Unit> = runAsOwner {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (blocked) {
                dpm.addUserRestriction(
                    adminComponent,
                    UserManager.DISALLOW_SHARE_INTO_MANAGED_PROFILE
                )
            } else {
                dpm.clearUserRestriction(
                    adminComponent,
                    UserManager.DISALLOW_SHARE_INTO_MANAGED_PROFILE
                )
            }
        }
    }

    /**
     * Lists installed applications in the current user profile.
     * Inside the Work Profile, includes hidden/frozen and disabled system packages.
     */
    fun listLocalApps(includeHiddenAndDisabled: Boolean): List<AppEntry> {
        val flagMask = if (includeHiddenAndDisabled) {
            PackageManager.MATCH_UNINSTALLED_PACKAGES or
                PackageManager.MATCH_DISABLED_COMPONENTS
        } else {
            0
        }

        val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledApplications(
                PackageManager.ApplicationInfoFlags.of(flagMask.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstalledApplications(flagMask)
        }

        val launchablePackages = queryLaunchablePackages()

        return installed.mapNotNull { info ->
            val isHidden = if (isProfileOwner) {
                runCatching { dpm.isApplicationHidden(adminComponent, info.packageName) }
                    .getOrDefault(false)
            } else {
                false
            }
            if (includeHiddenAndDisabled) {
                val isInstalledFlag = (info.flags and ApplicationInfo.FLAG_INSTALLED) != 0
                if (!isInstalledFlag && !isHidden) return@mapNotNull null
            }

            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isSelf = info.packageName == context.packageName
            val label = runCatching { info.loadLabel(packageManager).toString() }
                .getOrDefault(info.packageName)
                .ifBlank { info.packageName }

            AppEntry(
                packageName = info.packageName,
                label = label,
                isSystemApp = isSystem,
                isInstalledInWork = isProfileOwner,
                isFrozen = isHidden,
                isLaunchable = info.packageName in launchablePackages,
                isSelf = isSelf
            )
        }.distinctBy { it.packageName }
    }

    /**
     * Lists preinstalled system apps that exist on the OS partition but are NOT yet
     * enabled inside the Work Profile (e.g. after provisioning with
     * EXTRA_PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED = false).
     */
    fun listAvailableSystemApps(): List<AppEntry> {
        if (!isProfileOwner) return emptyList()
        val flagMask = PackageManager.MATCH_UNINSTALLED_PACKAGES or
            PackageManager.MATCH_DISABLED_COMPONENTS
        val allPackages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledApplications(
                PackageManager.ApplicationInfoFlags.of(flagMask.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstalledApplications(flagMask)
        }

        val allLaunchablePackages = queryLaunchablePackages(includeUninstalled = true)
        val alwaysInclude = setOf(
            "com.android.vending",
            "com.google.android.gms",
            "com.android.chrome"
        )

        return allPackages.mapNotNull { info ->
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isInstalledFlag = (info.flags and ApplicationInfo.FLAG_INSTALLED) != 0
            if (!isSystem || isInstalledFlag) return@mapNotNull null

            val pkg = info.packageName
            if (pkg.contains(".overlay") || pkg.contains(".auto_generated_rro")) {
                return@mapNotNull null
            }
            val launchable = pkg in allLaunchablePackages
            if (!launchable && pkg !in alwaysInclude) {
                return@mapNotNull null
            }

            val isHidden = runCatching {
                dpm.isApplicationHidden(adminComponent, pkg)
            }.getOrDefault(false)
            if (isHidden) return@mapNotNull null

            val label = runCatching { info.loadLabel(packageManager).toString() }
                .getOrDefault(pkg)
                .ifBlank { pkg }

            AppEntry(
                packageName = pkg,
                label = label,
                isSystemApp = true,
                isInstalledInWork = false,
                isFrozen = false,
                isLaunchable = launchable,
                isSelf = pkg == context.packageName
            )
        }.distinctBy { it.packageName }
            .sortedWith(compareByDescending<AppEntry> { it.isLaunchable }.thenBy { it.label.lowercase() }.thenBy { it.packageName })
    }

    /**
     * Installs an arbitrary standalone APK file stream into the Work Profile using PackageInstaller.
     * PackageInstaller reads the package name straight from the APK manifest.
     */
    suspend fun installApkFromDescriptor(apkDescriptor: ParcelFileDescriptor): Result<String> {
        if (!isProfileOwner) {
            runCatching { apkDescriptor.close() }
            return Result.failure(SecurityException("Only the Work Profile owner can install APKs"))
        }
        return apkInstaller.installFromFileDescriptors(
            packageName = null,
            apkDescriptors = listOf(apkDescriptor)
        ).map { "Installed APK into Work Space" }
    }

    /**
     * Copies a user-selected file or photo into Work Space MediaStore (Pictures/Isolate or Download/Isolate).
     */
    fun copyFileToWork(
        displayName: String?,
        mimeType: String?,
        descriptor: ParcelFileDescriptor
    ): Result<String> {
        if (!isProfileOwner) {
            runCatching { descriptor.close() }
            return Result.failure(SecurityException("Only the Work Profile owner can import files"))
        }
        return io.github.isolate.data.WorkProfileFileImporter.importDescriptor(
            context = context,
            rawFileName = displayName,
            rawMimeType = mimeType,
            descriptor = descriptor
        )
    }

    private fun queryLaunchablePackages(includeUninstalled: Boolean = false): Set<String> {
        val flagMask = if (includeUninstalled) {
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        } else {
            PackageManager.MATCH_DISABLED_COMPONENTS
        }
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                mainIntent,
                PackageManager.ResolveInfoFlags.of(flagMask.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(mainIntent, flagMask)
        }
        return matches.mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    /**
     * Clones or enables a package inside the Work Profile:
     * 1. If already present and frozen, simply unfreezes it.
     * 2. System app -> [DevicePolicyManager.enableSystemApp].
     * 3. User app (API 28+) -> [DevicePolicyManager.installExistingPackage].
     * 4. Fallback (API 26-27 or ROM returning false) -> stream APK descriptors via [ApkSessionInstaller].
     */
    suspend fun cloneOrEnableApp(
        packageName: String,
        isSystemHint: Boolean,
        apkDescriptors: List<ParcelFileDescriptor> = emptyList()
    ): Result<String> {
        if (!isProfileOwner) {
            apkDescriptors.forEach { runCatching { it.close() } }
            return Result.failure(SecurityException("Only the Work Profile owner can clone apps"))
        }

        // If already installed but frozen/hidden, unfreeze directly.
        if (isPackageHidden(packageName)) {
            val unfreeze = setAppFrozen(packageName, false)
            apkDescriptors.forEach { runCatching { it.close() } }
            return unfreeze.map { "Unfroze $packageName in Work Space" }
        }

        val strategy = IsolateRules.chooseCloneStrategy(isSystemHint, Build.VERSION.SDK_INT)
        return when (strategy) {
            CloneStrategy.ENABLE_SYSTEM_APP -> {
                val enabled = runCatching {
                    dpm.enableSystemApp(adminComponent, packageName)
                }
                if (enabled.isSuccess) {
                    apkDescriptors.forEach { runCatching { it.close() } }
                    Result.success("Enabled system app $packageName in Work Space")
                } else {
                    tryExistingOrStream(packageName, apkDescriptors, enabled.exceptionOrNull())
                }
            }
            CloneStrategy.INSTALL_EXISTING_PACKAGE -> {
                tryExistingOrStream(packageName, apkDescriptors, null)
            }
            CloneStrategy.PACKAGE_INSTALLER_STREAM -> {
                apkInstaller.installFromFileDescriptors(packageName, apkDescriptors)
                    .map { "Installed $packageName via PackageInstaller" }
            }
        }
    }

    private suspend fun tryExistingOrStream(
        packageName: String,
        apkDescriptors: List<ParcelFileDescriptor>,
        priorError: Throwable?
    ): Result<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val affiliated = runCatching { dpm.isAffiliatedUser }.getOrDefault(false)
            if (affiliated) {
                val installed = runCatching {
                    dpm.installExistingPackage(adminComponent, packageName)
                }.getOrDefault(false)
                if (installed) {
                    apkDescriptors.forEach { runCatching { it.close() } }
                    return Result.success("Cloned $packageName into Work Space")
                }
            }
        }

        if (apkDescriptors.isNotEmpty()) {
            return apkInstaller.installFromFileDescriptors(packageName, apkDescriptors)
                .map { "Installed $packageName into Work Space" }
        }

        return Result.failure(
            priorError ?: IllegalStateException(
                "Streaming APK required for $packageName on unaffiliated Work Profiles."
            )
        )
    }

    fun isPackageHidden(packageName: String): Boolean {
        if (!isProfileOwner) return false
        return runCatching { dpm.isApplicationHidden(adminComponent, packageName) }
            .getOrDefault(false)
    }

    fun setAppFrozen(packageName: String, frozen: Boolean): Result<Unit> {
        if (!isProfileOwner) {
            return Result.failure(SecurityException("Not running as Profile Owner"))
        }
        if (!IsolateRules.canFreezePackage(packageName, context.packageName)) {
            return Result.failure(IllegalArgumentException("Cannot freeze Isolate itself"))
        }
        return runCatching {
            val changed = dpm.setApplicationHidden(adminComponent, packageName, frozen)
            if (!changed) {
                error("Android refused to ${if (frozen) "freeze" else "unfreeze"} $packageName")
            }
        }
    }

    suspend fun removeWorkApp(packageName: String, isSystemApp: Boolean): Result<String> {
        if (!isProfileOwner) {
            return Result.failure(SecurityException("Not running as Profile Owner"))
        }
        if (!IsolateRules.canFreezePackage(packageName, context.packageName)) {
            return Result.failure(IllegalArgumentException("Cannot remove Isolate from its own profile"))
        }
        return if (isSystemApp) {
            setAppFrozen(packageName, true).map {
                "Disabled and hidden system app $packageName"
            }
        } else {
            apkInstaller.uninstall(packageName).map {
                "Uninstalled $packageName from Work Space"
            }
        }
    }

    fun launchAppInCurrentProfile(packageName: String): Result<Unit> {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
            ?: return Result.failure(IllegalStateException("$packageName has no launchable activity"))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }
    }

    fun launchAppInWorkProfileFromPersonal(packageName: String): Result<Unit> {
        val workUser = findWorkUserHandle()
            ?: return Result.failure(IllegalStateException("Work Space profile not found"))
        val manager = launcherApps
            ?: return Result.failure(IllegalStateException("LauncherApps unavailable"))
        val activities = runCatching { manager.getActivityList(packageName, workUser) }
            .getOrDefault(emptyList())
        val first = activities.firstOrNull()
            ?: return Result.failure(
                IllegalStateException("$packageName is frozen or has no launcher activity in Work Space")
            )
        return runCatching {
            manager.startMainActivity(first.componentName, workUser, null, null)
        }
    }

    /**
     * Permanently destroys the Work Profile.
     *
     * Guarded by an explicit isProfileOwner check so it can NEVER execute as a Device Owner
     * wipe on the personal device.
     */
    fun destroyWorkProfile(): Result<Unit> {
        if (!isProfileOwner) {
            return Result.failure(
                SecurityException("Refused wipeData: caller is not the Work Profile owner")
            )
        }
        return runCatching {
            dpm.wipeData(0)
        }
    }

    private inline fun runAsOwner(block: () -> Unit): Result<Unit> {
        if (!isProfileOwner) {
            return Result.failure(SecurityException("Not running as Profile Owner"))
        }
        return runCatching(block)
    }

    companion object {
        const val ACTION_WORK_IPC_BRIDGE = "io.github.isolate.action.WORK_IPC_BRIDGE"

        @Volatile
        private var bridgeConfiguredInProcess = false

        @Volatile
        var lastBridgeSetupDiagnostic: String = ""
            private set
    }
}
