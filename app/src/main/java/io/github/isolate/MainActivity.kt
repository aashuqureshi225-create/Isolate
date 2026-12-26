package io.github.isolate

import android.app.Activity
import android.content.ActivityNotFoundException
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.isolate.admin.MyDeviceAdminReceiver
import io.github.isolate.ui.MainViewModel
import io.github.isolate.ui.screens.IsolateScreen
import io.github.isolate.ui.theme.IsolateTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var lastAutoRefreshMs: Long = 0L

    private val provisioningLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.notifyMessage("Work Space created. Finalizing isolation policies…")
        } else {
            viewModel.notifyMessage("Work Space setup cancelled.")
        }
        lastAutoRefreshMs = SystemClock.elapsedRealtime()
        viewModel.refresh()
    }

    private val apkPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.installApkFromUri(uri)
        }
    }

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.copyFilesToWork(uris)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        viewModel.repository.attachActivity(this)

        if (intent?.getBooleanExtra(MyDeviceAdminReceiver.EXTRA_FROM_PROVISIONING, false) == true) {
            viewModel.notifyMessage("Work Space active with strict isolation enabled.")
        }

        setContent {
            IsolateTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(Unit) {
                    viewModel.messages.collect { message ->
                        snackbarHostState.showSnackbar(message)
                    }
                }

                IsolateScreen(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    onCreateWorkProfile = ::launchWorkProfileProvisioning,
                    onRefresh = {
                        lastAutoRefreshMs = SystemClock.elapsedRealtime()
                        viewModel.refresh()
                    },
                    onTabSelected = viewModel::selectTab,
                    onSearchChanged = viewModel::updateSearchQuery,
                    onFilterSelected = viewModel::selectFilter,
                    onToggleShowNonLaunchable = viewModel::toggleShowNonLaunchable,
                    onOpenAddAppsSheet = viewModel::setAddAppsSheetVisible,
                    onTogglePackageSelection = viewModel::togglePackageSelection,
                    onCloneSelectedApps = viewModel::cloneSelectedApps,
                    onPickApkFile = ::launchApkPicker,
                    onPickFilesToCopy = ::launchFilePicker,
                    onOpenIsolationSheet = viewModel::setIsolationSheetVisible,
                    onRequestDeleteDialog = viewModel::setDeleteDialogVisible,
                    onConfirmDeleteProfile = viewModel::deleteWorkProfile,
                    onTogglePolicy = viewModel::updatePolicy,
                    onFreezeAll = viewModel::freezeOrUnfreezeAll,
                    onCloneOrUnfreeze = viewModel::cloneOrUnfreezeApp,
                    onToggleAppFrozen = viewModel::toggleAppFrozen,
                    onLaunchWorkApp = viewModel::launchWorkApp,
                    onRequestRemoveApp = viewModel::requestRemoveApp,
                    onConfirmRemoveApp = viewModel::confirmRemovePendingApp,
                    onOpenOtherProfile = viewModel::openOtherProfile,
                    onTryResume = viewModel::tryResumePausedProfile
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.repository.attachActivity(this)
        // Throttle automatic refresh so the invisible WorkProfileBridgeActivity trampoline
        // returning immediately does not trigger a pause/resume reconnect loop.
        val now = SystemClock.elapsedRealtime()
        if (now - lastAutoRefreshMs > RESUME_REFRESH_DEBOUNCE_MS) {
            lastAutoRefreshMs = now
            viewModel.refresh()
        }
    }

    override fun onDestroy() {
        viewModel.repository.detachActivity(this)
        super.onDestroy()
    }

    private fun launchWorkProfileProvisioning() {
        val status = viewModel.uiState.value.status
        if (!status.hasManagedUsersFeature) {
            viewModel.notifyMessage("This device does not support Android Work Profiles.")
            return
        }
        if (!status.isProvisioningAllowed) {
            viewModel.notifyMessage(status.detailMessage)
            return
        }
        try {
            provisioningLauncher.launch(viewModel.buildProvisioningIntent())
        } catch (e: ActivityNotFoundException) {
            viewModel.notifyMessage("System managed-profile provisioner is unavailable on this ROM.")
        } catch (e: SecurityException) {
            viewModel.notifyMessage("Provisioning blocked by device policy.")
        }
    }

    private fun launchApkPicker() {
        try {
            apkPickerLauncher.launch(arrayOf("application/vnd.android.package-archive"))
        } catch (e: ActivityNotFoundException) {
            viewModel.notifyMessage("No file picker available to select an APK file.")
        }
    }

    private fun launchFilePicker() {
        try {
            filePickerLauncher.launch(arrayOf("*/*"))
        } catch (e: ActivityNotFoundException) {
            viewModel.notifyMessage("No file picker available on this device.")
        }
    }

    companion object {
        private const val RESUME_REFRESH_DEBOUNCE_MS = 2_500L
    }
}
