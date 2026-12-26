package io.github.isolate.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.isolate.IsolateApp
import io.github.isolate.data.AppEntry
import io.github.isolate.data.AppFilter
import io.github.isolate.data.AppRepository
import io.github.isolate.data.IsolateRules
import io.github.isolate.data.ProfileState
import io.github.isolate.data.ProfileStatusInfo
import io.github.isolate.data.ProfileTab
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val status: ProfileStatusInfo = ProfileStatusInfo(),
    val selectedTab: ProfileTab = ProfileTab.WORK,
    val searchQuery: String = "",
    // Default to user-installed apps so personal apps like Mandi ERP appear immediately.
    val selectedFilter: AppFilter = AppFilter.USER,
    val personalApps: List<AppEntry> = emptyList(),
    val workApps: List<AppEntry> = emptyList(),
    val availableSystemApps: List<AppEntry> = emptyList(),
    val isLoading: Boolean = true,
    val busyPackage: String? = null,
    val isBulkBusy: Boolean = false,
    val showIsolationSheet: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val pendingRemoveApp: AppEntry? = null,
    val installErrorTitle: String? = null,
    val installErrorMessage: String? = null,
    val installErrorOfferOpenWork: Boolean = false
) {
    val visibleAddApps: List<AppEntry>
        get() {
            val base = personalApps.filter { !it.isSelf }
            val query = searchQuery.trim().lowercase()
            return if (query.isNotEmpty()) {
                // While searching, include both My Apps and System so any app is found in 1 step.
                IsolateRules.filterApps(base, searchQuery, AppFilter.ALL, showNonLaunchable = true)
            } else {
                val filter = if (selectedFilter == AppFilter.SYSTEM) AppFilter.SYSTEM else AppFilter.USER
                IsolateRules.filterApps(base, "", filter, showNonLaunchable = false)
            }
        }

    val visibleAvailableSystemApps: List<AppEntry>
        get() = IsolateRules.filterApps(
            apps = availableSystemApps.filter { !it.isSelf },
            query = searchQuery,
            filter = AppFilter.SYSTEM,
            showNonLaunchable = searchQuery.isNotBlank()
        )

    val visibleWorkApps: List<AppEntry>
        get() = IsolateRules.filterApps(
            apps = workApps.filter { !it.isSelf },
            query = searchQuery,
            filter = AppFilter.ALL,
            showNonLaunchable = false
        )

    val allWorkAppsFrozen: Boolean
        get() {
            val candidates = workApps.filter { !it.isSelf && (it.isLaunchable || it.isFrozen) }
            return candidates.isNotEmpty() && candidates.all { it.isFrozen }
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val repository: AppRepository = (application as IsolateApp).repository

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var didSetInitialTab = false

    fun buildProvisioningIntent(): Intent = repository.buildProvisioningIntent()

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val snapshot = repository.loadSnapshot()
            _uiState.update { current ->
                val tab = if (!didSetInitialTab) {
                    didSetInitialTab = true
                    when {
                        snapshot.status.isRunningInWorkProfile -> ProfileTab.WORK
                        snapshot.status.state == ProfileState.ACTIVE &&
                            snapshot.status.bridgeConnected &&
                            snapshot.status.totalWorkApps == 0 -> ProfileTab.PERSONAL
                        else -> ProfileTab.WORK
                    }
                } else {
                    current.selectedTab
                }
                current.copy(
                    status = snapshot.status,
                    personalApps = snapshot.personalApps,
                    workApps = snapshot.workApps,
                    availableSystemApps = snapshot.availableSystemApps,
                    selectedTab = tab,
                    isLoading = false
                )
            }
        }
    }

    fun selectTab(tab: ProfileTab) {
        _uiState.update { it.copy(selectedTab = tab, searchQuery = "") }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectFilter(filter: AppFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    private fun reportInstallFailure(title: String, err: Throwable) {
        val raw = err.message?.takeIf { it.isNotBlank() }
            ?: "${err.javaClass.simpleName}: (no message)"
        val pendingPrefix = io.github.isolate.installer.ApkSessionInstaller.PENDING_USER_ACTION_PREFIX
        val needsWork = raw.startsWith(pendingPrefix)
        val cleanMsg = if (needsWork) raw.removePrefix(pendingPrefix) else raw
        _uiState.update {
            it.copy(
                installErrorTitle = if (needsWork) "Confirm in Work Space" else title,
                installErrorMessage = cleanMsg,
                installErrorOfferOpenWork = needsWork || cleanMsg.contains("canInstall=false")
            )
        }
    }

    fun dismissInstallError() {
        _uiState.update {
            it.copy(
                installErrorTitle = null,
                installErrorMessage = null,
                installErrorOfferOpenWork = false
            )
        }
    }

    fun installApkFromUri(uri: Uri) {
        val state = _uiState.value.status.state
        if (state != ProfileState.ACTIVE) {
            emitMessage("Create and unpause Work Space before installing an APK.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBulkBusy = true) }
            emitMessage("Installing APK into Work Space…")
            repository.installApkUri(uri).fold(
                onSuccess = { msg -> emitMessage(msg) },
                onFailure = { err -> reportInstallFailure("APK Install Failed", err) }
            )
            _uiState.update { it.copy(isBulkBusy = false) }
            refresh()
        }
    }

    fun copyFilesToWork(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val state = _uiState.value.status.state
        if (state != ProfileState.ACTIVE) {
            emitMessage("Create and unpause Work Space before copying files.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBulkBusy = true) }
            emitMessage("Copying ${uris.size} file(s)…")
            val summary = repository.copyFilesToWork(uris)
            val msg = when {
                summary.failed == 0 -> "Copied ${summary.succeeded} file(s) to Work Space"
                summary.succeeded == 0 -> summary.firstError ?: "Could not copy file(s)"
                else -> "Copied ${summary.succeeded}, ${summary.failed} failed: ${summary.firstError.orEmpty()}"
            }
            emitMessage(msg)
            _uiState.update { it.copy(isBulkBusy = false) }
        }
    }

    fun setIsolationSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showIsolationSheet = visible) }
    }

    fun setDeleteDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showDeleteDialog = visible) }
    }

    fun requestRemoveApp(app: AppEntry?) {
        _uiState.update { it.copy(pendingRemoveApp = app) }
    }

    fun cloneOrUnfreezeApp(app: AppEntry) {
        if (_uiState.value.busyPackage != null) return
        val state = _uiState.value.status.state
        if (state != ProfileState.ACTIVE) {
            emitMessage(
                if (state == ProfileState.PAUSED) "Resume Work Space first."
                else "Create a Work Space before adding apps."
            )
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busyPackage = app.packageName) }
            emitMessage(
                if (app.isInstalledInWork && app.isFrozen) "Resuming ${app.label}…"
                else "Adding ${app.label} to Work Space…"
            )
            val result = if (app.isInstalledInWork && app.isFrozen) {
                repository.setAppFrozen(app.packageName, false)
                    .map { "Resumed ${app.label}" }
            } else {
                repository.cloneAppToWork(app)
            }
            result.fold(
                onSuccess = { msg -> emitMessage(msg) },
                onFailure = { err -> reportInstallFailure("Could not add ${app.label}", err) }
            )
            _uiState.update { it.copy(busyPackage = null) }
            refresh()
        }
    }

    fun toggleAppFrozen(app: AppEntry, frozen: Boolean) {
        if (!IsolateRules.canFreezePackage(app.packageName, getApplication<Application>().packageName)) {
            emitMessage("Isolate cannot pause itself.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busyPackage = app.packageName) }
            repository.setAppFrozen(app.packageName, frozen).fold(
                onSuccess = {
                    emitMessage(if (frozen) "Paused ${app.label}" else "Resumed ${app.label}")
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "Could not update ${app.label}")
                }
            )
            _uiState.update { it.copy(busyPackage = null) }
            refresh()
        }
    }

    fun freezeOrUnfreezeAll(freeze: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBulkBusy = true) }
            repository.freezeAllWorkApps(freeze).fold(
                onSuccess = {
                    emitMessage(if (freeze) "All work apps paused" else "All work apps resumed")
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "Could not update work apps")
                }
            )
            _uiState.update { it.copy(isBulkBusy = false) }
            refresh()
        }
    }

    fun confirmRemovePendingApp() {
        val app = _uiState.value.pendingRemoveApp ?: return
        _uiState.update { it.copy(pendingRemoveApp = null, busyPackage = app.packageName) }
        viewModelScope.launch {
            repository.removeWorkApp(app).fold(
                onSuccess = { msg -> emitMessage(msg) },
                onFailure = { err -> emitMessage(err.message ?: "Could not remove ${app.label}") }
            )
            _uiState.update { it.copy(busyPackage = null) }
            refresh()
        }
    }

    fun launchWorkApp(app: AppEntry) {
        if (app.isFrozen) {
            emitMessage("${app.label} is paused. Toggle it on first.")
            return
        }
        viewModelScope.launch {
            repository.launchWorkApp(app.packageName).onFailure { err ->
                emitMessage(err.message ?: "Unable to open ${app.label}")
            }
        }
    }

    fun openOtherProfile() {
        repository.openOtherProfileIsolate().onFailure { err ->
            emitMessage(err.message ?: "Could not switch profiles")
        }
    }

    fun repairWorkBridge() {
        repository.repairBridge().fold(
            onSuccess = { diag ->
                emitMessage("Bridge refreshed: $diag")
                refresh()
            },
            onFailure = { err ->
                emitMessage(err.message ?: "Could not repair bridge")
            }
        )
    }

    fun openUnknownAppSources() {
        repository.openUnknownAppSourcesSettings().onFailure { err ->
            emitMessage(err.message ?: "Could not open install permission settings")
        }
    }

    fun consumePendingWorkConfirmation(activity: android.app.Activity) {
        if (!repository.policyManager.isProfileOwner) return
        val pending = io.github.isolate.installer.ApkSessionInstaller.takePendingConfirmationIntent() ?: return
        runCatching { activity.startActivity(pending) }.onFailure { err ->
            reportInstallFailure("Confirmation Blocked", err)
        }
    }

    fun tryResumePausedProfile() {
        repository.tryResumeQuietMode().fold(
            onSuccess = {
                emitMessage("Requested Work Space resume")
                refresh()
            },
            onFailure = { err ->
                emitMessage(err.message ?: "Resume Work Space from Quick Settings.")
            }
        )
    }

    fun updatePolicy(policyKey: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateIsolationPolicy(policyKey, enabled).fold(
                onSuccess = { emitMessage("Setting updated") },
                onFailure = { err -> emitMessage(err.message ?: "Could not update setting") }
            )
            refresh()
        }
    }

    fun deleteWorkProfile() {
        _uiState.update { it.copy(showDeleteDialog = false, showIsolationSheet = false, isBulkBusy = true) }
        viewModelScope.launch {
            repository.wipeWorkProfile().fold(
                onSuccess = {
                    emitMessage("Work Space removed. Personal data is safe.")
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "Could not delete Work Space")
                }
            )
            _uiState.update { it.copy(isBulkBusy = false) }
            refresh()
        }
    }

    fun notifyMessage(message: String) {
        emitMessage(message)
    }

    private fun emitMessage(message: String) {
        _messages.tryEmit(message)
    }

    override fun onCleared() {
        super.onCleared()
        repository.clear()
    }
}
