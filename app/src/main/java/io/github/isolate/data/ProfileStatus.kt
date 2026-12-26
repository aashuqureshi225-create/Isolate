package io.github.isolate.data

enum class ProfileState(val badgeLabel: String) {
    CHECKING("Checking Status"),
    NOT_SET_UP("Not Set Up Yet"),
    ACTIVE("Profile Active"),
    PAUSED("Profile Paused"),
    OTHER_PROFILE_EXISTS("Another Profile Exists"),
    UNSUPPORTED("Unsupported Device")
}

data class ProfileStatusInfo(
    val state: ProfileState = ProfileState.CHECKING,
    val isRunningInWorkProfile: Boolean = false,
    val isQuietModeEnabled: Boolean = false,
    val isProvisioningAllowed: Boolean = false,
    val hasManagedUsersFeature: Boolean = true,
    val bridgeConnected: Boolean = false,
    val totalWorkApps: Int = 0,
    val frozenWorkApps: Int = 0,
    val detailMessage: String = "",
    val bridgeDiagnostic: String = "",
    val isolationPolicy: IsolationPolicyState = IsolationPolicyState()
)
