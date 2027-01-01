package org.mewx.nc

import android.app.Application
import android.content.Context
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.SavedPresetPackEntity
import org.mewx.nc.data.db.TerminalMacroEntity
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.FlowRunner
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.InteractiveSocketSession
import org.mewx.nc.engine.RawTcpFileSender
import org.mewx.nc.engine.RawUdpFileSender
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.SessionMode
import org.mewx.nc.engine.TargetConnectionGate
import org.mewx.nc.engine.TcpFileReceiver
import org.mewx.nc.flavor.FlavorReviewPlatform
import org.mewx.nc.flavor.PlayReviewGateway
import org.mewx.nc.network.LanDiscoveryEngine
import org.mewx.nc.network.LocalNetworkBinder
import org.mewx.nc.ui.components.TargetProbeStatus
import org.mewx.nc.ui.stream.TransferCoordinator
import org.mewx.nc.ui.stream.hasInternetCapability
import java.io.File

data class CachedTargetProbe(
    val endpointKey: String,
    val status: TargetProbeStatus,
    val checkedAtMs: Long
)

class AppContainer(
    application: Application,
    val networkBinder: LocalNetworkBinder = LocalNetworkBinder(application),
    val storageRootDir: File = File(application.applicationContext.filesDir, "pinned_blobs"),
    val repository: NetcatRepository = NetcatRepository(
        context = application,
        storageRootDir = storageRootDir
    ),
    val targetGate: TargetConnectionGate = TargetConnectionGate(),
    val remoteSourceFetcher: RemoteSourceFetcher = DefaultRemoteSourceFetcher(),
    val playReviewGateway: PlayReviewGateway = FlavorReviewPlatform,
    val hasInternetCheck: (Context) -> Boolean = ::hasInternetCapability,
    val clockMs: () -> Long = System::currentTimeMillis,
    val reviewSettleDelayMs: Long = DEFAULT_REVIEW_SETTLE_DELAY_MS,
    runStartupDedup: Boolean = true
) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Hot app-scoped StateFlows keep the latest DB/DataStore snapshot in memory across tab
    // switches and Settings visits so returning to Stream/Hosts NEVER flashes empty placeholders.
    // Trap: loadedSettingsState starts as null until DataStore completes its first read, preventing
    // MainActivity from flashing OnboardingScreen on cold start for returning users.
    val loadedSettingsState: StateFlow<AppSettingsState?> = repository.settings
        .stateIn(appScope, SharingStarted.Eagerly, null)
    val settingsState: StateFlow<AppSettingsState> = loadedSettingsState
        .filterNotNull()
        .stateIn(appScope, SharingStarted.Eagerly, AppSettingsState())
    val endpointsState: StateFlow<List<EndpointEntity>> = repository.endpoints
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())
    val binarySourcesState: StateFlow<List<BinarySourceEntity>> = repository.binarySources
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())
    val flowsState: StateFlow<List<FlowWithSteps>> = repository.flows
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())
    val macrosState: StateFlow<List<TerminalMacroEntity>> = repository.macros
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())
    val historyState: StateFlow<List<TransferHistoryEntity>> = repository.history
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())
    val savedPresetPacksState: StateFlow<List<SavedPresetPackEntity>> = repository.savedPresetPacks
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    init {
        if (runStartupDedup) {
            appScope.launch {
                runCatching { repository.deduplicateSavedPresetPacks() }
            }
        }
    }

    // Cached reachability per endpoint key so switching back to Stream displays the last known
    // Connected / NotAnswering state immediately without flashing "Checking…".
    private val _cachedTargetProbes = MutableStateFlow<Map<String, CachedTargetProbe>>(emptyMap())
    val cachedTargetProbes: StateFlow<Map<String, CachedTargetProbe>> = _cachedTargetProbes.asStateFlow()

    fun recordTargetProbe(
        endpointKey: String,
        status: TargetProbeStatus,
        nowMs: Long = System.currentTimeMillis()
    ) {
        _cachedTargetProbes.update { current ->
            val existing = current[endpointKey]
            // Avoid unnecessary churn if an identical status was just recorded
            if (existing != null && existing.status == status && (nowMs - existing.checkedAtMs) < 1_000L) {
                current
            } else {
                current + (endpointKey to CachedTargetProbe(endpointKey, status, nowMs))
            }
        }
    }

    fun clearCachedTargetProbes() {
        _cachedTargetProbes.value = emptyMap()
    }

    companion object {
        const val PROBE_CACHE_TTL_MS: Long = 10_000L
        const val DEFAULT_REVIEW_SETTLE_DELAY_MS: Long = 1_200L

        fun endpointProbeKey(endpoint: EndpointEntity): String =
            "${endpoint.id}|${endpoint.host}|${endpoint.port}|${endpoint.bindToWifiLan}"

        fun shouldRunImmediateBackgroundProbe(
            cached: CachedTargetProbe?,
            nowMs: Long
        ): Boolean {
            if (cached == null) return true
            return (nowMs - cached.checkedAtMs) >= PROBE_CACHE_TTL_MS
        }
    }
    val tcpSender: RawTcpFileSender = RawTcpFileSender(networkBinder, targetGate)
    val udpSender: RawUdpFileSender = RawUdpFileSender(networkBinder)
    val flowRunner: FlowRunner = FlowRunner(tcpSender, networkBinder)
    val tcpReceiver: TcpFileReceiver = TcpFileReceiver()
    val lanDiscovery: LanDiscoveryEngine = LanDiscoveryEngine(networkBinder, targetGate = targetGate)
    val terminalSession: InteractiveSocketSession = InteractiveSocketSession(
        socketProvider = networkBinder,
        onSessionEnded = { summary ->
            appScope.launch {
                val proto = if (summary.mode == SessionMode.UDP_CLIENT || summary.mode == SessionMode.UDP_SERVER) {
                    "UDP"
                } else {
                    "TCP"
                }
                repository.recordHistory(
                    TransferHistoryEntity(
                        direction = TransferDirection.TERMINAL_SESSION.name,
                        title = "Terminal ($proto)",
                        host = summary.host,
                        port = summary.port,
                        bytesTransferred = summary.txBytes + summary.rxBytes,
                        durationMs = summary.durationMs,
                        replyPreview = "TX ${HexCodec.formatBytesReadable(summary.txBytes)} • RX ${HexCodec.formatBytesReadable(summary.rxBytes)}",
                        succeeded = summary.succeeded,
                        errorMessage = summary.errorMessage
                    )
                )
            }
        }
    )
    val transferCoordinator: TransferCoordinator = TransferCoordinator(
        context = application,
        repository = repository,
        sender = tcpSender,
        remoteFetcher = remoteSourceFetcher,
        flowRunner = flowRunner,
        udpSender = udpSender,
        targetGate = targetGate,
        storageRootDir = storageRootDir
    )

    fun close() {
        appScope.cancel()
        transferCoordinator.close()
        terminalSession.close()
        networkBinder.close()
    }

    @VisibleForTesting
    internal suspend fun closeAndJoinForTest() {
        close()
        appScope.coroutineContext[kotlinx.coroutines.Job]?.join()
    }
}

class NetcatApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /**
     * Replaces the process container with a test-isolated instance (in-memory Room DB,
     * isolated temp DataStore, fake RemoteSourceFetcher) and closes the previous container.
     */
    @VisibleForTesting
    internal fun replaceContainerForTest(newContainer: AppContainer) {
        if (::container.isInitialized && container !== newContainer) {
            container.close()
        }
        container = newContainer
    }

    override fun onTerminate() {
        super.onTerminate()
        if (::container.isInitialized) {
            container.close()
        }
    }
}
