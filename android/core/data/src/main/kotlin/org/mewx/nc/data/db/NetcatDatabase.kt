package org.mewx.nc.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        EndpointEntity::class,
        BinarySourceEntity::class,
        FlowEntity::class,
        FlowStepEntity::class,
        TerminalMacroEntity::class,
        TransferHistoryEntity::class,
        SavedPresetPackEntity::class
    ],
    version = 6,
    exportSchema = true
)
abstract class NetcatDatabase : RoomDatabase() {
    abstract fun endpointDao(): EndpointDao
    abstract fun binarySourceDao(): BinarySourceDao
    abstract fun flowDao(): FlowDao
    abstract fun terminalMacroDao(): TerminalMacroDao
    abstract fun transferHistoryDao(): TransferHistoryDao
    abstract fun presetPackDao(): PresetPackDao

    companion object {
        @Volatile
        private var instance: NetcatDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN pinnedTag TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN latestAvailableTag TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN latestAvailableFileName TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN latestAvailableDownloadUrl TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN latestAvailableSizeBytes INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN lastCheckedAtMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN previousTag TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN previousFileName TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN previousBlobPath TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN previousSha256Hex TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN previousSizeBytes INTEGER NOT NULL DEFAULT -1")
                db.execSQL("UPDATE binary_sources SET pinnedTag = cachedTag WHERE cachedTag IS NOT NULL")
                db.execSQL("ALTER TABLE transfer_history ADD COLUMN versionTag TEXT")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN pinnedAssetUpdatedAt TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN upstreamStatus TEXT NOT NULL DEFAULT 'NORMAL'")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN latestAvailableSha256Hex TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN latestAvailableUpdatedAt TEXT")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN upstreamStatusDetail TEXT")
                db.execSQL("ALTER TABLE binary_sources ADD COLUMN redirectedRepo TEXT")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `preset_packs` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `sourceUrl` TEXT,
                        `rawJson` TEXT NOT NULL,
                        `endpointIdsCsv` TEXT NOT NULL,
                        `sourceIdsCsv` TEXT NOT NULL,
                        `flowIdsCsv` TEXT NOT NULL,
                        `macroIdsCsv` TEXT NOT NULL,
                        `importedAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE preset_packs ADD COLUMN cachedEtag TEXT")
                db.execSQL("ALTER TABLE preset_packs ADD COLUMN autoUpdate INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE preset_packs ADD COLUMN lastSyncedAtMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE preset_packs ADD COLUMN pendingNewItemsCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE preset_packs ADD COLUMN hasUnreviewedUpdate INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): NetcatDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NetcatDatabase::class.java,
                    "netcat_ng.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
