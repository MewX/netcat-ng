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

    // Endpoints
    suspend fun saveEndpoint(endpoint: EndpointEntity) = db.endpointDao().upsert(endpoint)
    suspend fun updateEndpointRtt(id: String, rttMs: Long?) = db.endpointDao().updateRtt(id, rttMs)
    suspend fun deleteEndpoint(id: String) = db.endpointDao().deleteById(id)

    // Binary Sources
    suspend fun saveBinarySource(source: BinarySourceEntity) = db.binarySourceDao().upsert(source)
    suspend fun deleteBinarySource(id: String) = db.binarySourceDao().deleteById(id)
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
