package org.mewx.nc.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.Flow
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.NetcatDatabase
import org.mewx.nc.data.db.TerminalMacroEntity
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.data.prefs.AppPreferencesStore
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.data.preset.PresetPackV1
import java.io.File
import java.util.UUID

data class SafFileMetadata(
    val displayName: String,
    val sizeBytes: Long
)

data class PresetImportSummary(
    val packName: String,
    val endpointsCount: Int,
    val sourcesCount: Int,
    val flowsCount: Int,
    val macrosCount: Int
)

class NetcatRepository(
    private val context: Context,
    private val db: NetcatDatabase = NetcatDatabase.getInstance(context),
    private val prefs: AppPreferencesStore = AppPreferencesStore(context)
) {
    val settings: Flow<AppSettingsState> = prefs.settings
    val endpoints: Flow<List<EndpointEntity>> = db.endpointDao().observeAll()
    val binarySources: Flow<List<BinarySourceEntity>> = db.binarySourceDao().observeAll()
    val flows: Flow<List<FlowWithSteps>> = db.flowDao().observeAllWithSteps()
    val macros: Flow<List<TerminalMacroEntity>> = db.terminalMacroDao().observeAll()
    val history: Flow<List<TransferHistoryEntity>> = db.transferHistoryDao().observeRecent()

    // Preferences
    suspend fun completeOnboarding(
        workspaceMode: WorkspaceMode,
        modules: EnabledModules,
        style: AppThemeStyle,
        darkMode: DarkModePreference
    ) = prefs.completeOnboarding(workspaceMode, modules, style, darkMode)

    suspend fun setWorkspaceMode(mode: WorkspaceMode) = prefs.setWorkspaceMode(mode)
    suspend fun setEnabledModules(modules: EnabledModules) = prefs.setEnabledModules(modules)
    suspend fun setThemeStyle(style: AppThemeStyle) = prefs.setThemeStyle(style)
    suspend fun setDarkMode(mode: DarkModePreference) = prefs.setDarkMode(mode)
    suspend fun setSelectedEndpointId(id: String?) = prefs.setSelectedEndpointId(id)
    suspend fun updateDefaultStreamOptions(bindWifi: Boolean, halfClose: Boolean, replyMs: Int, waitPortSec: Int) =
        prefs.updateDefaultStreamOptions(bindWifi, halfClose, replyMs, waitPortSec)
    suspend fun setAutoCheckUpdatesDaily(enabled: Boolean) = prefs.setAutoCheckUpdatesDaily(enabled)
    suspend fun setLastAutoUpdateCheckMs(timestampMs: Long) = prefs.setLastAutoUpdateCheckMs(timestampMs)

    // Endpoints
    suspend fun saveEndpoint(endpoint: EndpointEntity) = db.endpointDao().upsert(endpoint)
    suspend fun updateEndpointRtt(id: String, rttMs: Long?) = db.endpointDao().updateRtt(id, rttMs)
    suspend fun deleteEndpoint(id: String) = db.endpointDao().deleteById(id)

    // Binary Sources
    suspend fun saveBinarySource(source: BinarySourceEntity) = db.binarySourceDao().upsert(source)
    suspend fun deleteBinarySource(id: String) = deleteBinarySources(listOf(id))

    /**
     * Atomically deletes one or more binary sources, cleans up their persistent `pinned_blobs`
     * directories on disk, and reconciles any Quick Flows referencing those sources (stripping
     * dangling steps / redundant delays, or removing Flows that have no send steps left).
     */
    suspend fun deleteBinarySources(ids: Collection<String>) {
        val uniqueIds = ids.filter { it.isNotBlank() }.distinct()
        if (uniqueIds.isEmpty()) return
        val idSet = uniqueIds.toSet()

        db.binarySourceDao().deleteByIds(uniqueIds)

        val blobsRoot = File(context.applicationContext.filesDir, "pinned_blobs")
        for (sourceId in uniqueIds) {
            RemoteSourceVersionManager.deleteLocalBlobsForSource(blobsRoot, sourceId)
        }

        val allFlows = db.flowDao().getAllWithSteps()
        for (fws in allFlows) {
            val referencesDeleted = fws.steps.any {
                it.stepTypeEnum() == FlowStepType.SEND_SOURCE && it.sourceId in idSet
            }
            if (!referencesDeleted) continue
            val reconciled = reconcileFlowStepsAfterSourceDeletion(fws.orderedSteps, idSet)
            if (reconciled == null) {
                db.flowDao().deleteFlowById(fws.flow.id)
            } else {
                db.flowDao().saveFlowWithSteps(fws.flow, reconciled)
            }
        }
    }

    suspend fun getBinarySource(id: String): BinarySourceEntity? = db.binarySourceDao().getById(id)

    suspend fun addSafFileSource(uri: Uri, customLabel: String? = null, tag: String = "Local"): BinarySourceEntity {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val meta = inspectSafUri(context, uri)
        val entity = BinarySourceEntity(
            id = "saf-${UUID.randomUUID()}",
            name = customLabel?.takeIf { it.isNotBlank() } ?: meta.displayName,
            kind = BinarySourceKind.LOCAL_SAF.name,
            tag = tag,
            uriOrUrl = uri.toString(),
            resolvedFileName = meta.displayName,
            sizeBytes = meta.sizeBytes,
            updatedAtMs = System.currentTimeMillis()
        )
        db.binarySourceDao().upsert(entity)
        return entity
    }

    // Flows
    suspend fun saveFlow(flow: FlowEntity, steps: List<FlowStepEntity>) =
        db.flowDao().saveFlowWithSteps(flow, steps)

    suspend fun deleteFlow(id: String) = db.flowDao().deleteFlowById(id)

    // Macros
    suspend fun saveMacro(macro: TerminalMacroEntity) = db.terminalMacroDao().upsert(macro)
    suspend fun deleteMacro(id: String) = db.terminalMacroDao().deleteById(id)

    // History
    suspend fun recordHistory(entry: TransferHistoryEntity): Long = db.transferHistoryDao().insert(entry)
    suspend fun deleteHistoryItem(id: Long) = db.transferHistoryDao().deleteById(id)
    suspend fun clearHistory() = db.transferHistoryDao().clearAll()

    // Preset Packs (.ncng.json)
    suspend fun importPresetPackJson(rawJson: String, applyEnabledModules: Boolean = false): Result<PresetImportSummary> {
        val decoded = PresetPackCodec.decode(rawJson).getOrElse { return Result.failure(it) }
        return importPresetPack(decoded, applyEnabledModules)
    }

    suspend fun importPresetPack(pack: PresetPackV1, applyEnabledModules: Boolean = false): Result<PresetImportSummary> =
        runCatching {
            val mapped = PresetPackCodec.toEntities(pack)
            if (mapped.endpoints.isNotEmpty()) db.endpointDao().upsertAll(mapped.endpoints)
            if (mapped.remoteSources.isNotEmpty()) db.binarySourceDao().upsertAll(mapped.remoteSources)
            for ((fl, steps) in mapped.flowsWithSteps) {
                db.flowDao().saveFlowWithSteps(fl, steps)
            }
            if (mapped.macros.isNotEmpty()) db.terminalMacroDao().upsertAll(mapped.macros)
            if (applyEnabledModules && pack.enableModules.isNotEmpty()) {
                val lowered = pack.enableModules.map { it.lowercase() }.toSet()
                prefs.setEnabledModules(
                    EnabledModules(
                        listenEnabled = "listen" in lowered,
                        terminalEnabled = "terminal" in lowered
                    )
                )
            }
            PresetImportSummary(
                packName = pack.packName,
                endpointsCount = mapped.endpoints.size,
                sourcesCount = mapped.remoteSources.size,
                flowsCount = mapped.flowsWithSteps.size,
                macrosCount = mapped.macros.size
            )
        }

    suspend fun exportPresetPackJson(packName: String, description: String = "Exported from Netcat NG"): String {
        val pack = PresetPackCodec.fromEntities(
            packName = packName,
            description = description,
            endpoints = db.endpointDao().getAll(),
            sources = db.binarySourceDao().getAll(),
            flows = db.flowDao().getAllWithSteps(),
            macros = db.terminalMacroDao().getAll()
        )
        return PresetPackCodec.encode(pack)
    }

    companion object {
        /**
         * Returns all Quick Flows that reference at least one source ID in [sourceIds].
         */
        fun findFlowsReferencingSources(
            flows: List<FlowWithSteps>,
            sourceIds: Set<String>
        ): List<FlowWithSteps> {
            if (sourceIds.isEmpty()) return emptyList()
            return flows.filter { fws ->
                fws.steps.any { it.stepTypeEnum() == FlowStepType.SEND_SOURCE && it.sourceId in sourceIds }
            }
        }

        /**
         * Reconciles a Flow's ordered steps after deleting [deletedSourceIds]:
         * - Removes `SEND_SOURCE` steps referencing deleted IDs.
         * - Prunes orphaned leading/trailing/duplicate `DELAY_MS` steps.
         * - Returns `null` if zero payload/packet send steps remain (so the empty Flow is removed).
         */
        fun reconcileFlowStepsAfterSourceDeletion(
            orderedSteps: List<FlowStepEntity>,
            deletedSourceIds: Set<String>
        ): List<FlowStepEntity>? {
            val withoutDeleted = orderedSteps.filterNot {
                it.stepTypeEnum() == FlowStepType.SEND_SOURCE && it.sourceId in deletedSourceIds
            }
            val hasRemainingPayload = withoutDeleted.any {
                val t = it.stepTypeEnum()
                t == FlowStepType.SEND_SOURCE || t == FlowStepType.SEND_PACKET
            }
            if (!hasRemainingPayload) return null

            val cleaned = mutableListOf<FlowStepEntity>()
            var seenSend = false
            for (step in withoutDeleted) {
                when (step.stepTypeEnum()) {
                    FlowStepType.DELAY_MS -> {
                        // Only keep a delay if it sits strictly after a send step and isn't duplicating another delay
                        if (seenSend && cleaned.lastOrNull()?.stepTypeEnum() != FlowStepType.DELAY_MS) {
                            cleaned += step
                        }
                    }
                    FlowStepType.SEND_SOURCE, FlowStepType.SEND_PACKET -> {
                        seenSend = true
                        cleaned += step
                    }
                    FlowStepType.WAIT_FOR_PORT -> {
                        cleaned += step
                    }
                }
            }
            while (cleaned.lastOrNull()?.stepTypeEnum() == FlowStepType.DELAY_MS) {
                cleaned.removeAt(cleaned.lastIndex)
            }
            return cleaned.mapIndexed { idx, step -> step.copy(stepOrder = idx) }
        }

        /** Formats flow delay durations cleanly (`3000ms` -> `3s`, `1500ms` -> `1.5s`, `500ms` -> `500ms`). */
        fun formatFlowDuration(durationMs: Long): String {
            val safe = durationMs.coerceAtLeast(0L)
            return when {
                safe == 0L -> "0s"
                safe >= 1_000L && safe % 1_000L == 0L -> "${safe / 1_000L}s"
                safe >= 1_000L -> String.format(java.util.Locale.US, "%.1fs", safe / 1_000.0).removeSuffix(".0s").let {
                    if (it.endsWith("s")) it else "${it}s"
                }
                else -> "${safe}ms"
            }
        }

        fun inspectSafUri(context: Context, uri: Uri): SafFileMetadata {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "binary.bin"
            var size = -1L
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIdx >= 0) {
                                cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                            }
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                size = cursor.getLong(sizeIdx)
                            }
                        }
                    }
            }
            return SafFileMetadata(name, size)
        }
    }
}
