package org.mewx.nc

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.db.TransferDirection
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.FlowRunner
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.engine.InteractiveSocketSession
import org.mewx.nc.engine.RawTcpFileSender
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.SessionMode
import org.mewx.nc.engine.TcpFileReceiver
import org.mewx.nc.network.LanDiscoveryEngine
import org.mewx.nc.network.LocalNetworkBinder
import org.mewx.nc.ui.stream.TransferCoordinator

class AppContainer(application: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val networkBinder: LocalNetworkBinder = LocalNetworkBinder(application)
    val repository: NetcatRepository = NetcatRepository(application)
    val tcpSender: RawTcpFileSender = RawTcpFileSender(networkBinder)
    val remoteSourceFetcher: RemoteSourceFetcher = DefaultRemoteSourceFetcher()
    val flowRunner: FlowRunner = FlowRunner(tcpSender, networkBinder)
    val tcpReceiver: TcpFileReceiver = TcpFileReceiver()
    val lanDiscovery: LanDiscoveryEngine = LanDiscoveryEngine(networkBinder)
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
        flowRunner = flowRunner
    )
}

class NetcatApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTerminate() {
        super.onTerminate()
        if (::container.isInitialized) {
            container.terminalSession.close()
            container.networkBinder.close()
        }
    }
}
