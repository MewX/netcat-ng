package org.mewx.nc.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface EndpointDao {
    @Query("SELECT * FROM endpoints ORDER BY sortOrder ASC, createdAtMs DESC")
    fun observeAll(): Flow<List<EndpointEntity>>

    @Query("SELECT * FROM endpoints ORDER BY sortOrder ASC, createdAtMs DESC")
    suspend fun getAll(): List<EndpointEntity>

    @Query("SELECT * FROM endpoints WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): EndpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(endpoint: EndpointEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(endpoints: List<EndpointEntity>)

    @Query("UPDATE endpoints SET lastRttMs = :rttMs WHERE id = :id")
    suspend fun updateRtt(id: String, rttMs: Long?)

    @Query("DELETE FROM endpoints WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BinarySourceDao {
    @Query("SELECT * FROM binary_sources ORDER BY sortOrder ASC, updatedAtMs DESC")
    fun observeAll(): Flow<List<BinarySourceEntity>>

    @Query("SELECT * FROM binary_sources ORDER BY sortOrder ASC, updatedAtMs DESC")
    suspend fun getAll(): List<BinarySourceEntity>

    @Query("SELECT * FROM binary_sources WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BinarySourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: BinarySourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(sources: List<BinarySourceEntity>)

    @Query("DELETE FROM binary_sources WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM binary_sources WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

@Dao
interface FlowDao {
    @Transaction
    @Query("SELECT * FROM flows ORDER BY sortOrder ASC, createdAtMs DESC")
    fun observeAllWithSteps(): Flow<List<FlowWithSteps>>

    @Transaction
    @Query("SELECT * FROM flows ORDER BY sortOrder ASC, createdAtMs DESC")
    suspend fun getAllWithSteps(): List<FlowWithSteps>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFlow(flow: FlowEntity)

    @Query("DELETE FROM flow_steps WHERE flowId = :flowId")
    suspend fun deleteStepsForFlow(flowId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSteps(steps: List<FlowStepEntity>)

    @Transaction
    suspend fun saveFlowWithSteps(flow: FlowEntity, steps: List<FlowStepEntity>) {
        upsertFlow(flow)
        deleteStepsForFlow(flow.id)
        if (steps.isNotEmpty()) {
            insertSteps(steps.mapIndexed { idx, s -> s.copy(id = 0L, flowId = flow.id, stepOrder = idx) })
        }
    }

    @Query("DELETE FROM flows WHERE id = :id")
    suspend fun deleteFlowById(id: String)
}

@Dao
interface TerminalMacroDao {
    @Query("SELECT * FROM terminal_macros ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<TerminalMacroEntity>>

    @Query("SELECT * FROM terminal_macros ORDER BY sortOrder ASC")
    suspend fun getAll(): List<TerminalMacroEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(macro: TerminalMacroEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(macros: List<TerminalMacroEntity>)

    @Query("DELETE FROM terminal_macros WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TransferHistoryDao {
    @Query("SELECT * FROM transfer_history ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<TransferHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: TransferHistoryEntity): Long

    @Query("DELETE FROM transfer_history")
    suspend fun clearAll()

    @Query("DELETE FROM transfer_history WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PresetPackDao {
    @Query("SELECT * FROM preset_packs ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<SavedPresetPackEntity>>

    @Query("SELECT * FROM preset_packs ORDER BY updatedAtMs DESC")
    suspend fun getAll(): List<SavedPresetPackEntity>

    @Query("SELECT * FROM preset_packs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SavedPresetPackEntity?

    @Query("SELECT * FROM preset_packs WHERE sourceUrl = :url LIMIT 1")
    suspend fun findBySourceUrl(url: String): SavedPresetPackEntity?

    @Query("SELECT * FROM preset_packs WHERE sourceUrl IS NULL AND name = :name LIMIT 1")
    suspend fun findLocalByName(name: String): SavedPresetPackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pack: SavedPresetPackEntity)

    @Query("DELETE FROM preset_packs WHERE id = :id")
    suspend fun deleteById(id: String)
}
