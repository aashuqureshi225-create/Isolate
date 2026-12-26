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
    val selectedTab: ProfileTab = ProfileTab.PERSONAL,
    val searchQuery: String = "",
    val selectedFilter: AppFilter = AppFilter.ALL,
    val showNonLaunchable: Boolean = false,
    val personalApps: List<AppEntry> = emptyList(),
    val workApps: List<AppEntry> = emptyList(),
    val availableSystemApps: List<AppEntry> = emptyList(),
    val isLoading: Boolean = true,
    val busyPackage: String? = null,
    val isBulkBusy: Boolean = false,
    val showAddAppsSheet: Boolean = false,
    val selectedPackagesToClone: Set<String> = emptySet(),
    val showIsolationSheet: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val pendingRemoveApp: AppEntry? = null
) {
    val visiblePersonalApps: List<AppEntry>
        get() = IsolateRules.filterApps(
            apps = personalApps,
            query = searchQuery,
            filter = if (selectedFilter == AppFilter.FROZEN) AppFilter.ALL else selectedFilter,
            showNonLaunchable = showNonLaunchable
        )

    val visibleWorkApps: List<AppEntry>
        get() = IsolateRules.filterApps(
            apps = workApps,
            query = searchQuery,
            filter = selectedFilter,
            showNonLaunchable = showNonLaunchable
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
                    if (snapshot.status.isRunningInWorkProfile) ProfileTab.WORK else ProfileTab.PERSONAL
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
        _uiState.update { current ->
            val adjustedFilter = if (tab == ProfileTab.PERSONAL && current.selectedFilter == AppFilter.FROZEN) {
                AppFilter.ALL
            } else {
                current.selectedFilter
            }
            current.copy(selectedTab = tab, selectedFilter = adjustedFilter)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectFilter(filter: AppFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun toggleShowNonLaunchable() {
        _uiState.update { it.copy(showNonLaunchable = !it.showNonLaunchable) }
    }

    fun setAddAppsSheetVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showAddAppsSheet = visible,
                selectedPackagesToClone = if (visible) it.selectedPackagesToClone else emptySet()
            )
        }
    }

    fun togglePackageSelection(packageName: String) {
        _uiState.update { current ->
            val next = if (packageName in current.selectedPackagesToClone) {
                current.selectedPackagesToClone - packageName
            } else {
                current.selectedPackagesToClone + packageName
            }
            current.copy(selectedPackagesToClone = next)
        }
    }

    fun cloneSelectedApps(apps: List<AppEntry>) {
        if (apps.isEmpty()) return
        val state = _uiState.value.status.state
        if (state != ProfileState.ACTIVE) {
            emitMessage(
                if (state == ProfileState.PAUSED) "Unpause Work Space first."
                else "Create a Work Space before adding apps."
            )
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBulkBusy = true) }
            val summary = repository.cloneMultipleApps(apps)
            val msg = when {
                summary.failed == 0 -> "Added ${summary.succeeded} app(s) to Work Space"
                summary.succeeded == 0 -> summary.firstError ?: "Could not add selected apps"
                else -> "Added ${summary.succeeded} app(s), ${summary.failed} failed: ${summary.firstError.orEmpty()}"
            }
            emitMessage(msg)
            _uiState.update {
                it.copy(
                    isBulkBusy = false,
                    showAddAppsSheet = false,
                    selectedPackagesToClone = emptySet()
                )
            }
            refresh()
        }
    }

    fun installApkFromUri(uri: Uri) {
        val state = _uiState.value.status.state
        if (state != ProfileState.ACTIVE) {
            emitMessage("Create and unpause Work Space before installing an APK.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBulkBusy = true, showAddAppsSheet = false) }
            emitMessage("Installing APK into Work Space…")
            repository.installApkUri(uri).fold(
                onSuccess = { msg -> emitMessage(msg) },
                onFailure = { err -> emitMessage(err.message ?: "APK installation failed") }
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
            _uiState.update { it.copy(isBulkBusy = true, showAddAppsSheet = false) }
            emitMessage("Copying ${uris.size} file(s) to Work Space…")
            val summary = repository.copyFilesToWork(uris)
            val msg = when {
                summary.failed == 0 -> "Copied ${summary.succeeded} file(s) to Work Space (Pictures/Isolate or Download/Isolate)"
                summary.succeeded == 0 -> summary.firstError ?: "Could not copy file(s)"
                else -> "Copied ${summary.succeeded} file(s), ${summary.failed} failed: ${summary.firstError.orEmpty()}"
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
        val state = _uiState.value.status.state
        if (state != ProfileState.ACTIVE) {
            emitMessage(
                if (state == ProfileState.PAUSED) "Unpause Work Space first."
                else "Create a Work Space before cloning apps."
            )
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busyPackage = app.packageName) }
            val result = if (app.isInstalledInWork && app.isFrozen) {
                repository.setAppFrozen(app.packageName, false)
                    .map { "Unfroze ${app.label} in Work Space" }
            } else {
                repository.cloneAppToWork(app)
            }
            result.fold(
                onSuccess = { msg -> emitMessage(msg) },
                onFailure = { err -> emitMessage(err.message ?: "Could not clone ${app.label}") }
            )
            _uiState.update { it.copy(busyPackage = null) }
            refresh()
        }
    }

    fun toggleAppFrozen(app: AppEntry, frozen: Boolean) {
        if (!IsolateRules.canFreezePackage(app.packageName, getApplication<Application>().packageName)) {
            emitMessage("Isolate cannot freeze itself.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busyPackage = app.packageName) }
            repository.setAppFrozen(app.packageName, frozen).fold(
                onSuccess = {
                    emitMessage(
                        if (frozen) "Paused ${app.label}" else "Resumed ${app.label}"
                    )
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
                    emitMessage(
                        if (freeze) "All work apps paused" else "All work apps resumed"
                    )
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
            emitMessage("${app.label} is paused. Toggle it on to launch.")
            return
        }
        viewModelScope.launch {
            repository.launchWorkApp(app.packageName).onFailure { err ->
                emitMessage(err.message ?: "Unable to launch ${app.label}")
            }
        }
    }

    fun openOtherProfile() {
        repository.openOtherProfileIsolate().onFailure { err ->
            emitMessage(err.message ?: "Could not switch profiles")
        }
    }

    fun tryResumePausedProfile() {
        repository.tryResumeQuietMode().fold(
            onSuccess = {
                emitMessage("Requested Work Space unpause")
                refresh()
            },
            onFailure = { err ->
                emitMessage(err.message ?: "Unpause Work Space from Android Quick Settings.")
            }
        )
    }

    fun updatePolicy(policyKey: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateIsolationPolicy(policyKey, enabled).fold(
                onSuccess = { emitMessage("Isolation policy updated") },
                onFailure = { err -> emitMessage(err.message ?: "Could not update policy") }
            )
            refresh()
        }
    }

    fun deleteWorkProfile() {
        _uiState.update { it.copy(showDeleteDialog = false, showIsolationSheet = false, isBulkBusy = true) }
        viewModelScope.launch {
            repository.wipeWorkProfile().fold(
                onSuccess = {
                    emitMessage("Work Space removal initiated. Personal data is untouched.")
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
