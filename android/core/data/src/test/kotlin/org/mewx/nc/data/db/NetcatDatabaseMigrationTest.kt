package org.mewx.nc.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Validates every Room schema migration hop (`1→2`, `2→3`, `3→4`, `4→5`, `5→6`) and the full
 * chained `1→6` upgrade against exported schema JSONs (`schemas/1.json..6.json`), verifying
 * schema integrity, column defaults, foreign keys, and data backfills across all 7 tables.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NetcatDatabaseMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NetcatDatabase::class.java
    )

    // Trap (Room 2.8.x on Windows): SupportSQLiteDriver validates requested paths with a hardcoded
    // forward-slash check ("/$name"), failing on Windows backslashes unless given the absolute path.
    private fun dbPath(name: String): String =
        ApplicationProvider.getApplicationContext<Context>().getDatabasePath(name).absolutePath

    @Test
    fun migrate1To2BackfillsPinnedTagFromCachedTagAndAddsHistoryVersionTag() {
        val dbName = dbPath("migration-1-2.db")
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                """
                INSERT INTO binary_sources (
                    id, name, kind, tag, uriOrUrl, assetPattern, resolvedFileName, resolvedDownloadUrl,
                    cachedBlobPath, cachedTag, cachedEtag, sizeBytes, sha256Hex, sortOrder, updatedAtMs
                ) VALUES (
                    'src-cached', 'kstuff-ng', 'GITHUB_RELEASE', 'ELF', 'EchoStretch/kstuff-ng',
                    '*.elf', 'kstuff.elf', 'https://dl/kstuff.elf', '/tmp/kstuff.elf', 'v1.8',
                    'etag-1', 2048, 'abcd', 0, 1000
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO binary_sources (
                    id, name, kind, tag, uriOrUrl, assetPattern, resolvedFileName, resolvedDownloadUrl,
                    cachedBlobPath, cachedTag, cachedEtag, sizeBytes, sha256Hex, sortOrder, updatedAtMs
                ) VALUES (
                    'src-uncached', 'Local', 'LOCAL_SAF', 'Local', 'content://doc/1',
                    '*', 'local.bin', '', NULL, NULL, NULL, 512, NULL, 1, 1001
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO transfer_history (
                    id, direction, title, host, port, bytesTransferred, durationMs, sha256Hex,
                    replyPreview, sourceId, endpointId, succeeded, errorMessage, timestampMs
                ) VALUES (
                    1, 'SEND_FILE', 'kstuff-ng', '192.168.1.50', 9021, 2048, 15, 'abcd',
                    NULL, 'src-cached', 'ep-1', 1, NULL, 2000
                )
                """.trimIndent()
            )
            close()
        }

        val dbV2 = helper.runMigrationsAndValidate(dbName, 2, true, NetcatDatabase.MIGRATION_1_2)
        dbV2.query("SELECT id, pinnedTag, latestAvailableSizeBytes, previousSizeBytes FROM binary_sources ORDER BY sortOrder").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("src-cached", c.getString(0))
            assertEquals("v1.8", c.getString(1)) // backfilled from cachedTag!
            assertEquals(-1L, c.getLong(2))
            assertEquals(-1L, c.getLong(3))

            assertTrue(c.moveToNext())
            assertEquals("src-uncached", c.getString(0))
            assertTrue(c.isNull(1))
        }
        dbV2.query("SELECT versionTag FROM transfer_history WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
        }
        dbV2.close()
    }

    @Test
    fun migrateEachIndividualHop2Through6ValidatesSchema() {
        val db23 = dbPath("migration-2-3.db")
        helper.createDatabase(db23, 2).close()
        helper.runMigrationsAndValidate(db23, 3, true, NetcatDatabase.MIGRATION_2_3).close()

        val db34 = dbPath("migration-3-4.db")
        helper.createDatabase(db34, 3).close()
        helper.runMigrationsAndValidate(db34, 4, true, NetcatDatabase.MIGRATION_3_4).close()

        val db45 = dbPath("migration-4-5.db")
        helper.createDatabase(db45, 4).close()
        helper.runMigrationsAndValidate(db45, 5, true, NetcatDatabase.MIGRATION_4_5).close()

        val db56 = dbPath("migration-5-6.db")
        helper.createDatabase(db56, 5).apply {
            execSQL(
                """
                INSERT INTO preset_packs (
                    id, name, description, sourceUrl, rawJson, endpointIdsCsv, sourceIdsCsv,
                    flowIdsCsv, macroIdsCsv, importedAtMs, updatedAtMs
                ) VALUES (
                    'pack-1', 'PS5 Core', 'desc', 'https://nc.mewx.org/presets/ps5-core.ncng.json',
                    '{"schemaVersion":1,"packName":"PS5 Core"}', 'ep-1', 'src-1', '', '', 100, 200
                )
                """.trimIndent()
            )
            close()
        }
        val dbV6 = helper.runMigrationsAndValidate(db56, 6, true, NetcatDatabase.MIGRATION_5_6)
        dbV6.query("SELECT cachedEtag, autoUpdate, lastSyncedAtMs, pendingNewItemsCount, hasUnreviewedUpdate FROM preset_packs WHERE id = 'pack-1'").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
            assertEquals(1, c.getInt(1))
            assertEquals(0L, c.getLong(2))
            assertEquals(0, c.getInt(3))
            assertEquals(0, c.getInt(4))
        }
        dbV6.close()
    }

    @Test
    fun fullChainedMigration1To6PreservesAllTablesAndOpensCleanlyWithRoom() = runBlocking {
        val dbName = dbPath("migration-1-to-6.db")
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                """
                INSERT INTO endpoints (id, name, host, port, bindToWifiLan, halfCloseOnEof, readReplyTimeoutMs, waitForPortTimeoutSec, lastRttMs, sortOrder, createdAtMs)
                VALUES ('ep-1', 'PS5', '192.168.1.50', 9021, 1, 1, 0, 30, 5, 0, 100)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO binary_sources (
                    id, name, kind, tag, uriOrUrl, assetPattern, resolvedFileName, resolvedDownloadUrl,
                    cachedBlobPath, cachedTag, cachedEtag, sizeBytes, sha256Hex, sortOrder, updatedAtMs
                ) VALUES (
                    'src-1', 'kstuff-ng', 'GITHUB_RELEASE', 'PS5 ELF', 'EchoStretch/kstuff-ng',
                    '*kstuff*.elf', 'kstuff.elf', 'https://dl/kstuff.elf', '/files/kstuff.elf', 'v1.4',
                    NULL, 4096, 'deadbeef', 0, 500
                )
                """.trimIndent()
            )
            execSQL("INSERT INTO flows (id, name, description, sortOrder, createdAtMs) VALUES ('flow-1', 'Boot', 'desc', 0, 200)")
            execSQL(
                """
                INSERT INTO flow_steps (id, flowId, stepOrder, stepType, endpointId, sourceId, durationMs, timeoutSec, packetPayload, packetFormat, packetProtocol)
                VALUES (1, 'flow-1', 0, 'SEND_SOURCE', 'ep-1', 'src-1', 0, 30, '', 'UTF8', 'TCP')
                """.trimIndent()
            )
            execSQL("INSERT INTO terminal_macros (id, label, payload, format, lineEnding, sortOrder) VALUES ('m-1', 'PING', 'PING', 'UTF8', 'CRLF', 0)")
            execSQL(
                """
                INSERT INTO transfer_history (
                    id, direction, title, host, port, bytesTransferred, durationMs, sha256Hex,
                    replyPreview, sourceId, endpointId, succeeded, errorMessage, timestampMs
                ) VALUES (1, 'SEND_FILE', 'kstuff-ng', '192.168.1.50', 9021, 4096, 12, 'deadbeef', NULL, 'src-1', 'ep-1', 1, NULL, 900)
                """.trimIndent()
            )
            close()
        }

        helper.runMigrationsAndValidate(
            dbName,
            6,
            true,
            NetcatDatabase.MIGRATION_1_2,
            NetcatDatabase.MIGRATION_2_3,
            NetcatDatabase.MIGRATION_3_4,
            NetcatDatabase.MIGRATION_4_5,
            NetcatDatabase.MIGRATION_5_6
        ).close()

        // Open upgraded database with real Room builder and verify DAOs read migrated data cleanly
        val context = ApplicationProvider.getApplicationContext<Context>()
        val roomDb = Room.databaseBuilder(context, NetcatDatabase::class.java, dbName)
            .addMigrations(
                NetcatDatabase.MIGRATION_1_2,
                NetcatDatabase.MIGRATION_2_3,
                NetcatDatabase.MIGRATION_3_4,
                NetcatDatabase.MIGRATION_4_5,
                NetcatDatabase.MIGRATION_5_6
            )
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals("PS5", roomDb.endpointDao().getAll().single().name)
            val src = roomDb.binarySourceDao().getById("src-1")!!
            assertEquals("v1.4", src.pinnedTag)
            assertEquals(UpstreamSyncStatus.NORMAL, src.upstreamStatusEnum())
            assertNull(src.redirectedRepo)
            assertEquals(1, roomDb.flowDao().getAllWithSteps().single().steps.size)
            assertEquals("PING", roomDb.terminalMacroDao().getAll().single().label)
            assertEquals(1, roomDb.transferHistoryDao().observeRecent().first().size)
            assertFalse(roomDb.presetPackDao().getAll().isNotEmpty())
        } finally {
            roomDb.close()
        }
    }
}
