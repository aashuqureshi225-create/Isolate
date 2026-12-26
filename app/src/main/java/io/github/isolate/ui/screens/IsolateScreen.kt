package io.github.isolate.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
    onRepairBridge: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onDismissInstallError: () -> Unit,
    onTryResume: () -> Unit,
    onNotify: (String) -> Unit
) {
    val isWorkOwner = uiState.status.isRunningInWorkProfile
    val currentList = if (uiState.selectedTab == ProfileTab.PERSONAL) {
        if (isWorkOwner) uiState.visibleAvailableSystemApps else uiState.visibleAddApps
    } else {
        uiState.visibleWorkApps
    }
    val showSearch = uiState.selectedTab == ProfileTab.PERSONAL ||
        uiState.workApps.count { !it.isSelf && (it.isLaunchable || it.isFrozen) } >= 5 ||
        uiState.searchQuery.isNotEmpty()

    AmbientBlackBackdrop {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 4.dp),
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
                                text = if (isWorkOwner) "Work Space" else "Personal",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextTertiary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassIconButton(
                                iconRes = R.drawable.ic_refresh,
                                contentDescription = "Refresh",
                                onClick = onRefresh
                            )
                            GlassIconButton(
                                iconRes = R.drawable.ic_shield,
                                contentDescription = "Privacy & Settings",
                                onClick = { onOpenIsolationSheet(true) }
                            )
                        }
                    }
                }

                item(key = "status_card") {
                    StatusCard(
                        status = uiState.status,
                        allFrozen = uiState.allWorkAppsFrozen,
                        isBusy = uiState.isBulkBusy,
                        onCreateWorkProfile = onCreateWorkProfile,
                        onFreezeToggleAll = onFreezeAll,
                        onOpenOtherProfile = onOpenOtherProfile,
                        onRetryConnect = onRefresh,
                        onTryResume = onTryResume,
                        onCopyDiagnostic = { onNotify("Connection details copied") }
                    )
                }

                if (uiState.status.state == ProfileState.ACTIVE) {
                    item(key = "tabs") {
                        Spacer(modifier = Modifier.height(2.dp))
                        SegmentedProfileTabs(
                            selectedTab = uiState.selectedTab,
                            workCount = uiState.status.totalWorkApps,
                            onTabSelected = onTabSelected
                        )
                    }
                }

                if (uiState.status.state == ProfileState.ACTIVE && uiState.selectedTab == ProfileTab.PERSONAL) {
                    item(key = "add_controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onPickApkFile,
                                    enabled = !uiState.isBulkBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    border = BorderStroke(0.5.dp, GlassBorderStrong.copy(alpha = 0.25f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_plus),
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Install .apk", style = MaterialTheme.typography.labelMedium)
                                }

                                OutlinedButton(
                                    onClick = onPickFilesToCopy,
                                    enabled = !uiState.isBulkBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    border = BorderStroke(0.5.dp, GlassBorderStrong.copy(alpha = 0.25f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_open),
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Copy File", style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            if (isWorkOwner) {
                                GlassCard(
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(14.dp)
                                ) {
                                    Text(
                                        text = "To copy your installed apps (like Mandi ERP) or personal files, open the Personal Isolate app.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Button(
                                        onClick = onOpenOtherProfile,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = TextPrimary,
                                            contentColor = PureBlack
                                        ),
                                        modifier = Modifier.height(38.dp)
                                    ) {
                                        Text(
                                            text = "Open Personal Isolate",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = PureBlack
                                        )
                                    }
                                }
                            }

                            if (!isWorkOwner) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassPillChip(
                                        text = "My Apps",
                                        selected = uiState.selectedFilter != AppFilter.SYSTEM,
                                        onClick = { onFilterSelected(AppFilter.USER) }
                                    )
                                    GlassPillChip(
                                        text = "System",
                                        selected = uiState.selectedFilter == AppFilter.SYSTEM,
                                        onClick = { onFilterSelected(AppFilter.SYSTEM) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.status.state == ProfileState.ACTIVE && showSearch) {
                    item(key = "search") {
                        SimpleSearchBar(
                            query = uiState.searchQuery,
                            placeholder = if (uiState.selectedTab == ProfileTab.PERSONAL) {
                                "Search apps (e.g. Mandi ERP)…"
                            } else {
                                "Search Work Space…"
                            },
                            onQueryChange = onSearchChanged
                        )
                    }
                }

                when {
                    uiState.status.state != ProfileState.ACTIVE -> Unit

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

                    uiState.selectedTab == ProfileTab.WORK && !uiState.status.bridgeConnected -> {
                        item(key = "work_disconnected") {
                            SimpleEmptyCard(
                                title = "Work Space Not Connected",
                                message = "Tap \"Open Work\" above once, then return here and tap Retry.",
                                actionLabel = "Open Work",
                                onAction = onOpenOtherProfile
                            )
                        }
                    }

                    currentList.isEmpty() -> {
                        item(key = "empty") {
                            if (uiState.selectedTab == ProfileTab.WORK) {
                                SimpleEmptyCard(
                                    title = if (uiState.searchQuery.isNotBlank()) "No Match" else "No Apps Yet",
                                    message = if (uiState.searchQuery.isNotBlank()) {
                                        "No Work app matches \"${uiState.searchQuery}\"."
                                    } else {
                                        "Add your installed apps, Play Store, or an .apk file to get started."
                                    },
                                    actionLabel = if (uiState.searchQuery.isBlank()) "Add Apps" else null,
                                    onAction = { onTabSelected(ProfileTab.PERSONAL) }
                                )
                            } else {
                                SimpleEmptyCard(
                                    title = "No Apps Found",
                                    message = if (isWorkOwner) {
                                        "Use \"Install .apk\" or \"Open Personal Isolate\" above to add your apps."
                                    } else {
                                        "Try switching between My Apps and System, or clear your search."
                                    },
                                    actionLabel = null,
                                    onAction = {}
                                )
                            }
                        }
                    }

                    uiState.selectedTab == ProfileTab.PERSONAL -> {
                        items(
                            items = currentList,
                            key = { "add_${it.packageName}" }
                        ) { app ->
                            PersonalAppRow(
                                app = app,
                                showPackageName = uiState.searchQuery.isNotBlank(),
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
                                preferWorkBadge = !isWorkOwner && !app.isFrozen,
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

    if (uiState.showIsolationSheet) {
        IsolationSheet(
            policy = uiState.status.isolationPolicy,
            bridgeDiagnostic = uiState.status.bridgeDiagnostic,
            isWorkOwner = isWorkOwner,
            controlsEnabled = uiState.status.state == ProfileState.ACTIVE && uiState.status.bridgeConnected,
            onTogglePolicy = onTogglePolicy,
            onRequestDeleteProfile = { onRequestDeleteDialog(true) },
            onRepairBridge = onRepairBridge,
            onOpenUnknownSources = onOpenUnknownSources,
            onCopyDiagnostic = { onNotify("Connection details copied") },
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

    val errorMessage = uiState.installErrorMessage
    if (errorMessage != null) {
        io.github.isolate.ui.components.InstallErrorDialog(
            title = uiState.installErrorTitle ?: "Could not add app",
            message = errorMessage,
            offerOpenWork = uiState.installErrorOfferOpenWork,
            onCopy = { onNotify("Error details copied") },
            onOpenWork = onOpenOtherProfile,
            onDismiss = onDismissInstallError
        )
    }
}

@Composable
private fun SimpleSearchBar(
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
                        contentDescription = "Clear",
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SimpleEmptyCard(
    title: String,
    message: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(22.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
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
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onAction,
                    shape = CircleShape,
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
