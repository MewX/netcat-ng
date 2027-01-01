package org.mewx.nc.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.NetcatDatabase
import org.mewx.nc.data.db.SavedPresetPackEntity
import org.mewx.nc.data.db.TerminalMacroEntity
import org.mewx.nc.data.db.TransferHistoryEntity
import org.mewx.nc.data.prefs.AppPreferencesStore
import org.mewx.nc.data.prefs.AppSettingsState
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.data.prefs.WorkspaceMode
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.data.preset.PresetPackDiff
import org.mewx.nc.data.preset.PresetPackV1
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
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
    val macrosCount: Int,
    val savedPackId: String? = null
)

sealed interface PresetSyncOutcome {
    data class Updated(
        val entity: SavedPresetPackEntity,
        val pack: PresetPackV1,
        val diff: PresetPackDiff
    ) : PresetSyncOutcome

    data class Unchanged(
        val entity: SavedPresetPackEntity
    ) : PresetSyncOutcome
}

class NetcatRepository(
    private val context: Context,
    private val db: NetcatDatabase = NetcatDatabase.getInstance(context),
    private val prefs: AppPreferencesStore = AppPreferencesStore(context),
    private val storageRootDir: File = File(context.applicationContext.filesDir, "pinned_blobs")
) {
    val settings: Flow<AppSettingsState> = prefs.settings
    val endpoints: Flow<List<EndpointEntity>> = db.endpointDao().observeAll()
    val binarySources: Flow<List<BinarySourceEntity>> = db.binarySourceDao().observeAll()
    val flows: Flow<List<FlowWithSteps>> = db.flowDao().observeAllWithSteps()
    val macros: Flow<List<TerminalMacroEntity>> = db.terminalMacroDao().observeAll()
    val history: Flow<List<TransferHistoryEntity>> = db.transferHistoryDao().observeRecent()
    val savedPresetPacks: Flow<List<SavedPresetPackEntity>> = db.presetPackDao().observeAll()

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
    suspend fun setAutoProbeTargetOnResume(enabled: Boolean) = prefs.setAutoProbeTargetOnResume(enabled)
    suspend fun setAutoCheckUpdatesDaily(enabled: Boolean) = prefs.setAutoCheckUpdatesDaily(enabled)
    suspend fun setLastAutoUpdateCheckMs(timestampMs: Long) = prefs.setLastAutoUpdateCheckMs(timestampMs)
    suspend fun setLastPresetAutoSyncMs(timestampMs: Long) = prefs.setLastPresetAutoSyncMs(timestampMs)
    suspend fun ensureFirstInstallSeenMs(nowMs: Long) = prefs.ensureFirstInstallSeenMs(nowMs)
    suspend fun incrementSuccessfulFlowRuns() = prefs.incrementSuccessfulFlowRuns()
    suspend fun incrementSuccessfulFileSends() = prefs.incrementSuccessfulFileSends()
    suspend fun recordReviewPromptAttempt(nowMs: Long) = prefs.recordReviewPromptAttempt(nowMs)

    // Endpoints
    suspend fun saveEndpoint(endpoint: EndpointEntity) = db.endpointDao().upsert(endpoint)
    suspend fun updateEndpointRtt(id: String, rttMs: Long?) = db.endpointDao().updateRtt(id, rttMs)
    suspend fun deleteEndpoint(id: String) {
        db.endpointDao().deleteById(id)
        pruneTrackedIdsFromSavedPacks(removedEndpointIds = setOf(id))
    }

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

        // Trap: keep all Room mutations inside a single transaction and delete on-disk blobs only
        // after commit so an aborted transaction never leaves DB rows pointing at deleted files.
        db.withTransaction {
            deleteBinarySourcesDbOnly(uniqueIds)
        }
        for (sourceId in uniqueIds) {
            RemoteSourceVersionManager.deleteLocalBlobsForSource(storageRootDir, sourceId)
        }
    }

    private suspend fun deleteBinarySourcesDbOnly(uniqueIds: List<String>) {
        if (uniqueIds.isEmpty()) return
        val idSet = uniqueIds.toSet()

        db.binarySourceDao().deleteByIds(uniqueIds)

        val removedFlowIds = mutableSetOf<String>()
        val allFlows = db.flowDao().getAllWithSteps()
        for (fws in allFlows) {
            val referencesDeleted = fws.steps.any {
                it.stepTypeEnum() == FlowStepType.SEND_SOURCE && it.sourceId in idSet
            }
            if (!referencesDeleted) continue
            val reconciled = reconcileFlowStepsAfterSourceDeletion(fws.orderedSteps, idSet)
            if (reconciled == null) {
                db.flowDao().deleteFlowById(fws.flow.id)
                removedFlowIds += fws.flow.id
            } else {
                db.flowDao().saveFlowWithSteps(fws.flow, reconciled)
            }
        }
        pruneTrackedIdsFromSavedPacks(
            removedSourceIds = idSet,
            removedFlowIds = removedFlowIds
        )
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

    /**
     * Saves an externally shared (`ACTION_SEND`) file [uri] into the Binary Sources library.
     *
     * Trap: external apps almost always share temporary `FileProvider` URIs whose read grant
     * expires when our process exits, so `takePersistableUriPermission` throws `SecurityException`.
     * Whenever the URI cannot be persisted, we copy the bytes into app-managed non-executable
     * storage under `storageRootDir/<id>/shared/` so the saved source stays readable across
     * restarts and is automatically cleaned up by [deleteBinarySources].
     */
    suspend fun addSharedFileSource(
        uri: Uri,
        customLabel: String? = null,
        tag: String = "Local"
    ): BinarySourceEntity = withContext(Dispatchers.IO) {
        val meta = inspectSafUri(context, uri)
        val persistable = uri.scheme.equals("content", ignoreCase = true) && runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }.isSuccess

        val sourceId = "saf-${UUID.randomUUID()}"
        val entity = if (persistable) {
            BinarySourceEntity(
                id = sourceId,
                name = customLabel?.takeIf { it.isNotBlank() } ?: meta.displayName,
                kind = BinarySourceKind.LOCAL_SAF.name,
                tag = tag,
                uriOrUrl = uri.toString(),
                resolvedFileName = meta.displayName,
                sizeBytes = meta.sizeBytes,
                updatedAtMs = System.currentTimeMillis()
            )
        } else {
            val safeName = meta.displayName
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('_')
                .ifBlank { "shared.bin" }
            val destDir = File(storageRootDir, "$sourceId/shared").apply { mkdirs() }
            val tempFile = File(destDir, "$safeName.part")
            val destFile = File(destDir, safeName)
            val digest = MessageDigest.getInstance("SHA-256")
            var copiedBytes = 0L
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to read shared file '${meta.displayName}'")
                input.use { ins ->
                    FileOutputStream(tempFile).use { fos ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            if (n > 0) {
                                fos.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                copiedBytes += n
                            }
                        }
                        fos.flush()
                    }
                }
                tempFile.setExecutable(false, false)
                Files.move(tempFile.toPath(), destFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                destFile.setExecutable(false, false)
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                throw t
            }
            val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
            BinarySourceEntity(
                id = sourceId,
                name = customLabel?.takeIf { it.isNotBlank() } ?: meta.displayName,
                kind = BinarySourceKind.LOCAL_SAF.name,
                tag = tag,
                uriOrUrl = Uri.fromFile(destFile).toString(),
                resolvedFileName = meta.displayName,
                cachedBlobPath = destFile.absolutePath,
                sizeBytes = copiedBytes,
                sha256Hex = sha256Hex,
                updatedAtMs = System.currentTimeMillis()
            )
        }
        db.binarySourceDao().upsert(entity)
        entity
    }

    // Flows
    suspend fun saveFlow(flow: FlowEntity, steps: List<FlowStepEntity>) =
        db.flowDao().saveFlowWithSteps(flow, steps)

    suspend fun deleteFlow(id: String) {
        db.flowDao().deleteFlowById(id)
        pruneTrackedIdsFromSavedPacks(removedFlowIds = setOf(id))
    }

    // Macros
    suspend fun saveMacro(macro: TerminalMacroEntity) = db.terminalMacroDao().upsert(macro)
    suspend fun deleteMacro(id: String) {
        db.terminalMacroDao().deleteById(id)
        pruneTrackedIdsFromSavedPacks(removedMacroIds = setOf(id))
    }

    // History
    suspend fun recordHistory(entry: TransferHistoryEntity): Long = db.transferHistoryDao().insert(entry)
    suspend fun deleteHistoryItem(id: Long) = db.transferHistoryDao().deleteById(id)
    suspend fun clearHistory() = db.transferHistoryDao().clearAll()

    // Preset Packs (.ncng.json)
    suspend fun importPresetPackJson(
        rawJson: String,
        applyEnabledModules: Boolean = false,
        sourceUrl: String? = null,
        recordSavedPack: Boolean = true,
        existingPackId: String? = null,
        etag: String? = null
    ): Result<PresetImportSummary> {
        val decoded = PresetPackCodec.decode(rawJson).getOrElse { return Result.failure(it) }
        return importPresetPack(
            pack = decoded,
            applyEnabledModules = applyEnabledModules,
            rawJson = rawJson,
            sourceUrl = sourceUrl,
            recordSavedPack = recordSavedPack,
            existingPackId = existingPackId,
            etag = etag
        )
    }

    suspend fun importPresetPack(
        pack: PresetPackV1,
        applyEnabledModules: Boolean = false,
        rawJson: String? = null,
        sourceUrl: String? = null,
        recordSavedPack: Boolean = true,
        existingPackId: String? = null,
        etag: String? = null
    ): Result<PresetImportSummary> =
        runCatching {
            val mapped = PresetPackCodec.toEntities(pack)
            val (merged, savedId) = db.withTransaction {
                val m = mergeAndUpsertPresetEntities(mapped, fullPack = pack)
                val sid = if (recordSavedPack) {
                    upsertSavedPresetPackRecord(
                        fullPack = pack,
                        fullRawJson = rawJson ?: PresetPackCodec.encode(pack),
                        importedEndpointIds = m.endpointIds,
                        importedSourceIds = m.sourceIds,
                        importedFlowIds = m.flowIds,
                        importedMacroIds = m.macroIds,
                        sourceUrl = sourceUrl,
                        existingPackId = existingPackId,
                        etag = etag
                    ).id
                } else {
                    null
                }
                m to sid
            }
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
                endpointsCount = merged.endpointIds.size,
                sourcesCount = merged.sourceIds.size,
                flowsCount = merged.flowIds.size,
                macrosCount = merged.macroIds.size,
                savedPackId = savedId
            )
        }

    /**
     * Saves/subscribes a `.ncng.json` Preset Pack into the Preset Manager WITHOUT importing any
     * endpoints, remote sources, flows, or macros into the user's live library. Users can browse
     * and cherry-pick items later anytime while URL-subscribed packs auto-update silently.
     */
    suspend fun savePresetPackOnly(
        fullPack: PresetPackV1,
        fullRawJson: String,
        sourceUrl: String? = null,
        existingPackId: String? = null,
        etag: String? = null
    ): Result<SavedPresetPackEntity> = runCatching {
        PresetPackCodec.validate(fullPack)
        upsertSavedPresetPackRecord(
            fullPack = fullPack,
            fullRawJson = fullRawJson,
            importedEndpointIds = emptyList(),
            importedSourceIds = emptyList(),
            importedFlowIds = emptyList(),
            importedMacroIds = emptyList(),
            sourceUrl = sourceUrl,
            existingPackId = existingPackId,
            etag = etag
        )
    }

    /**
     * Imports only the user-selected indices from [fullPack] while storing [fullRawJson] in the
     * Preset Manager so users can later re-open the cherry-picker to add remaining entries or
     * cleanly remove the imported subset. Existing library items (matched by ID or canonical repo /
     * URL / host) preserve their downloaded blobs, pinned versions, SHA-256 hashes, and RTT data.
     */
    suspend fun importSelectedFromPresetPack(
        fullPack: PresetPackV1,
        fullRawJson: String,
        selectedEndpointIndices: Set<Int>,
        selectedSourceIndices: Set<Int>,
        selectedFlowIndices: Set<Int>,
        selectedMacroIndices: Set<Int>,
        sourceUrl: String? = null,
        existingPackId: String? = null,
        applyEnabledModules: Boolean = false,
        etag: String? = null
    ): Result<PresetImportSummary> = runCatching {
        val hasAnySelection = selectedEndpointIndices.isNotEmpty() ||
            selectedSourceIndices.isNotEmpty() ||
            selectedFlowIndices.isNotEmpty() ||
            selectedMacroIndices.isNotEmpty()
        val (merged, saved) = db.withTransaction {
            val m = if (hasAnySelection) {
                val subsetPack = PresetPackV1(
                    schemaVersion = fullPack.schemaVersion,
                    packName = fullPack.packName,
                    description = fullPack.description,
                    enableModules = fullPack.enableModules,
                    endpoints = fullPack.endpoints.filterIndexed { idx, _ -> idx in selectedEndpointIndices },
                    remoteSources = fullPack.remoteSources.filterIndexed { idx, _ -> idx in selectedSourceIndices },
                    flows = fullPack.flows.filterIndexed { idx, _ -> idx in selectedFlowIndices },
                    macros = fullPack.macros.filterIndexed { idx, _ -> idx in selectedMacroIndices }
                )
                val mapped = PresetPackCodec.toEntities(subsetPack)
                mergeAndUpsertPresetEntities(mapped, fullPack = fullPack)
            } else {
                PresetPackCodec.validate(fullPack)
                MergedPresetIds(emptyList(), emptyList(), emptyList(), emptyList())
            }
            val s = upsertSavedPresetPackRecord(
                fullPack = fullPack,
                fullRawJson = fullRawJson,
                importedEndpointIds = m.endpointIds,
                importedSourceIds = m.sourceIds,
                importedFlowIds = m.flowIds,
                importedMacroIds = m.macroIds,
                sourceUrl = sourceUrl,
                existingPackId = existingPackId,
                etag = etag
            )
            m to s
        }
        if (hasAnySelection && applyEnabledModules && fullPack.enableModules.isNotEmpty()) {
            val lowered = fullPack.enableModules.map { it.lowercase() }.toSet()
            prefs.setEnabledModules(
                EnabledModules(
                    listenEnabled = "listen" in lowered,
                    terminalEnabled = "terminal" in lowered
                )
            )
        }
        PresetImportSummary(
            packName = fullPack.packName,
            endpointsCount = merged.endpointIds.size,
            sourcesCount = merged.sourceIds.size,
            flowsCount = merged.flowIds.size,
            macrosCount = merged.macroIds.size,
            savedPackId = saved.id
        )
    }

    private data class MergedPresetIds(
        val endpointIds: List<String>,
        val sourceIds: List<String>,
        val flowIds: List<String>,
        val macroIds: List<String>
    )

    /**
     * Merges incoming preset entities against existing Room records so re-importing or applying a
     * preset pack NEVER wipes already-downloaded binaries, pinned version tags, SHA-256 digests,
     * rollback state, or endpoint RTT measurements, and never duplicates manually-added repos.
     */
    private suspend fun mergeAndUpsertPresetEntities(
        mapped: org.mewx.nc.data.preset.MappedPresetEntities,
        fullPack: PresetPackV1? = null
    ): MergedPresetIds {
        val existingEndpoints = db.endpointDao().getAll()
        val existingSources = db.binarySourceDao().getAll()
        val existingFlows = db.flowDao().getAllWithSteps()
        val existingMacros = db.terminalMacroDao().getAll()

        val endpointIdRemap = HashMap<String, String>()
        fullPack?.endpoints?.forEach { dto ->
            if (dto.id.isNotBlank()) {
                PresetPackCodec.findMatchingEndpoint(dto, existingEndpoints)?.let { match ->
                    endpointIdRemap[dto.id] = match.id
                }
            }
        }
        val mergedEndpoints = mapped.endpoints.map { incoming ->
            val match = PresetPackCodec.findMatchingEndpointEntity(incoming, existingEndpoints)
            if (match != null) {
                endpointIdRemap[incoming.id] = match.id
                match.copy(
                    name = incoming.name.ifBlank { match.name },
                    bindToWifiLan = incoming.bindToWifiLan,
                    halfCloseOnEof = incoming.halfCloseOnEof,
                    readReplyTimeoutMs = incoming.readReplyTimeoutMs,
                    waitForPortTimeoutSec = incoming.waitForPortTimeoutSec
                )
            } else {
                endpointIdRemap[incoming.id] = incoming.id
                incoming
            }
        }
        if (mergedEndpoints.isNotEmpty()) db.endpointDao().upsertAll(mergedEndpoints)

        val sourceIdRemap = HashMap<String, String>()
        fullPack?.remoteSources?.forEach { dto ->
            if (dto.id.isNotBlank()) {
                PresetPackCodec.findMatchingSource(dto, existingSources)?.let { match ->
                    sourceIdRemap[dto.id] = match.id
                }
            }
        }
        val mergedSources = mapped.remoteSources.map { incoming ->
            val match = PresetPackCodec.findMatchingSourceEntity(incoming, existingSources)
            if (match != null) {
                sourceIdRemap[incoming.id] = match.id
                // Preserve ALL downloaded/version-pinned/rollback/integrity state on existing rows!
                // If no local copy has been downloaded yet, allow updated preset assetPattern fixes to apply.
                val keepExistingPattern = RemoteSourceVersionManager.hasUsableLocalCopy(match)
                match.copy(
                    name = incoming.name.ifBlank { match.name },
                    tag = incoming.tag.ifBlank { match.tag },
                    assetPattern = if (keepExistingPattern) match.assetPattern else incoming.assetPattern,
                    pinnedTag = match.pinnedTag?.takeIf { it.isNotBlank() }
                        ?: match.cachedTag?.takeIf { it.isNotBlank() }
                        ?: incoming.pinnedTag
                )
            } else {
                sourceIdRemap[incoming.id] = incoming.id
                incoming
            }
        }
        if (mergedSources.isNotEmpty()) db.binarySourceDao().upsertAll(mergedSources)

        val mergedFlowIds = mutableListOf<String>()
        for ((incomingFlow, incomingSteps) in mapped.flowsWithSteps) {
            val match = PresetPackCodec.findMatchingFlowEntity(incomingFlow, existingFlows)
            val resolvedFlow = if (match != null) {
                match.flow.copy(
                    name = incomingFlow.name.ifBlank { match.flow.name },
                    description = incomingFlow.description.ifBlank { match.flow.description }
                )
            } else {
                incomingFlow
            }
            val remappedSteps = incomingSteps.map { step ->
                val resolvedSourceId = step.sourceId?.let { origId ->
                    sourceIdRemap[origId] ?: origId
                }
                val resolvedEndpointId = step.endpointId?.let { origId ->
                    endpointIdRemap[origId] ?: origId
                }
                step.copy(
                    flowId = resolvedFlow.id,
                    sourceId = resolvedSourceId,
                    endpointId = resolvedEndpointId
                )
            }
            db.flowDao().saveFlowWithSteps(resolvedFlow, remappedSteps)
            mergedFlowIds += resolvedFlow.id
        }

        val mergedMacros = mapped.macros.map { incoming ->
            val match = PresetPackCodec.findMatchingMacroEntity(incoming, existingMacros)
            if (match != null) {
                match.copy(
                    label = incoming.label.ifBlank { match.label },
                    payload = incoming.payload,
                    format = incoming.format,
                    lineEnding = incoming.lineEnding
                )
            } else {
                incoming
            }
        }
        if (mergedMacros.isNotEmpty()) db.terminalMacroDao().upsertAll(mergedMacros)

        return MergedPresetIds(
            endpointIds = mergedEndpoints.map { it.id },
            sourceIds = mergedSources.map { it.id },
            flowIds = mergedFlowIds,
            macroIds = mergedMacros.map { it.id }
        )
    }

    /**
     * Captures the user's current hosts, portable remote sources, flows, and terminal macros into a
     * reusable local [SavedPresetPackEntity].
     */
    suspend fun saveCurrentSetupAsPresetPack(
        packName: String,
        description: String = ""
    ): Result<SavedPresetPackEntity> = runCatching {
        val cleanName = packName.trim()
        require(cleanName.isNotBlank()) { "Preset pack name must not be blank" }
        val endpointsList = db.endpointDao().getAll()
        val sourcesList = db.binarySourceDao().getAll()
        val flowsList = db.flowDao().getAllWithSteps()
        val macrosList = db.terminalMacroDao().getAll()
        val pack = PresetPackCodec.fromEntities(
            packName = cleanName,
            description = description.trim().ifBlank { "Saved from Netcat NG" },
            endpoints = endpointsList,
            sources = sourcesList,
            flows = flowsList,
            macros = macrosList
        )
        val encoded = PresetPackCodec.encode(pack)
        val portableSourceIds = sourcesList
            .filter { it.kindEnum() != BinarySourceKind.LOCAL_SAF }
            .map { it.id }
        val existing = db.presetPackDao().getAll().firstOrNull {
            it.sourceUrl.isNullOrBlank() && it.name.trim().equals(cleanName, ignoreCase = true)
        }
        val now = System.currentTimeMillis()
        val entity = SavedPresetPackEntity(
            id = existing?.id ?: "pack-${UUID.randomUUID()}",
            name = pack.packName,
            description = pack.description,
            sourceUrl = null,
            rawJson = encoded,
            endpointIdsCsv = SavedPresetPackEntity.joinIds(endpointsList.map { it.id }),
            sourceIdsCsv = SavedPresetPackEntity.joinIds(portableSourceIds),
            flowIdsCsv = SavedPresetPackEntity.joinIds(flowsList.map { it.flow.id }),
            macroIdsCsv = SavedPresetPackEntity.joinIds(macrosList.map { it.id }),
            importedAtMs = existing?.importedAtMs ?: now,
            updatedAtMs = now
        )
        db.presetPackDao().upsert(entity)
        entity
    }

    /**
     * Updates a stored URL-subscribed preset pack with freshly downloaded JSON WITHOUT modifying
     * any existing items in the user's live library (`binary_sources`, `endpoints`, `flows`,
     * `terminal_macros`). Computes a semantic [PresetPackDiff] so unchanged JSON never triggers
     * spurious update notices.
     */
    suspend fun updateSavedPresetPackFromRemote(
        packId: String,
        rawJson: String,
        etag: String? = null,
        markUnreviewed: Boolean = false
    ): Result<PresetSyncOutcome> = runCatching {
        val decoded = PresetPackCodec.decode(rawJson).getOrThrow()
        val existing = db.presetPackDao().getById(packId)
            ?: throw IllegalArgumentException("Saved preset pack '$packId' not found")
        val previousPack = PresetPackCodec.decode(existing.rawJson).getOrNull()
        val diff = if (previousPack != null) {
            PresetPackCodec.diffPresetPacks(previousPack, decoded)
        } else {
            PresetPackDiff(
                addedSources = decoded.remoteSources.size,
                addedEndpoints = decoded.endpoints.size,
                addedFlows = decoded.flows.size,
                addedMacros = decoded.macros.size,
                metadataChanged = true
            )
        }
        val now = System.currentTimeMillis()
        val nextEtag = etag?.takeIf { it.isNotBlank() } ?: existing.cachedEtag
        if (!diff.hasChanges) {
            val touched = existing.copy(
                cachedEtag = nextEtag,
                lastSyncedAtMs = now
            )
            db.presetPackDao().upsert(touched)
            return@runCatching PresetSyncOutcome.Unchanged(touched)
        }
        val updated = existing.copy(
            name = decoded.packName.trim(),
            description = decoded.description.trim(),
            rawJson = rawJson,
            cachedEtag = nextEtag,
            updatedAtMs = now,
            lastSyncedAtMs = now,
            pendingNewItemsCount = if (markUnreviewed) {
                existing.pendingNewItemsCount + diff.totalAddedItems
            } else {
                0
            },
            hasUnreviewedUpdate = markUnreviewed
        )
        db.presetPackDao().upsert(updated)
        PresetSyncOutcome.Updated(updated, decoded, diff)
    }

    /** Records an HTTP 304 Not Modified response for a URL-subscribed preset pack. */
    suspend fun recordPresetPackNotModified(packId: String, etag: String? = null) {
        val existing = db.presetPackDao().getById(packId) ?: return
        val nextEtag = etag?.takeIf { it.isNotBlank() } ?: existing.cachedEtag
        db.presetPackDao().upsert(
            existing.copy(
                cachedEtag = nextEtag,
                lastSyncedAtMs = System.currentTimeMillis()
            )
        )
    }

    /** Clears the unreviewed update badge once the user opens Pick / Apply on a preset pack. */
    suspend fun markPresetPackReviewed(packId: String) {
        val existing = db.presetPackDao().getById(packId) ?: return
        if (!existing.hasUnreviewedUpdate && existing.pendingNewItemsCount == 0) return
        db.presetPackDao().upsert(
            existing.copy(
                pendingNewItemsCount = 0,
                hasUnreviewedUpdate = false
            )
        )
    }

    /**
     * Removes a saved preset pack record and optionally deletes all live library items matched to
     * this preset pack (resolved via the exact same [PresetPackCodec.resolvePackLibraryMatch]
     * engine shown on the preset card and delete confirmation dialog).
     */
    suspend fun deleteSavedPresetPack(packId: String, alsoDeleteImportedItems: Boolean) {
        val deletedSourceIds = db.withTransaction {
            val existing = db.presetPackDao().getById(packId) ?: return@withTransaction emptyList()
            db.presetPackDao().deleteById(packId)
            if (!alsoDeleteImportedItems) return@withTransaction emptyList()

            val decoded = PresetPackCodec.decode(existing.rawJson).getOrNull()
            val match = PresetPackCodec.resolvePackLibraryMatch(
                pack = decoded,
                endpoints = db.endpointDao().getAll(),
                sources = db.binarySourceDao().getAll(),
                flows = db.flowDao().getAllWithSteps(),
                macros = db.terminalMacroDao().getAll(),
                trackedEndpointIds = existing.endpointIdList(),
                trackedSourceIds = existing.sourceIdList(),
                trackedFlowIds = existing.flowIdList(),
                trackedMacroIds = existing.macroIdList()
            )
            val sourceIds = match.matchedSourceIds.filter { it.isNotBlank() }.distinct()
            if (sourceIds.isNotEmpty()) {
                deleteBinarySourcesDbOnly(sourceIds)
            }
            for (flowId in match.matchedFlowIds) {
                deleteFlow(flowId)
            }
            for (epId in match.matchedEndpointIds) {
                deleteEndpoint(epId)
            }
            for (macroId in match.matchedMacroIds) {
                deleteMacro(macroId)
            }
            sourceIds
        }
        for (sourceId in deletedSourceIds) {
            RemoteSourceVersionManager.deleteLocalBlobsForSource(storageRootDir, sourceId)
        }
    }

    private suspend fun pruneTrackedIdsFromSavedPacks(
        removedEndpointIds: Set<String> = emptySet(),
        removedSourceIds: Set<String> = emptySet(),
        removedFlowIds: Set<String> = emptySet(),
        removedMacroIds: Set<String> = emptySet()
    ) {
        if (removedEndpointIds.isEmpty() && removedSourceIds.isEmpty() &&
            removedFlowIds.isEmpty() && removedMacroIds.isEmpty()
        ) {
            return
        }
        val packs = db.presetPackDao().getAll()
        for (pack in packs) {
            val nextEp = if (removedEndpointIds.isNotEmpty()) {
                SavedPresetPackEntity.joinIds(pack.endpointIdList().filterNot { it in removedEndpointIds })
            } else {
                pack.endpointIdsCsv
            }
            val nextSrc = if (removedSourceIds.isNotEmpty()) {
                SavedPresetPackEntity.joinIds(pack.sourceIdList().filterNot { it in removedSourceIds })
            } else {
                pack.sourceIdsCsv
            }
            val nextFl = if (removedFlowIds.isNotEmpty()) {
                SavedPresetPackEntity.joinIds(pack.flowIdList().filterNot { it in removedFlowIds })
            } else {
                pack.flowIdsCsv
            }
            val nextMc = if (removedMacroIds.isNotEmpty()) {
                SavedPresetPackEntity.joinIds(pack.macroIdList().filterNot { it in removedMacroIds })
            } else {
                pack.macroIdsCsv
            }
            if (nextEp != pack.endpointIdsCsv || nextSrc != pack.sourceIdsCsv ||
                nextFl != pack.flowIdsCsv || nextMc != pack.macroIdsCsv
            ) {
                db.presetPackDao().upsert(
                    pack.copy(
                        endpointIdsCsv = nextEp,
                        sourceIdsCsv = nextSrc,
                        flowIdsCsv = nextFl,
                        macroIdsCsv = nextMc
                    )
                )
            }
        }
    }

    /**
     * Merges and removes any duplicate saved preset pack records sharing the same canonical
     * `sourceUrl` (including legacy entries with URL casing/trailing-slash/fragment differences or
     * a local-only shadow copy sharing the same pack name as a URL-subscribed preset).
     *
     * @return number of redundant duplicate rows deleted.
     */
    suspend fun deduplicateSavedPresetPacks(): Int {
        val allPacks = db.presetPackDao().getAll() // ordered by updatedAtMs DESC
        if (allPacks.isEmpty()) return 0

        val deletedIds = HashSet<String>()
        val survivingUrlPacks = mutableListOf<SavedPresetPackEntity>()

        // 1. Group all URL-backed presets by canonical URL and consolidate duplicates
        val byCanonicalUrl = LinkedHashMap<String, MutableList<SavedPresetPackEntity>>()
        for (pack in allPacks) {
            val rawUrl = pack.sourceUrl?.takeIf { it.isNotBlank() } ?: continue
            val canonical = PresetPackCodec.normalizePresetUrl(rawUrl)
            byCanonicalUrl.getOrPut(canonical) { mutableListOf() }.add(pack)
        }
        for ((canonicalUrl, group) in byCanonicalUrl) {
            val primary = group.first()
            val needsNormalization = primary.sourceUrl != canonicalUrl
            if (group.size == 1 && !needsNormalization) {
                survivingUrlPacks += primary
                continue
            }
            val merged = primary.copy(
                sourceUrl = canonicalUrl,
                endpointIdsCsv = SavedPresetPackEntity.joinIds(group.flatMap { it.endpointIdList() }),
                sourceIdsCsv = SavedPresetPackEntity.joinIds(group.flatMap { it.sourceIdList() }),
                flowIdsCsv = SavedPresetPackEntity.joinIds(group.flatMap { it.flowIdList() }),
                macroIdsCsv = SavedPresetPackEntity.joinIds(group.flatMap { it.macroIdList() }),
                importedAtMs = group.minOf { it.importedAtMs },
                updatedAtMs = group.maxOf { it.updatedAtMs },
                // Trap: Only retain primary's own ETag; copying an ETag from a duplicate row whose
                // rawJson differs could cause an HTTP 304 to freeze outdated preset JSON.
                cachedEtag = primary.cachedEtag?.takeIf(String::isNotBlank),
                lastSyncedAtMs = group.maxOf { it.lastSyncedAtMs },
                pendingNewItemsCount = group.maxOf { it.pendingNewItemsCount },
                hasUnreviewedUpdate = group.any { it.hasUnreviewedUpdate }
            )
            db.presetPackDao().upsert(merged)
            survivingUrlPacks += merged
            group.drop(1).forEach { dup ->
                db.presetPackDao().deleteById(dup.id)
                deletedIds += dup.id
            }
        }

        // 2. Merge any local-only shadow copy whose name matches a URL-subscribed preset
        val localPacks = allPacks.filter { it.sourceUrl.isNullOrBlank() && it.id !in deletedIds }
        for (local in localPacks) {
            val urlMatchIdx = survivingUrlPacks.indexOfFirst {
                it.name.trim().equals(local.name.trim(), ignoreCase = true)
            }
            if (urlMatchIdx >= 0) {
                val primary = survivingUrlPacks[urlMatchIdx]
                val merged = primary.copy(
                    endpointIdsCsv = SavedPresetPackEntity.joinIds(primary.endpointIdList() + local.endpointIdList()),
                    sourceIdsCsv = SavedPresetPackEntity.joinIds(primary.sourceIdList() + local.sourceIdList()),
                    flowIdsCsv = SavedPresetPackEntity.joinIds(primary.flowIdList() + local.flowIdList()),
                    macroIdsCsv = SavedPresetPackEntity.joinIds(primary.macroIdList() + local.macroIdList()),
                    importedAtMs = minOf(primary.importedAtMs, local.importedAtMs)
                )
                db.presetPackDao().upsert(merged)
                survivingUrlPacks[urlMatchIdx] = merged
                db.presetPackDao().deleteById(local.id)
                deletedIds += local.id
            }
        }

        return deletedIds.size
    }

    private suspend fun upsertSavedPresetPackRecord(
        fullPack: PresetPackV1,
        fullRawJson: String,
        importedEndpointIds: List<String>,
        importedSourceIds: List<String>,
        importedFlowIds: List<String>,
        importedMacroIds: List<String>,
        sourceUrl: String?,
        existingPackId: String?,
        etag: String? = null
    ): SavedPresetPackEntity {
        val canonicalUrl = sourceUrl?.let { PresetPackCodec.normalizePresetUrl(it) }?.takeIf { it.isNotBlank() }
        val trimmedName = fullPack.packName.trim()
        val allPacks = db.presetPackDao().getAll()

        val byId = existingPackId?.takeIf { it.isNotBlank() }?.let { id -> allPacks.firstOrNull { it.id == id } }
        val byUrl = if (canonicalUrl != null) {
            allPacks.filter { pack ->
                pack.sourceUrl?.let { PresetPackCodec.normalizePresetUrl(it) } == canonicalUrl
            }
        } else {
            emptyList()
        }
        val byLocalName = allPacks.filter { pack ->
            pack.sourceUrl.isNullOrBlank() && pack.name.trim().equals(trimmedName, ignoreCase = true)
        }

        val matchingRows = buildList {
            if (byId != null) add(byId)
            if (canonicalUrl != null) {
                addAll(byUrl)
                // Upgrade any local-only shadow with the same packName instead of creating a duplicate
                addAll(byLocalName)
            } else if (byId == null) {
                addAll(byLocalName)
            }
        }.distinctBy { it.id }

        val existing = byId ?: byUrl.firstOrNull() ?: if (canonicalUrl != null || byId == null) byLocalName.firstOrNull() else null
        val now = System.currentTimeMillis()
        val existingCanonicalUrl = existing?.sourceUrl?.let { PresetPackCodec.normalizePresetUrl(it) }?.takeIf { it.isNotBlank() }
        val effectiveUrl = canonicalUrl ?: existingCanonicalUrl

        val mergedEndpointIds = matchingRows.flatMap { it.endpointIdList() } + importedEndpointIds
        val mergedSourceIds = matchingRows.flatMap { it.sourceIdList() } + importedSourceIds
        val mergedFlowIds = matchingRows.flatMap { it.flowIdList() } + importedFlowIds
        val mergedMacroIds = matchingRows.flatMap { it.macroIdList() } + importedMacroIds

        val entity = SavedPresetPackEntity(
            id = existing?.id ?: "pack-${UUID.randomUUID()}",
            name = trimmedName,
            description = fullPack.description.trim(),
            sourceUrl = effectiveUrl,
            rawJson = fullRawJson,
            endpointIdsCsv = SavedPresetPackEntity.joinIds(mergedEndpointIds),
            sourceIdsCsv = SavedPresetPackEntity.joinIds(mergedSourceIds),
            flowIdsCsv = SavedPresetPackEntity.joinIds(mergedFlowIds),
            macroIdsCsv = SavedPresetPackEntity.joinIds(mergedMacroIds),
            importedAtMs = matchingRows.minOfOrNull { it.importedAtMs } ?: now,
            updatedAtMs = now,
            cachedEtag = etag?.takeIf { it.isNotBlank() } ?: existing?.cachedEtag,
            autoUpdate = existing?.autoUpdate ?: true,
            lastSyncedAtMs = if (effectiveUrl != null) now else (existing?.lastSyncedAtMs ?: 0L),
            pendingNewItemsCount = 0,
            hasUnreviewedUpdate = false
        )
        db.presetPackDao().upsert(entity)
        for (redundant in matchingRows) {
            if (redundant.id != entity.id) {
                db.presetPackDao().deleteById(redundant.id)
            }
        }
        return entity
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
            var name = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.takeIf { it.isNotBlank() }
                ?: "binary.bin"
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
            if (size < 0L && uri.scheme.equals("file", ignoreCase = true)) {
                uri.path?.let(::File)?.takeIf { it.isFile }?.let { f ->
                    size = f.length()
                    if (name == "binary.bin" && f.name.isNotBlank()) name = f.name
                }
            }
            return SafFileMetadata(name, size)
        }
    }
}
