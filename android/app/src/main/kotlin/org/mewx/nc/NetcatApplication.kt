package org.mewx.nc

import android.app.Application
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import org.mewx.nc.engine.FlowRunner
import org.mewx.nc.engine.InteractiveSocketSession
import org.mewx.nc.engine.RawTcpFileSender
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.TcpFileReceiver
import org.mewx.nc.network.LanDiscoveryEngine
import org.mewx.nc.network.LocalNetworkBinder
import org.mewx.nc.ui.stream.TransferCoordinator

class AppContainer(application: Application) {
    val networkBinder: LocalNetworkBinder = LocalNetworkBinder(application)
    val repository: NetcatRepository = NetcatRepository(application)
    val tcpSender: RawTcpFileSender = RawTcpFileSender(networkBinder)
    val remoteSourceFetcher: RemoteSourceFetcher = DefaultRemoteSourceFetcher()
    val flowRunner: FlowRunner = FlowRunner(tcpSender, networkBinder)
    val tcpReceiver: TcpFileReceiver = TcpFileReceiver()
    val lanDiscovery: LanDiscoveryEngine = LanDiscoveryEngine(networkBinder)
    val terminalSession: InteractiveSocketSession = InteractiveSocketSession(networkBinder)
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
