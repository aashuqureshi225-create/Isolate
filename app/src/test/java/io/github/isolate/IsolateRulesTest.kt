package io.github.isolate

import io.github.isolate.data.AppEntry
import io.github.isolate.data.AppFilter
import io.github.isolate.data.CloneStrategy
import io.github.isolate.data.IsolateRules
import io.github.isolate.data.ProfileState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsolateRulesTest {

    @Test
    fun resolveProfileState_profileOwnerActiveAndPaused() {
        assertEquals(
            ProfileState.ACTIVE,
            IsolateRules.resolveProfileState(
                isProfileOwner = true,
                hasManagedUsersFeature = true,
                isProvisioningAllowed = false,
                hasOtherProfile = false,
                isIsolateInstalledInOtherProfile = false,
                isQuietModeEnabled = false,
                isWorkUserRunning = true
            )
        )
        assertEquals(
            ProfileState.PAUSED,
            IsolateRules.resolveProfileState(
                isProfileOwner = true,
                hasManagedUsersFeature = true,
                isProvisioningAllowed = false,
                hasOtherProfile = false,
                isIsolateInstalledInOtherProfile = false,
                isQuietModeEnabled = true,
                isWorkUserRunning = true
            )
        )
    }

    @Test
    fun resolveProfileState_unsupportedDevice() {
        assertEquals(
            ProfileState.UNSUPPORTED,
            IsolateRules.resolveProfileState(
                isProfileOwner = false,
                hasManagedUsersFeature = false,
                isProvisioningAllowed = false,
                hasOtherProfile = false,
                isIsolateInstalledInOtherProfile = false,
                isQuietModeEnabled = false,
                isWorkUserRunning = false
            )
        )
    }

    @Test
    fun resolveProfileState_otherWorkProfileExists() {
        assertEquals(
            ProfileState.OTHER_PROFILE_EXISTS,
            IsolateRules.resolveProfileState(
                isProfileOwner = false,
                hasManagedUsersFeature = true,
                isProvisioningAllowed = false,
                hasOtherProfile = true,
                isIsolateInstalledInOtherProfile = false,
                isQuietModeEnabled = false,
                isWorkUserRunning = false
            )
        )
    }

    @Test
    fun resolveProfileState_notSetUpEvenIfNonManagedSecondaryProfilePresent() {
        assertEquals(
            ProfileState.NOT_SET_UP,
            IsolateRules.resolveProfileState(
                isProfileOwner = false,
                hasManagedUsersFeature = true,
                isProvisioningAllowed = true,
                hasOtherProfile = true,
                isIsolateInstalledInOtherProfile = false,
                isQuietModeEnabled = false,
                isWorkUserRunning = false
            )
        )
    }

    @Test
    fun resolveProfileState_personalViewingIsolateWorkProfile() {
        assertEquals(
            ProfileState.ACTIVE,
            IsolateRules.resolveProfileState(
                isProfileOwner = false,
                hasManagedUsersFeature = true,
                isProvisioningAllowed = false,
                hasOtherProfile = true,
                isIsolateInstalledInOtherProfile = true,
                isQuietModeEnabled = false,
                isWorkUserRunning = true
            )
        )
        assertEquals(
            ProfileState.PAUSED,
            IsolateRules.resolveProfileState(
                isProfileOwner = false,
                hasManagedUsersFeature = true,
                isProvisioningAllowed = false,
                hasOtherProfile = true,
                isIsolateInstalledInOtherProfile = true,
                isQuietModeEnabled = true,
                isWorkUserRunning = true
            )
        )
    }

    @Test
    fun chooseCloneStrategy_handlesSystemAndApiLevels() {
        assertEquals(
            CloneStrategy.ENABLE_SYSTEM_APP,
            IsolateRules.chooseCloneStrategy(isSystemApp = true, sdkInt = 26)
        )
        assertEquals(
            CloneStrategy.ENABLE_SYSTEM_APP,
            IsolateRules.chooseCloneStrategy(isSystemApp = true, sdkInt = 35)
        )
        assertEquals(
            CloneStrategy.PACKAGE_INSTALLER_STREAM,
            IsolateRules.chooseCloneStrategy(isSystemApp = false, sdkInt = 26)
        )
        assertEquals(
            CloneStrategy.PACKAGE_INSTALLER_STREAM,
            IsolateRules.chooseCloneStrategy(isSystemApp = false, sdkInt = 27)
        )
        assertEquals(
            CloneStrategy.INSTALL_EXISTING_PACKAGE,
            IsolateRules.chooseCloneStrategy(isSystemApp = false, sdkInt = 28)
        )
        assertEquals(
            CloneStrategy.INSTALL_EXISTING_PACKAGE,
            IsolateRules.chooseCloneStrategy(isSystemApp = false, sdkInt = 35)
        )
    }

    @Test
    fun filterApps_respectsFiltersSearchAndSorting() {
        val sample = listOf(
            AppEntry("com.android.vending", "Play Store", isSystemApp = true, isInstalledInWork = true, isFrozen = false, isLaunchable = true),
            AppEntry("org.mozilla.firefox", "Firefox", isSystemApp = false, isInstalledInWork = false, isFrozen = false, isLaunchable = true),
            AppEntry("com.slack", "Slack", isSystemApp = false, isInstalledInWork = true, isFrozen = true, isLaunchable = true),
            AppEntry("com.google.android.gms", "Google Play Services", isSystemApp = true, isInstalledInWork = true, isFrozen = false, isLaunchable = false)
        )

        val defaultList = IsolateRules.filterApps(sample, "", AppFilter.ALL, showNonLaunchable = false)
        assertEquals(listOf("Play Store", "Firefox", "Slack"), defaultList.map { it.label })

        val frozenOnly = IsolateRules.filterApps(sample, "", AppFilter.FROZEN)
        assertEquals(listOf("Slack"), frozenOnly.map { it.label })

        val systemWithBackground = IsolateRules.filterApps(sample, "", AppFilter.SYSTEM, showNonLaunchable = true)
        assertEquals(listOf("Google Play Services", "Play Store"), systemWithBackground.map { it.label })

        val searchHiddenBackground = IsolateRules.filterApps(sample, "gms", AppFilter.ALL, showNonLaunchable = false)
        assertEquals(listOf("Google Play Services"), searchHiddenBackground.map { it.label })
    }

    @Test
    fun safetyGuards_blockSelfFreezeAndRequireExactDeleteWord() {
        assertFalse(IsolateRules.canFreezePackage("io.github.isolate", "io.github.isolate"))
        assertTrue(IsolateRules.canFreezePackage("com.android.chrome", "io.github.isolate"))
        assertFalse(IsolateRules.canFreezePackage("", "io.github.isolate"))

        assertTrue(IsolateRules.isWipeConfirmed("DELETE"))
        assertTrue(IsolateRules.isWipeConfirmed(" DELETE "))
        assertFalse(IsolateRules.isWipeConfirmed("delete"))
        assertFalse(IsolateRules.isWipeConfirmed("DEL"))
        assertFalse(IsolateRules.isWipeConfirmed(""))
    }

    @Test
    fun sanitizeFileName_blocksPathTraversalAndSpecialChars() {
        assertEquals(
            "photo_1.jpg",
            io.github.isolate.data.WorkProfileFileImporter.sanitizeFileName("../../DCIM/photo:1.jpg")
        )
        assertEquals(
            "report (final).pdf",
            io.github.isolate.data.WorkProfileFileImporter.sanitizeFileName("C:\\temp\\report (final).pdf")
        )
        assertTrue(
            io.github.isolate.data.WorkProfileFileImporter.sanitizeFileName("...").startsWith("imported_")
        )
    }
}
