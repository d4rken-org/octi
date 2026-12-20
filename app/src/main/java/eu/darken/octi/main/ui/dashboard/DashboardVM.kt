package eu.darken.octi.main.ui.dashboard

import android.annotation.SuppressLint
import android.app.Activity
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import eu.darken.octi.common.WebpageTool
import eu.darken.octi.common.coroutine.AppScope
import eu.darken.octi.common.coroutine.DispatcherProvider
import eu.darken.octi.common.datastore.value
import eu.darken.octi.common.datastore.valueBlocking
import eu.darken.octi.common.debug.logging.Logging.Priority.WARN
import eu.darken.octi.common.debug.logging.log
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.common.flow.SingleEventFlow
import eu.darken.octi.common.flow.combine
import eu.darken.octi.common.flow.setupCommonEventHandlers
import eu.darken.octi.common.navigation.Nav
import eu.darken.octi.common.navigation.NavigationDestination
import eu.darken.octi.common.network.NetworkStateProvider
import eu.darken.octi.common.permissions.Permission
import eu.darken.octi.common.permissions.PermissionState
import eu.darken.octi.common.review.ReviewTool
import eu.darken.octi.common.uix.ViewModel4
import eu.darken.octi.common.upgrade.UpgradeRepo
import eu.darken.octi.common.upgrade.isHardLocked
import eu.darken.octi.main.core.GeneralSettings
import eu.darken.octi.main.core.updater.UpdateChecker
import eu.darken.octi.main.core.updater.UpdateService
import eu.darken.octi.module.core.ModuleData
import eu.darken.octi.module.core.ModuleId
import eu.darken.octi.module.core.ModuleManager
import eu.darken.octi.modules.apps.core.AppsInfo
import eu.darken.octi.modules.apps.core.getInstallerIntent
import eu.darken.octi.modules.clipboard.ClipboardHandler
import eu.darken.octi.notifications.RemoteNotificationSnapshot
import eu.darken.octi.modules.clipboard.ClipboardInfo
import eu.darken.octi.modules.connectivity.core.ConnectivityInfo
import eu.darken.octi.modules.files.core.FileShareInfo
import eu.darken.octi.modules.files.core.FileShareRepo
import eu.darken.octi.syncs.octiserver.core.OctiServerIssue
import eu.darken.octi.modules.meta.MetaModule
import eu.darken.octi.modules.meta.core.MetaInfo
import eu.darken.octi.modules.power.core.PowerInfo
import eu.darken.octi.modules.power.core.alert.BatteryHighAlertRule
import eu.darken.octi.modules.power.core.alert.BatteryLowAlertRule
import eu.darken.octi.modules.power.core.alert.PowerAlert
import eu.darken.octi.modules.power.core.alert.PowerAlertManager
import eu.darken.octi.modules.wifi.core.WifiInfo
import eu.darken.octi.sync.core.ConnectorId
import eu.darken.octi.sync.core.ConnectorIssue
import eu.darken.octi.sync.core.ConnectorIssueAggregator
import eu.darken.octi.sync.core.ConnectorUiContribution
import eu.darken.octi.common.sync.ConnectorType
import eu.darken.octi.sync.core.DeviceId
import eu.darken.octi.sync.core.DeviceMetadata
import eu.darken.octi.sync.core.IssueSeverity
import eu.darken.octi.sync.core.SyncConnector
import eu.darken.octi.sync.core.SyncConnectorState
import eu.darken.octi.sync.core.disambiguatedAccountLabel
import eu.darken.octi.sync.core.SyncExecutor
import eu.darken.octi.sync.core.SyncManager
import eu.darken.octi.sync.core.SyncOrchestrator
import eu.darken.octi.sync.core.SyncSettings
import eu.darken.octi.sync.core.blob.BlobManager
import eu.darken.octi.sync.core.blob.StorageStatusManager
import eu.darken.octi.sync.core.disambiguateDeviceLabels
import eu.darken.octi.sync.core.shortLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@HiltViewModel
@SuppressLint("StaticFieldLeak")
class DashboardVM @Inject constructor(
    @Suppress("UNUSED_PARAMETER") handle: SavedStateHandle,
    dispatcherProvider: DispatcherProvider,
    @AppScope private val appScope: CoroutineScope,
    private val generalSettings: GeneralSettings,
    private val syncManager: SyncManager,
    private val moduleManager: ModuleManager,
    networkStateProvider: NetworkStateProvider,
    private val permissionTool: PermissionTool,
    private val permissionState: PermissionState,
    private val syncSettings: SyncSettings,
    private val upgradeRepo: UpgradeRepo,
    private val webpageTool: WebpageTool,
    private val clipboardHandler: ClipboardHandler,
    private val updateService: UpdateService,
    private val alertManager: PowerAlertManager,
    private val syncExecutor: SyncExecutor,
    private val syncOrchestrator: SyncOrchestrator,
    private val issueAggregator: ConnectorIssueAggregator,
    private val fileShareRepo: FileShareRepo,
    private val blobManager: BlobManager,
    private val storageStatusManager: StorageStatusManager,
    private val connectorContributions: Map<ConnectorType, @JvmSuppressWildcards ConnectorUiContribution>,
    private val cardSnoozer: DashboardCardSnoozer,
    private val reviewTool: ReviewTool,
) : ViewModel4(dispatcherProvider = dispatcherProvider) {

    init {
        if (!generalSettings.isOnboardingDone.valueBlocking) {
            navTo(Nav.Main.Welcome)
        }
    }

    val dashboardEvents = SingleEventFlow<DashboardEvent>()

    private val reorderMutex = Mutex()
    private val isManuallyRefreshing = MutableStateFlow(false)

    private val tickerUiRefresh = flow {
        while (currentCoroutineContext().isActive) {
            emit(Clock.System.now())
            delay(1.minutes)
        }
    }

    private val syncStatusFlow: Flow<SyncStatus?> = combine(
        syncSettings.showDashboardCard.flow,
        isManuallyRefreshing,
        syncManager.connectors,
        syncManager.states,
        syncManager.busyConnectorIds,
        tickerUiRefresh,
        moduleManager.syncingModules,
        moduleManager.moduleSyncStates,
        syncOrchestrator.state,
    ) { showCard, isRefreshing, activeConnectors, activeStatesCollection, busyIds, now, syncingModules, moduleSyncStates, orchestratorState ->
        if (!showCard) return@combine null
        if (activeConnectors.isEmpty()) return@combine null

        val connectorTypes = activeConnectors.map { it.identifier.type }.distinct()
        val activeStates = activeConnectors.zip(activeStatesCollection.toList()).map { (_, s) -> s }
        val statesMap = activeConnectors.zip(activeStatesCollection.toList()).associate { (c, s) -> c.identifier to s }

        val connectorDetails = activeConnectors.mapNotNull { connector ->
            val state = statesMap[connector.identifier] ?: return@mapNotNull null
            ConnectorDetail(
                connectorId = connector.identifier,
                type = connector.identifier.type,
                isBusy = connector.identifier in busyIds,
                lastSyncAt = state.lastSyncAt,
                accountLabel = connector.accountLabel,
            )
        }.disambiguateLabels()

        val syncDetail = SyncDetail(
            modules = moduleSyncStates,
            connectors = connectorDetails,
        )

        val totalDevices = activeStates.sumOf { it.deviceMetadata.size }

        when {
            isRefreshing || busyIds.isNotEmpty() || syncingModules.isNotEmpty() -> {
                SyncStatus.Syncing(connectorTypes, syncingModules, syncDetail, orchestratorState, now, totalDevices)
            }

            activeStates.any { it.lastError != null } -> {
                val error = activeStates.first { it.lastError != null }.lastError
                SyncStatus.Error(error?.message, connectorTypes, syncDetail, orchestratorState, now, totalDevices)
            }

            else -> {
                val lastSync = activeStates.mapNotNull { it.lastSyncAt }.maxByOrNull { it }
                SyncStatus.Idle(lastSync, connectorTypes, syncDetail, orchestratorState, now, totalDevices)
            }
        }
    }.setupCommonEventHandlers(TAG, logValues = false) { "syncStatus" }

    data class State(
        val devices: List<DeviceItem>,
        val deviceCount: Int,
        val syncStatus: SyncStatus?,
        val isSyncExpanded: Boolean = false,
        val isOffline: Boolean,
        val showSyncSetup: Boolean,
        val showSyncedAlone: Boolean,
        val hasConnectors: Boolean,
        val missingPermissions: List<Permission>,
        val update: UpdateChecker.Update?,
        val upgradeInfo: UpgradeRepo.Info,
        val deviceLimitReached: Boolean,
        val deviceLimit: Int = DEVICE_LIMIT,
        val issues: List<ConnectorIssue> = emptyList(),
        val showReviewCard: Boolean = false,
    )

    data class DeviceItem(
        val now: Instant,
        val deviceId: DeviceId,
        val meta: ModuleData<MetaInfo>?,
        val moduleItems: List<ModuleItem>,
        val tileLayout: TileLayoutConfig = TileLayoutConfig(),
        val isCollapsed: Boolean,
        val isLimited: Boolean,
        val isCurrentDevice: Boolean,
        val infos: List<ConnectorIssue> = emptyList(),
        val placeholder: PlaceholderData? = null,
        val removalTargets: List<DeviceRemovalTarget> = emptyList(),
        /**
         * Newest `DeviceMetadata.lastSeen` any active connector reports for this device — when the
         * device was last observed at all, independent of whether its module payloads changed.
         */
        val lastSeen: Instant? = null,
        val displayLabel: String = meta?.data?.labelOrFallback
            ?: placeholder?.metadata?.label
            ?: deviceId.shortLabel,
    ) {
        val baseLabel: String
            get() = meta?.data?.labelOrFallback ?: placeholder?.metadata?.label ?: deviceId.shortLabel

        /**
         * What the card's timestamp shows: device last seen or data last written, whichever is
         * newer. The write time is a lower bound on purpose — stale cached metadata arriving after
         * a cache-only render must never move the card backwards in time.
         */
        val lastActivityAt: Instant
            get() = maxOf(lastSeen ?: Instant.DISTANT_PAST, meta?.modifiedAt ?: Instant.DISTANT_PAST)

        val isPlaceholder: Boolean get() = placeholder != null
        val isDegraded: Boolean get() = placeholder?.kind == PlaceholderData.Kind.DEGRADED
        val isSyncing: Boolean get() = placeholder?.kind == PlaceholderData.Kind.SYNCING
        val isUnverified: Boolean get() = placeholder?.kind == PlaceholderData.Kind.UNVERIFIED
    }

    /**
     * A device that a connector knows about, but for which we have no module data (yet).
     *
     * [Kind.DEGRADED] is the only variant that claims the data is actually missing — it requires
     * positive evidence (a completed full read that settled without producing data for this
     * device). The other two mean "we can't tell yet" and must render benignly.
     */
    data class PlaceholderData(
        val kind: Kind,
        val connectorId: ConnectorId,
        val metadata: DeviceMetadata,
    ) {
        enum class Kind { SYNCING, UNVERIFIED, DEGRADED }
    }

    /**
     * One row in the "Choose sync service" picker shown when the user taps "Remove device" on a
     * dashboard card. Empty for the current device (self-disconnect lives elsewhere); list is
     * sorted by [ConnectorUiContribution.displayOrder] then account label.
     */
    data class DeviceRemovalTarget(
        val connectorId: ConnectorId,
        val type: ConnectorType,
        val accountLabel: String,
        val isPaused: Boolean,
    )

    sealed interface ModuleItem {
        data class Power(
            val data: ModuleData<PowerInfo>,
            val batteryLowAlert: PowerAlert<BatteryLowAlertRule>? = null,
            val batteryHighAlert: PowerAlert<BatteryHighAlertRule>? = null,
            val showSettings: Boolean,
        ) : ModuleItem

        data class Wifi(
            val data: ModuleData<WifiInfo>,
            val showPermissionAction: Boolean,
        ) : ModuleItem

        data class Connectivity(val data: ModuleData<ConnectivityInfo>) : ModuleItem
        data class Notifications(val data: ModuleData<RemoteNotificationSnapshot>) : ModuleItem
        data class Apps(val data: ModuleData<AppsInfo>) : ModuleItem
        data class Clipboard(
            val data: ModuleData<ClipboardInfo>,
            val isOurDevice: Boolean,
        ) : ModuleItem

        data class FileShare(
            val data: ModuleData<FileShareInfo>,
            val isOurDevice: Boolean,
            val isSharingAvailable: Boolean,
            val configuredConnectorIds: Set<String>,
        ) : ModuleItem

        data class Meta(val data: ModuleData<MetaInfo>) : ModuleItem
    }

    data class SyncDetail(
        val modules: List<ModuleManager.ModuleSyncState>,
        val connectors: List<ConnectorDetail>,
    )

    data class ConnectorDetail(
        val connectorId: ConnectorId,
        val type: ConnectorType,
        val isBusy: Boolean,
        val lastSyncAt: Instant?,
        val accountLabel: String,
    )

    sealed interface SyncStatus {
        val connectorTypes: List<ConnectorType>
        val syncDetail: SyncDetail
        val orchestratorState: SyncOrchestrator.State
        val now: Instant
        val totalDeviceCount: Int

        data class Syncing(
            override val connectorTypes: List<ConnectorType>,
            val syncingModules: Set<ModuleId> = emptySet(),
            override val syncDetail: SyncDetail,
            override val orchestratorState: SyncOrchestrator.State,
            override val now: Instant,
            override val totalDeviceCount: Int = 0,
        ) : SyncStatus

        data class Idle(
            val lastSyncAt: Instant?,
            override val connectorTypes: List<ConnectorType>,
            override val syncDetail: SyncDetail,
            override val orchestratorState: SyncOrchestrator.State,
            override val now: Instant,
            override val totalDeviceCount: Int = 0,
        ) : SyncStatus

        data class Error(
            val message: String?,
            override val connectorTypes: List<ConnectorType>,
            override val syncDetail: SyncDetail,
            override val orchestratorState: SyncOrchestrator.State,
            override val now: Instant,
            override val totalDeviceCount: Int = 0,
        ) : SyncStatus
    }

    /**
     * Devices known to at least one blob-capable connector. Drives the
     * legacy-encryption-warning suppression in [filteredIssues]: when device D
     * is registered with a modern (blob-capable) connector, the legacy account
     * is no longer the gate for file-sharing-with-D, so the per-device warning
     * row that claims otherwise gets dropped.
     */
    private val blobReachableDevices: Flow<Set<DeviceId>> = kotlinx.coroutines.flow.combine(
        syncManager.connectors,
        syncManager.states,
        storageStatusManager.configuredConnectorIds,
    ) { connectors, states, configuredIds ->
        val pairs = connectors.zip(states.toList()).map { (c, s) -> c.identifier to s }
        blobReachableDeviceIds(pairs, configuredIds)
    }

    private val filteredIssues: Flow<List<ConnectorIssue>> = kotlinx.coroutines.flow.combine(
        issueAggregator.issues,
        fileShareRepo.isEnabled,
        syncSettings.pausedConnectorIds,
        blobReachableDevices,
    ) { issues, fileShareEnabled, pausedIds, blobReachable ->
        projectDashboardIssues(
            allIssues = issues,
            fileShareEnabled = fileShareEnabled,
            pausedIds = pausedIds,
            blobReachableDeviceIds = blobReachable,
        )
    }

    // NOTE: must be declared before `state` (which references it via `deviceItems()`).
    // Kotlin initializes properties in declaration order — placing this below `state` would
    // cause `deviceItems()` to capture a `null` Flow reference.
    private val fileShareCtx: Flow<FileShareCtx> = kotlinx.coroutines.flow.combine(
        fileShareRepo.isEnabled,
        // configuredConnectorIds covers all StorageStatus phases (Loading/Ready/Unavailable/Unsupported)
        // — file-share availability turns on the moment a connector is configured, not when its
        // first quota probe completes.
        storageStatusManager.configuredConnectorIds,
    ) { enabled, configuredIds ->
        val ids = configuredIds.map { it.idString }.toSet()
        FileShareCtx(isSharingAvailable = enabled && ids.isNotEmpty(), configuredConnectorIds = ids)
    }

    private data class FileShareCtx(
        val isSharingAvailable: Boolean,
        val configuredConnectorIds: Set<String>,
    )

    private val syncHintCtx: Flow<SyncHintCtx> = kotlinx.coroutines.flow.combine(
        syncManager.allConnectors,
        syncManager.states,
        syncManager.allStates,
        cardSnoozer.snoozedCards,
    ) { allConnectors, activeStates, allStates, snoozedCards ->
        buildSyncHintCtx(
            connectorCount = allConnectors.size,
            activeStates = activeStates,
            allStates = allStates,
            snoozedCards = snoozedCards,
            selfDeviceId = syncSettings.deviceId,
        )
    }

    internal data class SyncHintCtx(
        val connectorCount: Int,
        val activeConnectorCount: Int,
        val activeSyncedCount: Int,
        val activeErrorCount: Int,
        val knownPeerIds: Set<DeviceId>,
        val snoozedCards: Set<DashboardCardSnoozer.Card>,
    )

    private val baseState: Flow<State> = combine(
        tickerUiRefresh,
        networkStateProvider.networkState,
        syncHintCtx,
        deviceItems(),
        permissionTool.missingPermissions,
        syncStatusFlow,
        upgradeRepo.upgradeInfo,
        updateService.availableUpdate.onStart { emit(null) },
        generalSettings.dashboardConfig.flow,
        filteredIssues,
    ) { now, networkState, syncHints, deviceItems, missingPermissions, syncStatus, upgradeInfo, update, uiConfig, issues ->

        val showSyncSetup = syncHints.connectorCount == 0 &&
            DashboardCardSnoozer.Card.SYNC_SETUP !in syncHints.snoozedCards
        val showSyncedAlone = DashboardCardSnoozer.Card.SYNCED_ALONE !in syncHints.snoozedCards &&
            isSyncedButAlone(
                connectorCount = syncHints.connectorCount,
                activeConnectorCount = syncHints.activeConnectorCount,
                activeSyncedCount = syncHints.activeSyncedCount,
                activeErrorCount = syncHints.activeErrorCount,
                knownPeerCount = syncHints.knownPeerIds.size,
                visiblePeerCount = deviceItems.count { !it.isCurrentDevice },
            )

        val filteredPermissions = missingPermissions
            .filterNot { WIFI_PERMISSIONS.contains(it) }
            .take(1)

        // Clean config to remove stale device data, then apply custom ordering
        val currentDeviceIds = deviceItems.map { it.deviceId.id }.toSet()
        val cleanedConfig = uiConfig.toCleaned(currentDeviceIds)

        // Persist cleaned config if it changed (remove stale data from storage)
        if (cleanedConfig != uiConfig) {
            launch { generalSettings.dashboardConfig.value(cleanedConfig) }
        }

        val deviceItemsWithOrder = cleanedConfig.applyCustomOrdering(deviceItems.map { it.deviceId.id })
            .mapNotNull { deviceId -> deviceItems.find { it.deviceId.id == deviceId } }
            .let { ordered ->
                // Add any devices not in the ordered list (shouldn't happen, but safety)
                ordered + deviceItems.filter { device ->
                    ordered.none { it.deviceId.id == device.deviceId.id }
                }
            }

        // Collect all known module IDs for normalization
        val allModuleIds = ALL_MODULE_IDS

        // The device limit applies once the entitlement has settled as not Pro. Before that, the
        // GPlay cold-start seed would flash the limit at a paying user who has no local history yet.
        val entitlementLocked = upgradeInfo.isHardLocked()

        // Apply device limit status and tile layout dynamically based on position after reordering
        val orderedDeviceItems = deviceItemsWithOrder.mapIndexed { index, item ->
            val deviceIdStr = item.deviceId.id
            val effectiveLayout = cleanedConfig.effectiveLayout(deviceIdStr).normalize(allModuleIds)
            item.copy(
                tileLayout = effectiveLayout,
                isCollapsed = cleanedConfig.isCollapsed(deviceIdStr),
                infos = buildDeviceInfos(item, issues),
                isLimited = entitlementLocked && index >= DEVICE_LIMIT,
            )
        }

        State(
            devices = orderedDeviceItems,
            deviceCount = orderedDeviceItems.size,
            syncStatus = syncStatus,
            isSyncExpanded = uiConfig.isSyncExpanded,
            isOffline = !networkState.isInternetAvailable,
            showSyncSetup = showSyncSetup,
            showSyncedAlone = showSyncedAlone,
            hasConnectors = syncHints.connectorCount > 0,
            missingPermissions = filteredPermissions,
            update = update,
            upgradeInfo = upgradeInfo,
            deviceLimitReached = orderedDeviceItems.size > DEVICE_LIMIT && entitlementLocked,
            issues = issues,
        )
    }

    /**
     * The review prompt is the lowest-priority card on the dashboard: it only appears once the user
     * has nothing else to act on. Anything that asks for a decision (sync setup, a missing
     * permission, a pending update) suppresses it, so we never interrupt a task to ask for a favor.
     */
    val state: Flow<State> = kotlinx.coroutines.flow.combine(
        baseState,
        // A failing review backend is a decoration failure: it must not take the dashboard down.
        reviewTool.state.catch { emit(ReviewTool.State()) },
    ) { state, review ->
        state.copy(
            showReviewCard = review.shouldAskForReview &&
                !state.showSyncSetup &&
                state.missingPermissions.isEmpty() &&
                state.update == null,
        )
    }
        .setupCommonEventHandlers(TAG, logValues = false) { "state" }
        .asStateFlow()

    fun goToSyncServices() = launch {
        log(TAG) { "goToSyncServices()" }
        navTo(Nav.Sync.List)
    }

    fun goToConnectorDevices(connectorId: ConnectorId) = launch {
        navigateToConnector(connectorId, null)
    }

    fun goToDeviceDetails(connectorId: ConnectorId, deviceId: DeviceId) = launch {
        navigateToConnector(connectorId, deviceId)
    }

    private suspend fun navigateToConnector(connectorId: ConnectorId, deviceId: DeviceId?) {
        val isPaused = syncSettings.isPaused(connectorId)
        log(TAG) { "navigateToConnector($connectorId, $deviceId): isPaused=$isPaused" }
        navTo(connectorNavTarget(connectorId, deviceId, isPaused))
    }

    fun goToUpgrade() {
        navTo(Nav.Main.Upgrade())
    }

    fun goToSettings() {
        navTo(Nav.Settings.Index)
    }

    fun snoozeSyncSetup() {
        cardSnoozer.snooze(DashboardCardSnoozer.Card.SYNC_SETUP)
    }

    fun snoozeSyncedAlone() {
        cardSnoozer.snooze(DashboardCardSnoozer.Card.SYNCED_ALONE)
    }

    fun setupSync() {
        navTo(Nav.Sync.List)
    }

    fun refresh() = appScope.launch {
        log(TAG) { "refresh()" }
        if (!isManuallyRefreshing.compareAndSet(expect = false, update = true)) return@launch
        try {
            syncExecutor.execute("DashboardRefresh")
        } finally {
            isManuallyRefreshing.value = false
        }
    }

    fun onPermissionResult(granted: Boolean) {
        permissionState.recheck()
        if (granted) permissionTool.recheck()
    }

    fun requestPermission(permission: Permission) {
        dashboardEvents.tryEmit(DashboardEvent.RequestPermissionEvent(permission))
    }

    fun dismissPermission(permission: Permission) = launch {
        generalSettings.addDismissedPermission(permission)
        dashboardEvents.tryEmit(DashboardEvent.ShowPermissionDismissHint(permission))
    }

    fun showPermissionPopup(permission: Permission) {
        dashboardEvents.tryEmit(
            DashboardEvent.ShowPermissionPopup(
                permission = permission,
                onGrant = {
                    dashboardEvents.tryEmit(DashboardEvent.RequestPermissionEvent(it))
                },
                onDismiss = {
                    runBlocking { generalSettings.addDismissedPermission(it) }
                    dashboardEvents.tryEmit(DashboardEvent.ShowPermissionDismissHint(it))
                }
            )
        )
    }

    fun moveDeviceUp(deviceId: String) = launch {
        reorderMutex.withLock {
            val currentOrder = state.first().devices.map { it.deviceId.id }
            val idx = currentOrder.indexOf(deviceId)
            if (idx <= 0) return@withLock
            val newOrder = currentOrder.toMutableList().apply { add(idx - 1, removeAt(idx)) }
            log(TAG) { "moveDeviceUp($deviceId) idx=$idx" }
            generalSettings.updateDeviceOrder(newOrder)
        }
    }

    fun moveDeviceDown(deviceId: String) = launch {
        reorderMutex.withLock {
            val currentOrder = state.first().devices.map { it.deviceId.id }
            val idx = currentOrder.indexOf(deviceId)
            if (idx < 0 || idx >= currentOrder.lastIndex) return@withLock
            val newOrder = currentOrder.toMutableList().apply { add(idx + 1, removeAt(idx)) }
            log(TAG) { "moveDeviceDown($deviceId) idx=$idx" }
            generalSettings.updateDeviceOrder(newOrder)
        }
    }

    fun toggleDeviceCollapsed(deviceId: String) = launch {
        generalSettings.toggleDeviceCollapsed(deviceId)
    }

    fun toggleSyncExpanded() = launch {
        generalSettings.dashboardConfig.update { it.copy(isSyncExpanded = !it.isSyncExpanded) }
    }

    fun saveTileLayout(deviceId: String, config: TileLayoutConfig) = launch {
        log(TAG) { "saveTileLayout(deviceId=$deviceId)" }
        generalSettings.updateTileLayout(deviceId, config, ALL_MODULE_IDS)
    }

    fun saveAsDefaultTileLayout(config: TileLayoutConfig) = launch {
        log(TAG) { "saveAsDefaultTileLayout()" }
        generalSettings.setDefaultTileLayout(config, ALL_MODULE_IDS)
    }

    fun resetTileLayout(deviceId: String) = launch {
        log(TAG) { "resetTileLayout(deviceId=$deviceId)" }
        generalSettings.resetDeviceTileLayout(deviceId)
    }

    fun goToPowerAlerts(deviceId: DeviceId) {
        navTo(Nav.Main.PowerAlerts(deviceId.id))
    }

    fun goToAppsList(deviceId: DeviceId) {
        navTo(Nav.Main.AppsList(deviceId.id))
    }

    fun goToFileShareList(deviceId: DeviceId) {
        navTo(Nav.Main.FileShareList(deviceId.id))
    }

    fun goToFileShareUpload(deviceId: DeviceId) {
        navTo(Nav.Main.FileShareList(deviceId.id, Nav.Main.FileShareList.AutoAction.UPLOAD))
    }

    fun goToFileShareDownload(deviceId: DeviceId) {
        navTo(Nav.Main.FileShareList(deviceId.id, Nav.Main.FileShareList.AutoAction.DOWNLOAD_LATEST))
    }

    fun onInstallLatestApp(appsInfo: AppsInfo) = launch {
        appsInfo.installedPackages.maxByOrNull { it.installedAt }?.let {
            val (main, fallback) = it.getInstallerIntent()
            dashboardEvents.tryEmit(DashboardEvent.OpenAppOrStore(main, fallback))
        }
    }

    fun clearClipboard() = launch {
        clipboardHandler.setSharedClipboard(ClipboardInfo())
    }

    fun shareCurrentClipboard() = launch {
        clipboardHandler.shareCurrentOSClipboard()
    }

    fun setOsClipboard(info: ClipboardInfo) = launch {
        clipboardHandler.setOSClipboard(info)
    }

    fun dismissUpdate() = launch {
        state.first().update?.let {
            updateService.dismissUpdate(it)
            updateService.refresh()
        }
    }

    fun viewUpdate() = launch {
        state.first().update?.let { updateService.viewUpdate(it) }
    }

    fun startUpdate() = launch {
        state.first().update?.let { updateService.startUpdate(it) }
    }

    fun reviewNow(activity: Activity) = launch {
        log(TAG) { "reviewNow($activity)" }
        reviewTool.reviewNow(activity)
    }

    fun reviewDismiss() = launch {
        log(TAG) { "reviewDismiss()" }
        reviewTool.dismiss()
    }

    private fun deviceItems(): Flow<List<DeviceItem>> = combine(
        tickerUiRefresh,
        moduleManager.byDevice,
        permissionTool.missingPermissions,
        syncManager.connectors,
        syncManager.states,
        syncManager.busyConnectorIds,
        alertManager.alerts,
        upgradeRepo.upgradeInfo,
        fileShareCtx,
        syncSettings.pausedConnectorIds,
    ) { now, byDevice, missingPermissions, activeConnectors, activeStates, busyIds, alerts, _, fileShare, pausedIds ->
        val statesList = activeStates.toList()
        val statesMap = activeConnectors.zip(statesList).associate { (c, s) -> c.identifier to s }
        val lastSeenById = lastSeenByDevice(statesList)
        val fileDeleteRequests = byDevice.devices.values
            .flatMap { moduleDatas ->
                moduleDatas.mapNotNull { it.data as? FileShareInfo }
            }
            .flatMap { it.deleteRequests }
            .filter { now <= it.retainUntil }
            .map { it.targetDeviceId to it.blobKey }
            .toSet()

        // Build normal device items from module data
        val normalItems = byDevice.devices
            .mapNotNull { (deviceId, moduleDatas) ->
                @Suppress("UNCHECKED_CAST")
                val metaModule = moduleDatas.firstOrNull { it.data is MetaInfo } as? ModuleData<MetaInfo>
                if (metaModule == null) {
                    log(TAG, WARN) { "Missing meta module for $deviceId" }
                    return@mapNotNull null
                }

                val powerAlerts = alerts.filter { it.deviceId == deviceId }
                val moduleItems = (moduleDatas.toList() - metaModule)
                    .sortedBy { it.orderPrio }
                    .mapNotNull { moduleData ->
                        @Suppress("UNCHECKED_CAST")
                        when (moduleData.data) {
                            is PowerInfo -> ModuleItem.Power(
                                data = moduleData as ModuleData<PowerInfo>,
                                batteryLowAlert = powerAlerts.firstOrNull { it.rule is BatteryLowAlertRule } as? PowerAlert<BatteryLowAlertRule>,
                                batteryHighAlert = powerAlerts.firstOrNull { it.rule is BatteryHighAlertRule } as? PowerAlert<BatteryHighAlertRule>,
                                showSettings = deviceId != syncSettings.deviceId,
                            )

                            is ConnectivityInfo -> ModuleItem.Connectivity(
                                data = moduleData as ModuleData<ConnectivityInfo>,
                            )

                            is WifiInfo -> ModuleItem.Wifi(
                                data = moduleData as ModuleData<WifiInfo>,
                                showPermissionAction = missingPermissions
                                    .any { WIFI_PERMISSIONS.contains(it) } && deviceId == syncSettings.deviceId,
                            )

                            is RemoteNotificationSnapshot -> ModuleItem.Notifications(
                                data = moduleData as ModuleData<RemoteNotificationSnapshot>,
                            )

                            is AppsInfo -> ModuleItem.Apps(
                                data = moduleData as ModuleData<AppsInfo>,
                            )

                            is ClipboardInfo -> ModuleItem.Clipboard(
                                data = moduleData as ModuleData<ClipboardInfo>,
                                isOurDevice = deviceId == syncSettings.deviceId,
                            )

                            is FileShareInfo -> ModuleItem.FileShare(
                                data = (moduleData as ModuleData<FileShareInfo>).let { fileData ->
                                    fileData.copy(
                                        data = fileData.data.copy(
                                            files = fileData.data.files.filterNot {
                                                (deviceId.id to it.blobKey) in fileDeleteRequests
                                            },
                                        ),
                                    )
                                },
                                isOurDevice = deviceId == syncSettings.deviceId,
                                isSharingAvailable = fileShare.isSharingAvailable,
                                configuredConnectorIds = fileShare.configuredConnectorIds,
                            )

                            else -> {
                                log(TAG, WARN) { "Unsupported module data: ${moduleData.data}" }
                                null
                            }
                        }
                    } + ModuleItem.Meta(metaModule)

                DeviceItem(
                    now = now,
                    deviceId = deviceId,
                    meta = metaModule,
                    moduleItems = moduleItems,
                    isCollapsed = false, // Will be updated when applying preferences
                    isLimited = false, // Will be updated when applying preferences based on position
                    isCurrentDevice = metaModule.deviceId == syncSettings.deviceId,
                    lastSeen = lastSeenById[deviceId],
                )
            }

        // Build placeholder device items from connector metadata (devices known but no module data)
        val normalDeviceIds = normalItems.map { it.deviceId }.toSet()
        val connectorMetadata = activeConnectors
            .mapNotNull { connector ->
                val state = statesMap[connector.identifier] ?: return@mapNotNull null
                connector.identifier to state.deviceMetadata
            }
            .toMap()
        val lastFullReadAt = activeConnectors
            .mapNotNull { connector ->
                val state = statesMap[connector.identifier] ?: return@mapNotNull null
                connector.identifier to state.lastFullReadAt
            }
            .toMap()
        val placeholderItems = buildPlaceholderDeviceItems(
            now = now,
            connectorMetadata = connectorMetadata,
            lastFullReadAt = lastFullReadAt,
            // busyConnectorIds also counts writes — a write-only-busy connector that never read
            // is classified SYNCING instead of UNVERIFIED, which is benign (both render neutral).
            readingConnectorIds = busyIds,
            normalDeviceIds = normalDeviceIds,
            currentDeviceId = syncSettings.deviceId,
            gracePeriod = SyncSettings.FIRST_SYNC_GRACE_PERIOD,
            settleWindow = PLACEHOLDER_SETTLE_WINDOW,
        )

        val removalTargetsByDevice = buildRemovalTargetsByDevice(
            activeConnectors = activeConnectors,
            connectorMetadata = connectorMetadata,
            pausedConnectorIds = pausedIds,
            currentDeviceId = syncSettings.deviceId,
            contributionDisplayOrder = { type -> connectorContributions[type]?.displayOrder ?: Int.MAX_VALUE },
        )

        val items = (normalItems + placeholderItems)
            .map { item -> item.copy(removalTargets = removalTargetsByDevice[item.deviceId].orEmpty()) }
        val labelsByDevice = disambiguateDeviceLabels(items.associate { it.deviceId to it.baseLabel })

        items
            .map { item -> item.copy(displayLabel = labelsByDevice[item.deviceId] ?: item.baseLabel) }
            .sortedWith(
                compareBy<DashboardVM.DeviceItem> { it.isDegraded }
                    .thenByDescending { it.deviceId == syncSettings.deviceId }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayLabel }
                    .thenBy { it.deviceId.id }
            )
    }

    private val ModuleData<out Any>.orderPrio: Int
        get() = INFO_ORDER.indexOfFirst { it.isInstance(this.data) }


    private fun List<ConnectorDetail>.disambiguateLabels(): List<ConnectorDetail> {
        val peerKeys = map { it.type to it.accountLabel }
        return map { detail ->
            detail.copy(
                accountLabel = disambiguatedAccountLabel(
                    type = detail.type,
                    account = detail.connectorId.account,
                    accountLabel = detail.accountLabel,
                    peerKeys = peerKeys,
                ),
            )
        }
    }

    companion object {
        /**
         * A paused connector's devices screen pops itself the moment it composes (SyncDevicesScreen's
         * isPaused guard), so routing there is a dead end that reads as a flash. Send the user to the
         * sync list instead: that connector's card shows the issue and opens an actions sheet with the
         * resume/repair affordance.
         */
        internal fun connectorNavTarget(
            connectorId: ConnectorId,
            deviceId: DeviceId?,
            isPaused: Boolean,
        ): NavigationDestination = when {
            isPaused -> Nav.Sync.List
            else -> Nav.Sync.Devices(connectorId = connectorId.idString, deviceId = deviceId?.id)
        }

        /**
         * Sync is configured and healthy, but this device has no peers — the user set up a
         * backend but never reached the actual goal (a second device).
         *
         * Mutually exclusive with the sync-setup card by construction: that one requires
         * `connectorCount == 0`, this one `> 0`.
         *
         * Deliberately NOT gated on busy: busy toggles on every periodic sync and would blink
         * the card. First-sync flicker is prevented by requiring every active connector to
         * have completed a sync (`lastSyncAt != null`), and erroring connectors suppress the
         * card entirely.
         */
        internal fun isSyncedButAlone(
            connectorCount: Int,
            activeConnectorCount: Int,
            activeSyncedCount: Int,
            activeErrorCount: Int,
            knownPeerCount: Int,
            visiblePeerCount: Int,
        ): Boolean = connectorCount > 0 &&
            activeConnectorCount > 0 &&
            activeSyncedCount == activeConnectorCount &&
            activeErrorCount == 0 &&
            knownPeerCount == 0 &&
            visiblePeerCount == 0

        internal fun buildSyncHintCtx(
            connectorCount: Int,
            activeStates: Collection<SyncConnectorState>,
            allStates: Collection<SyncConnectorState>,
            snoozedCards: Set<DashboardCardSnoozer.Card>,
            selfDeviceId: DeviceId,
        ): SyncHintCtx = SyncHintCtx(
            connectorCount = connectorCount,
            activeConnectorCount = activeStates.size,
            activeSyncedCount = activeStates.count { it.lastSyncAt != null },
            activeErrorCount = activeStates.count { it.lastError != null },
            knownPeerIds = allStates
                .flatMap { s -> s.deviceMetadata.map { it.deviceId } }
                .toSet() - selfDeviceId,
            snoozedCards = snoozedCards,
        )

        internal fun buildDeviceInfos(
            item: DeviceItem,
            allIssues: List<ConnectorIssue>,
        ): List<ConnectorIssue> {
            return allIssues
                .filter { it.deviceId == item.deviceId }
                .sortedBy { if (it.severity == IssueSeverity.ERROR) 0 else 1 }
        }

        /**
         * Single dashboard-issue projection. Folds three rules:
         * - file-share globally disabled → drop `LegacyEncryptionAccount`
         * - device reachable via at least one blob-capable connector → drop
         *   `LegacyEncryptionAccount` for that device (the warning text claims
         *   "file sharing unavailable on this device", but the modern connector
         *   makes it available; only the legacy account is the limitation, and
         *   that account already surfaces its own issue under Sync Services)
         * - connector paused → drop its issues, EXCEPT
         *   `CurrentDeviceNotRegistered`, which is the auth-issue pause itself
         *   and must remain visible to drive recovery
         */
        internal fun projectDashboardIssues(
            allIssues: List<ConnectorIssue>,
            fileShareEnabled: Boolean,
            pausedIds: Set<ConnectorId>,
            blobReachableDeviceIds: Set<DeviceId>,
        ): List<ConnectorIssue> = allIssues
            .filterNot { !fileShareEnabled && it is OctiServerIssue.LegacyEncryptionAccount }
            .filterNot {
                it is OctiServerIssue.LegacyEncryptionAccount &&
                    it.deviceId in blobReachableDeviceIds
            }
            .filter {
                it.connectorId !in pausedIds || it is OctiServerIssue.CurrentDeviceNotRegistered
            }

        /**
         * Devices known to at least one blob-capable connector, by intersecting
         * each connector's `deviceMetadata` with `blobCapableConnectorIds`. Used
         * by the dashboard projection to suppress the legacy-encryption warning
         * when a modern connector covers the same device.
         */
        internal fun blobReachableDeviceIds(
            connectorsAndStates: List<Pair<ConnectorId, SyncConnectorState>>,
            blobCapableConnectorIds: Set<ConnectorId>,
        ): Set<DeviceId> = connectorsAndStates
            .asSequence()
            .filter { (id, _) -> id in blobCapableConnectorIds }
            .flatMap { (_, state) -> state.deviceMetadata.asSequence().map { it.deviceId } }
            .toSet()

        /**
         * Newest sighting per device across every active connector's state.
         *
         * Flattened rather than joined per connector: a device can be reported by more than one
         * connector, and the freshest sighting wins no matter which one saw it.
         */
        internal fun lastSeenByDevice(
            states: Collection<SyncConnectorState>,
        ): Map<DeviceId, Instant> = states
            .flatMap { it.deviceMetadata }
            .mapNotNull { metadata -> metadata.lastSeen?.let { metadata.deviceId to it } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, sightings) -> sightings.max() }

        /** Most-optimistic-first: a holder that may still deliver data outranks a settled one. */
        private val placeholderKindOptimism = listOf(
            PlaceholderData.Kind.SYNCING,
            PlaceholderData.Kind.UNVERIFIED,
            PlaceholderData.Kind.DEGRADED,
        )

        /**
         * Most-useful-wins comparator for picking which connector's view of a device the
         * placeholder card shows:
         *  1. Prefer non-null `label` so the card doesn't fall back to `deviceId.shortLabel`.
         *  2. Newer `lastSeen` wins.
         *  3. Stable tie-break by `connectorId.idString` so the displayed connector and the
         *     `goToDeviceDetails(connectorId, deviceId)` navigation target don't flicker
         *     across emissions when timestamps are equal/null.
         */
        private val placeholderCandidateOrder: Comparator<Pair<ConnectorId, DeviceMetadata>> =
            compareBy<Pair<ConnectorId, DeviceMetadata>> { (_, m) -> if (m.label != null) 0 else 1 }
                .thenByDescending { (_, m) -> m.lastSeen ?: Instant.DISTANT_PAST }
                .thenBy { (id, _) -> id.idString }

        /**
         * Build placeholder device items (devices known to a connector but lacking module data).
         *
         * Deduplicates across connectors: the dashboard's LazyVerticalGrid keys items by
         * deviceId, so the same device appearing in multiple connectors' deviceMetadata
         * would otherwise crash with "Key … was already used".
         *
         * Per (device, connector) holder the verdict is:
         *  - no full read completed + connector currently reading → [PlaceholderData.Kind.SYNCING]
         *  - no full read completed + idle → [PlaceholderData.Kind.UNVERIFIED]
         *  - full read completed less than [settleWindow] ago → [PlaceholderData.Kind.SYNCING]
         *    (covers the ingestion lag between a connector publishing its snapshot and the module
         *    repos reflecting it)
         *  - full read completed and settled → [PlaceholderData.Kind.DEGRADED]
         *
         * Across holders the most optimistic verdict wins (SYNCING > UNVERIFIED > DEGRADED): a
         * connector that is still reading may yet deliver the payload, so one settled holder must
         * not paint the device as broken.
         *
         * The [gracePeriod] on `addedAt` only applies in the degraded case, and is evaluated per
         * holder: holders that added the device less than [gracePeriod] ago are dropped from the
         * winner selection, and the device is omitted entirely only if no out-of-grace holder
         * remains. A `null` `addedAt` counts as out-of-grace.
         */
        internal fun buildPlaceholderDeviceItems(
            now: Instant,
            connectorMetadata: Map<ConnectorId, List<DeviceMetadata>>,
            lastFullReadAt: Map<ConnectorId, Instant?>,
            readingConnectorIds: Set<ConnectorId>,
            normalDeviceIds: Set<DeviceId>,
            currentDeviceId: DeviceId,
            gracePeriod: Duration,
            settleWindow: Duration,
        ): List<DeviceItem> = connectorMetadata.entries
            .flatMap { (connectorId, metadataList) ->
                metadataList
                    .filter { meta -> meta.deviceId !in normalDeviceIds && meta.deviceId != currentDeviceId }
                    .map { meta -> connectorId to meta }
            }
            .groupBy { (_, meta) -> meta.deviceId }
            .mapNotNull { (_, candidates) ->
                val verdicts = candidates.map { candidate ->
                    val (connectorId, _) = candidate
                    val readAt = lastFullReadAt[connectorId]
                    val kind = when {
                        readAt == null && connectorId in readingConnectorIds -> PlaceholderData.Kind.SYNCING
                        readAt == null -> PlaceholderData.Kind.UNVERIFIED
                        (now - readAt) < settleWindow -> PlaceholderData.Kind.SYNCING
                        else -> PlaceholderData.Kind.DEGRADED
                    }
                    candidate to kind
                }

                val winningKind = placeholderKindOptimism.first { kind -> verdicts.any { it.second == kind } }
                val winners = verdicts.filter { it.second == winningKind }.map { it.first }

                // Grace is evaluated per holder, before the display-metadata tie-break: a holder
                // that has known this device for longer than the grace period proves it isn't
                // freshly added, no matter which holder would win on label/lastSeen.
                val eligible = if (winningKind == PlaceholderData.Kind.DEGRADED) {
                    winners.filter { (_, meta) -> meta.addedAt?.let { (now - it) >= gracePeriod } != false }
                } else {
                    winners
                }
                // Freshly added peer that genuinely has no data yet — omit the card entirely
                // instead of showing a placeholder for it.
                if (eligible.isEmpty()) return@mapNotNull null

                val (connectorId, meta) = eligible.minWith(placeholderCandidateOrder)

                DeviceItem(
                    now = now,
                    deviceId = meta.deviceId,
                    meta = null,
                    moduleItems = emptyList(),
                    isCollapsed = false,
                    isLimited = false,
                    isCurrentDevice = false,
                    placeholder = PlaceholderData(
                        kind = winningKind,
                        connectorId = connectorId,
                        metadata = meta,
                    ),
                )
            }

        /**
         * Per-device list of connectors that hold the device, with disambiguated account labels.
         * Drives the "Remove device" overflow entry / picker dialog on dashboard device cards.
         *
         * The current device is excluded — self-disconnect lives in the connector ActionsSheet,
         * not in this dashboard entry. Paused connectors are kept on the target with
         * `isPaused = true` so callers can choose whether to filter (the screen does, because
         * navigating to a paused connector's devices screen bounces back).
         *
         * Targets are sorted by [contributionDisplayOrder] then case-insensitive account label.
         * Unknown connector types land last via `Int.MAX_VALUE`.
         */
        internal fun buildRemovalTargetsByDevice(
            activeConnectors: List<SyncConnector>,
            connectorMetadata: Map<ConnectorId, List<DeviceMetadata>>,
            pausedConnectorIds: Set<ConnectorId>,
            currentDeviceId: DeviceId,
            contributionDisplayOrder: (ConnectorType) -> Int,
        ): Map<DeviceId, List<DeviceRemovalTarget>> {
            val peerKeys = activeConnectors.map { it.identifier.type to it.accountLabel }
            val labelByConnector: Map<ConnectorId, String> = activeConnectors.associate { c ->
                c.identifier to disambiguatedAccountLabel(
                    type = c.identifier.type,
                    account = c.identifier.account,
                    accountLabel = c.accountLabel,
                    peerKeys = peerKeys,
                )
            }
            return connectorMetadata.entries
                .flatMap { (cid, metas) -> metas.map { it.deviceId to cid } }
                .filter { (deviceId, _) -> deviceId != currentDeviceId }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, cids) ->
                    cids
                        .map { cid ->
                            DeviceRemovalTarget(
                                connectorId = cid,
                                type = cid.type,
                                accountLabel = labelByConnector[cid].orEmpty(),
                                isPaused = cid in pausedConnectorIds,
                            )
                        }
                        .sortedWith(
                            compareBy<DeviceRemovalTarget> { contributionDisplayOrder(it.type) }
                                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.accountLabel },
                        )
                }
        }

        private val INFO_ORDER = listOf(
            PowerInfo::class,
            ConnectivityInfo::class,
            WifiInfo::class,
            ClipboardInfo::class,
            FileShareInfo::class,
            RemoteNotificationSnapshot::class,
            AppsInfo::class,
        )
        private val ALL_MODULE_IDS = setOf(
            "eu.darken.octi.module.core.power",
            "eu.darken.octi.module.core.wifi",
            "eu.darken.octi.module.core.connectivity",
            "eu.darken.octi.module.core.notifications",
            "eu.darken.octi.module.core.apps",
            "eu.darken.octi.module.core.clipboard",
            "eu.darken.octi.module.core.files",
            MetaModule.MODULE_ID.id,
        )
        /**
         * How long after a connector's full read we still treat a missing payload as "in flight".
         *
         * Only covers the ingestion lag between a connector publishing its snapshot and
         * [ModuleManager.byDevice] reflecting it (disk save → deserialize → per-module repo
         * update). Window expiry isn't polled — it's observed on the next UI tick or any other
         * `combine` source change, so the imprecision can only ever delay the degraded verdict.
         */
        internal val PLACEHOLDER_SETTLE_WINDOW: Duration = 3.seconds

        private const val DEVICE_LIMIT = 3
        private val WIFI_PERMISSIONS = setOf(Permission.ACCESS_FINE_LOCATION, Permission.ACCESS_COARSE_LOCATION)

        private val TAG = logTag("Dashboard", "Fragment", "VM")
    }
}
