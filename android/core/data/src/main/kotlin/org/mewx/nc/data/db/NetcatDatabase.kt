package org.mewx.nc.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        EndpointEntity::class,
        BinarySourceEntity::class,
        FlowEntity::class,
        FlowStepEntity::class,
        TerminalMacroEntity::class,
        TransferHistoryEntity::class
    ],
    version = 1,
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

        fun getInstance(context: Context): NetcatDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NetcatDatabase::class.java,
                    "netcat_ng.db"
                ).build().also { instance = it }
            }
        }
    }
}
