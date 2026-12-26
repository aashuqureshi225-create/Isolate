package io.github.isolate.data

enum class ProfileTab {
    PERSONAL,
    WORK
}

enum class AppFilter {
    ALL,
    USER,
    SYSTEM,
    FROZEN
}

enum class CloneStrategy {
    ENABLE_SYSTEM_APP,
    INSTALL_EXISTING_PACKAGE,
    PACKAGE_INSTALLER_STREAM
}

/**
 * Pure, framework-independent rules for app filtering, clone strategy selection,
 * status resolution, and destructive wipe confirmation.
 */
object IsolateRules {

    const val WIPE_CONFIRMATION_WORD = "DELETE"

    fun filterApps(
        apps: List<AppEntry>,
        query: String,
        filter: AppFilter,
        showNonLaunchable: Boolean = false
    ): List<AppEntry> {
        val trimmed = query.trim().lowercase()
        return apps
            .asSequence()
            .filter { app ->
                if (!showNonLaunchable && trimmed.isEmpty() && !app.isLaunchable && !app.isFrozen) {
                    false
                } else {
                    true
                }
            }
            .filter { app ->
                when (filter) {
                    AppFilter.ALL -> true
                    AppFilter.USER -> !app.isSystemApp
                    AppFilter.SYSTEM -> app.isSystemApp
                    AppFilter.FROZEN -> app.isFrozen
                }
            }
            .filter { app ->
                trimmed.isEmpty() ||
                    app.label.lowercase().contains(trimmed) ||
                    app.packageName.lowercase().contains(trimmed)
            }
            .sortedWith(
                compareByDescending<AppEntry> { it.isInstalledInWork && !it.isFrozen }
                    .thenBy { it.label.lowercase() }
                    .thenBy { it.packageName }
            )
            .toList()
    }

    fun chooseCloneStrategy(
        isSystemApp: Boolean,
        sdkInt: Int
    ): CloneStrategy {
        return when {
            isSystemApp -> CloneStrategy.ENABLE_SYSTEM_APP
            sdkInt >= 28 -> CloneStrategy.INSTALL_EXISTING_PACKAGE
            else -> CloneStrategy.PACKAGE_INSTALLER_STREAM
        }
    }

    fun resolveProfileState(
        isProfileOwner: Boolean,
        hasManagedUsersFeature: Boolean,
        isProvisioningAllowed: Boolean,
        hasOtherProfile: Boolean,
        isIsolateInstalledInOtherProfile: Boolean,
        isQuietModeEnabled: Boolean,
        isWorkUserRunning: Boolean
    ): ProfileState {
        if (isProfileOwner) {
            return if (isQuietModeEnabled) ProfileState.PAUSED else ProfileState.ACTIVE
        }
        if (!hasManagedUsersFeature) {
            return ProfileState.UNSUPPORTED
        }
        if (isIsolateInstalledInOtherProfile) {
            return if (isQuietModeEnabled || !isWorkUserRunning) {
                ProfileState.PAUSED
            } else {
                ProfileState.ACTIVE
            }
        }
        if (hasOtherProfile && !isProvisioningAllowed) {
            return ProfileState.OTHER_PROFILE_EXISTS
        }
        if (!isProvisioningAllowed) {
            return ProfileState.UNSUPPORTED
        }
        return ProfileState.NOT_SET_UP
    }

    fun isWipeConfirmed(input: String): Boolean {
        return input.trim() == WIPE_CONFIRMATION_WORD
    }

    fun canFreezePackage(targetPackage: String, selfPackage: String): Boolean {
        return targetPackage.isNotBlank() && targetPackage != selfPackage
    }
}
