package io.github.isolate.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.isolate.R
import io.github.isolate.data.AppEntry
import io.github.isolate.data.AppFilter
import io.github.isolate.data.ProfileState
import io.github.isolate.data.ProfileTab
import io.github.isolate.ui.MainUiState
import io.github.isolate.ui.components.AddAppsSheet
import io.github.isolate.ui.components.AmbientBlackBackdrop
import io.github.isolate.ui.components.DeleteProfileDialog
import io.github.isolate.ui.components.GlassCard
import io.github.isolate.ui.components.GlassIconButton
import io.github.isolate.ui.components.GlassPillChip
import io.github.isolate.ui.components.IsolationSheet
import io.github.isolate.ui.components.PersonalAppRow
import io.github.isolate.ui.components.RemoveWorkAppDialog
import io.github.isolate.ui.components.SegmentedProfileTabs
import io.github.isolate.ui.components.StatusCard
import io.github.isolate.ui.components.WorkAppRow
import io.github.isolate.ui.theme.GlassBorderStrong
import io.github.isolate.ui.theme.ObsidianSurface
import io.github.isolate.ui.theme.PureBlack
import io.github.isolate.ui.theme.TextPrimary
import io.github.isolate.ui.theme.TextSecondary
import io.github.isolate.ui.theme.TextTertiary

@Composable
fun IsolateScreen(
    uiState: MainUiState,
    snackbarHostState: SnackbarHostState,
    onCreateWorkProfile: () -> Unit,
    onRefresh: () -> Unit,
    onTabSelected: (ProfileTab) -> Unit,
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (AppFilter) -> Unit,
    onToggleShowNonLaunchable: () -> Unit,
    onOpenAddAppsSheet: (Boolean) -> Unit,
    onTogglePackageSelection: (String) -> Unit,
    onCloneSelectedApps: (List<AppEntry>) -> Unit,
    onPickApkFile: () -> Unit,
    onPickFilesToCopy: () -> Unit,
    onOpenIsolationSheet: (Boolean) -> Unit,
    onRequestDeleteDialog: (Boolean) -> Unit,
    onConfirmDeleteProfile: () -> Unit,
    onTogglePolicy: (String, Boolean) -> Unit,
    onFreezeAll: (Boolean) -> Unit,
    onCloneOrUnfreeze: (AppEntry) -> Unit,
    onToggleAppFrozen: (AppEntry, Boolean) -> Unit,
    onLaunchWorkApp: (AppEntry) -> Unit,
    onRequestRemoveApp: (AppEntry?) -> Unit,
    onConfirmRemoveApp: () -> Unit,
    onOpenOtherProfile: () -> Unit,
    onTryResume: () -> Unit
) {
    AmbientBlackBackdrop {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            floatingActionButton = {
                if (uiState.status.state == ProfileState.ACTIVE) {
                    ExtendedFloatingActionButton(
                        onClick = { onOpenAddAppsSheet(true) },
                        shape = CircleShape,
                        containerColor = TextPrimary,
                        contentColor = PureBlack,
                        modifier = Modifier.navigationBarsPadding(),
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_plus),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = {
                            Text(
                                text = "Add Apps",
                                style = MaterialTheme.typography.labelMedium,
                                color = PureBlack
                            )
                        }
                    )
                }
            },
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(16.dp),
                        containerColor = ObsidianSurface,
                        contentColor = TextPrimary
                    )
                }
            }
        ) { innerPadding ->
            val currentList = if (uiState.selectedTab == ProfileTab.PERSONAL) {
                uiState.visiblePersonalApps
            } else {
                uiState.visibleWorkApps
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 92.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "header") {
                    IsolateHeader(
                        isWorkOwner = uiState.status.isRunningInWorkProfile,
                        onRefresh = onRefresh,
                        onOpenIsolation = { onOpenIsolationSheet(true) }
                    )
                }

                item(key = "status_card") {
                    StatusCard(
                        status = uiState.status,
                        allFrozen = uiState.allWorkAppsFrozen,
                        isBusy = uiState.isBulkBusy,
                        onCreateWorkProfile = onCreateWorkProfile,
                        onOpenIsolationSheet = { onOpenIsolationSheet(true) },
                        onFreezeToggleAll = onFreezeAll,
                        onOpenOtherProfile = onOpenOtherProfile,
                        onTryResume = onTryResume
                    )
                }

                item(key = "tabs") {
                    Spacer(modifier = Modifier.height(2.dp))
                    SegmentedProfileTabs(
                        selectedTab = uiState.selectedTab,
                        workCount = uiState.status.totalWorkApps,
                        onTabSelected = onTabSelected
                    )
                }

                item(key = "search_and_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassSearchBar(
                            query = uiState.searchQuery,
                            placeholder = if (uiState.selectedTab == ProfileTab.PERSONAL) {
                                "Search personal apps to clone…"
                            } else {
                                "Search isolated Work Space apps…"
                            },
                            onQueryChange = onSearchChanged
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassPillChip(
                                text = "All",
                                selected = uiState.selectedFilter == AppFilter.ALL,
                                onClick = { onFilterSelected(AppFilter.ALL) }
                            )
                            GlassPillChip(
                                text = "User",
                                selected = uiState.selectedFilter == AppFilter.USER,
                                onClick = { onFilterSelected(AppFilter.USER) }
                            )
                            GlassPillChip(
                                text = "System",
                                selected = uiState.selectedFilter == AppFilter.SYSTEM,
                                onClick = { onFilterSelected(AppFilter.SYSTEM) }
                            )
                            if (uiState.selectedTab == ProfileTab.WORK) {
                                GlassPillChip(
                                    text = "Paused",
                                    selected = uiState.selectedFilter == AppFilter.FROZEN,
                                    onClick = { onFilterSelected(AppFilter.FROZEN) }
                                )
                            }
                            GlassPillChip(
                                text = "Background",
                                selected = uiState.showNonLaunchable,
                                onClick = onToggleShowNonLaunchable
                            )
                        }
                    }
                }

                when {
                    uiState.isLoading && currentList.isEmpty() -> {
                        item(key = "loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    uiState.selectedTab == ProfileTab.PERSONAL && uiState.status.isRunningInWorkProfile -> {
                        item(key = "personal_hidden_notice") {
                            EmptyStateCard(
                                iconRes = R.drawable.ic_lock,
                                title = "Personal Profile Is Isolated",
                                message = "By design, the Work Profile cannot read your personal apps, files, contacts, or Google account. Open Isolate on your Personal tab to clone installed user apps, or tap \"+ Add Apps\" below to enable system apps or install an .apk file.",
                                actionLabel = "Open Personal Isolate",
                                onAction = onOpenOtherProfile
                            )
                        }
                    }

                    uiState.selectedTab == ProfileTab.WORK && uiState.status.state != ProfileState.ACTIVE -> {
                        item(key = "work_unavailable") {
                            EmptyStateCard(
                                iconRes = R.drawable.ic_briefcase,
                                title = uiState.status.state.badgeLabel,
                                message = uiState.status.detailMessage,
                                actionLabel = if (uiState.status.state == ProfileState.NOT_SET_UP) {
                                    "Create Work Profile"
                                } else {
                                    null
                                },
                                onAction = onCreateWorkProfile
                            )
                        }
                    }

                    uiState.selectedTab == ProfileTab.WORK && !uiState.status.bridgeConnected -> {
                        item(key = "bridge_needed") {
                            EmptyStateCard(
                                iconRes = R.drawable.ic_shield,
                                title = "Activate Work Bridge",
                                message = "Open Isolate inside your Work tab once to finish enabling the one-way management bridge.",
                                actionLabel = "Open Work Isolate",
                                onAction = onOpenOtherProfile
                            )
                        }
                    }

                    currentList.isEmpty() -> {
                        item(key = "empty") {
                            val canAdd = uiState.status.state == ProfileState.ACTIVE
                            EmptyStateCard(
                                iconRes = if (uiState.selectedTab == ProfileTab.WORK && canAdd) {
                                    R.drawable.ic_plus
                                } else {
                                    R.drawable.ic_search
                                },
                                title = if (uiState.searchQuery.isNotBlank()) {
                                    "No Matching Apps"
                                } else {
                                    "No Apps Added Yet"
                                },
                                message = if (uiState.searchQuery.isNotBlank()) {
                                    "No apps match \"${uiState.searchQuery}\". Try toggling Background to include system services."
                                } else {
                                    "Add installed apps (Play Store, browser, WhatsApp, company apps) or install a standalone .apk file inside Work Space."
                                },
                                actionLabel = if (canAdd && uiState.searchQuery.isBlank()) "Add Apps" else null,
                                onAction = { onOpenAddAppsSheet(true) }
                            )
                        }
                    }

                    uiState.selectedTab == ProfileTab.PERSONAL -> {
                        items(
                            items = currentList,
                            key = { "personal_${it.packageName}" }
                        ) { app ->
                            PersonalAppRow(
                                app = app,
                                canClone = uiState.status.state == ProfileState.ACTIVE,
                                isBusy = uiState.busyPackage == app.packageName,
                                onCloneOrUnfreeze = { onCloneOrUnfreeze(app) },
                                onOpenInWork = { onLaunchWorkApp(app) }
                            )
                        }
                    }

                    else -> {
                        items(
                            items = currentList,
                            key = { "work_${it.packageName}" }
                        ) { app ->
                            WorkAppRow(
                                app = app,
                                isBusy = uiState.busyPackage == app.packageName,
                                preferWorkBadge = !uiState.status.isRunningInWorkProfile && !app.isFrozen,
                                onLaunch = { onLaunchWorkApp(app) },
                                onToggleFrozen = { frozen -> onToggleAppFrozen(app, frozen) },
                                onRequestRemove = { onRequestRemoveApp(app) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.showAddAppsSheet) {
        AddAppsSheet(
            isRunningInWorkProfile = uiState.status.isRunningInWorkProfile,
            personalApps = uiState.personalApps,
            availableSystemApps = uiState.availableSystemApps,
            selectedPackages = uiState.selectedPackagesToClone,
            isBusy = uiState.isBulkBusy,
            onToggleSelect = onTogglePackageSelection,
            onCloneSelected = onCloneSelectedApps,
            onPickApkFile = onPickApkFile,
            onPickFilesToCopy = onPickFilesToCopy,
            onOpenPersonalIsolate = {
                onOpenAddAppsSheet(false)
                onOpenOtherProfile()
            },
            onDismiss = { onOpenAddAppsSheet(false) }
        )
    }

    if (uiState.showIsolationSheet) {
        IsolationSheet(
            policy = uiState.status.isolationPolicy,
            bridgeDiagnostic = uiState.status.bridgeDiagnostic,
            controlsEnabled = uiState.status.state == ProfileState.ACTIVE && uiState.status.bridgeConnected,
            onTogglePolicy = onTogglePolicy,
            onRequestDeleteProfile = { onRequestDeleteDialog(true) },
            onDismiss = { onOpenIsolationSheet(false) }
        )
    }

    if (uiState.showDeleteDialog) {
        DeleteProfileDialog(
            onConfirmDelete = onConfirmDeleteProfile,
            onDismiss = { onRequestDeleteDialog(false) }
        )
    }

    val pendingRemove = uiState.pendingRemoveApp
    if (pendingRemove != null) {
        RemoveWorkAppDialog(
            app = pendingRemove,
            onConfirm = onConfirmRemoveApp,
            onDismiss = { onRequestRemoveApp(null) }
        )
    }
}

@Composable
private fun IsolateHeader(
    isWorkOwner: Boolean,
    onRefresh: () -> Unit,
    onOpenIsolation: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = "Isolate",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Text(
                text = if (isWorkOwner) {
                    "Managed Work Space · Profile Owner"
                } else {
                    "Privacy-Isolated Work Profile Manager"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassIconButton(
                iconRes = R.drawable.ic_refresh,
                contentDescription = "Refresh status and apps",
                onClick = onRefresh
            )
            GlassIconButton(
                iconRes = R.drawable.ic_shield,
                contentDescription = "Isolation controls",
                onClick = onOpenIsolation
            )
        }
    }
}

@Composable
private fun GlassSearchBar(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit
) {
    GlassCard(
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_search),
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextTertiary
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                    cursorBrush = SolidColor(TextPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(20.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Clear search",
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    iconRes: Int,
    title: String,
    message: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onAction,
                    shape = CircleShape,
                    border = BorderStroke(0.5.dp, GlassBorderStrong),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TextPrimary,
                        contentColor = PureBlack
                    )
                ) {
                    Text(text = actionLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
