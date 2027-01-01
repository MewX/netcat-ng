package org.mewx.nc.testing

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.rules.ExternalResource
import org.mewx.nc.AppContainer
import org.mewx.nc.NetcatApplication
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.db.NetcatDatabase
import org.mewx.nc.data.prefs.AppPreferencesStore
import org.mewx.nc.engine.TargetConnectionGate
import org.mewx.nc.engine.testing.FakeRemoteSourceFetcher
import org.mewx.nc.flavor.FlavorReviewPlatform
import org.mewx.nc.flavor.PlayReviewGateway
import org.mewx.nc.service.TransferForegroundService
import org.mewx.nc.ui.stream.hasInternetCapability
import java.io.File
import java.nio.file.Files

/**
 * JUnit 4 rule that isolates each `:app` Robolectric test with:
 * - a fresh in-memory [NetcatDatabase]
 * - a fresh temp-folder DataStore-backed [AppPreferencesStore]
 * - a dedicated temp `pinned_blobs` directory
 * - a programmable [FakeRemoteSourceFetcher]
 * - clean teardown of [AppContainer], [NetcatDatabase], DataStore scope, and [TransferForegroundService.cancelHandler]
 */
class TestAppRule(
    private val runStartupDedup: Boolean = false,
    private val playReviewGateway: PlayReviewGateway = FlavorReviewPlatform,
    private val hasInternetCheck: (Context) -> Boolean = ::hasInternetCapability,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val reviewSettleDelayMs: Long = AppContainer.DEFAULT_REVIEW_SETTLE_DELAY_MS
) : ExternalResource() {

    lateinit var app: NetcatApplication
        private set
    lateinit var tempDir: File
        private set
    lateinit var storageRootDir: File
        private set
    lateinit var db: NetcatDatabase
        private set
    lateinit var prefsStore: AppPreferencesStore
        private set
    lateinit var repository: NetcatRepository
        private set
    lateinit var fakeFetcher: FakeRemoteSourceFetcher
        private set
    lateinit var targetGate: TargetConnectionGate
        private set
    lateinit var container: AppContainer
        private set

    private lateinit var dataStoreScope: CoroutineScope

    override fun before() {
        app = ApplicationProvider.getApplicationContext()
        tempDir = Files.createTempDirectory("ncng-app-test").toFile()
        storageRootDir = File(tempDir, "pinned_blobs").apply { mkdirs() }

        db = Room.inMemoryDatabaseBuilder(app, NetcatDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = AppPreferencesStore.createCorruptionHandler(),
            scope = dataStoreScope,
            produceFile = { File(tempDir, "test_prefs.preferences_pb") }
        )
        prefsStore = AppPreferencesStore(dataStore)
        repository = NetcatRepository(
            context = app,
            db = db,
            prefs = prefsStore,
            storageRootDir = storageRootDir
        )
        fakeFetcher = FakeRemoteSourceFetcher()
        targetGate = TargetConnectionGate()
        container = AppContainer(
            application = app,
            storageRootDir = storageRootDir,
            repository = repository,
            targetGate = targetGate,
            remoteSourceFetcher = fakeFetcher,
            playReviewGateway = playReviewGateway,
            hasInternetCheck = hasInternetCheck,
            clockMs = clockMs,
            reviewSettleDelayMs = reviewSettleDelayMs,
            runStartupDedup = runStartupDedup
        )
        app.replaceContainerForTest(container)
    }

    override fun after() {
        // Trap: await appScope cancellation before closing the in-memory Room DB so hot
        // stateIn(appScope) DAO collectors cannot throw "connection pool has been closed" on
        // Dispatchers.IO after the test ends.
        runCatching {
            runBlocking {
                withTimeoutOrNull(2_000L) { container.closeAndJoinForTest() }
            }
        }
        runCatching { TransferForegroundService.cancelHandler = null }
        runCatching { db.close() }
        runCatching { dataStoreScope.cancel() }
        runCatching { tempDir.deleteRecursively() }
    }
}
