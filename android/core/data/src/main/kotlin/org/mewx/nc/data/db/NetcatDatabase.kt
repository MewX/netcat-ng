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
        TransferHistoryEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class NetcatDatabase : RoomDatabase() {
    abstract fun endpointDao(): EndpointDao
    abstract fun binarySourceDao(): BinarySourceDao
    abstract fun flowDao(): FlowDao
    abstract fun terminalMacroDao(): TerminalMacroDao
    abstract fun transferHistoryDao(): TransferHistoryDao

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

        fun getInstance(context: Context): NetcatDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NetcatDatabase::class.java,
                    "netcat_ng.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
