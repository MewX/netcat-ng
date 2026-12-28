package org.mewx.nc.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "endpoints")
data class EndpointEntity(
    @PrimaryKey val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val bindToWifiLan: Boolean = true,
    val halfCloseOnEof: Boolean = true,
    val readReplyTimeoutMs: Int = 0,
    val waitForPortTimeoutSec: Int = 0,
    val lastRttMs: Long? = null,
    val sortOrder: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class BinarySourceKind {
    LOCAL_SAF,
    GITHUB_RELEASE,
    HTTPS_URL
}

enum class UpstreamSyncStatus {
    NORMAL,
    UPDATE_AVAILABLE,
    SAME_TAG_BINARY_CHANGED,
    UPSTREAM_REMOVED,
    UPSTREAM_DMCA_BLOCKED,
    REPO_TRANSFERRED
}

@Entity(tableName = "binary_sources")
data class BinarySourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String, // BinarySourceKind.name
    val tag: String = "",
    val uriOrUrl: String,
    val assetPattern: String = "*",
    val resolvedFileName: String = "",
    val resolvedDownloadUrl: String = "",
    val cachedBlobPath: String? = null,
    val cachedTag: String? = null,
    val cachedEtag: String? = null,
    val sizeBytes: Long = -1L,
    val sha256Hex: String? = null,
    val sortOrder: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis(),
    // Version pinning, non-destructive update notice & 1-tap rollback (Room v2)
    val pinnedTag: String? = null,
    val latestAvailableTag: String? = null,
    val latestAvailableFileName: String? = null,
    val latestAvailableDownloadUrl: String? = null,
    val latestAvailableSizeBytes: Long = -1L,
    val lastCheckedAtMs: Long = 0L,
    val previousTag: String? = null,
    val previousFileName: String? = null,
    val previousBlobPath: String? = null,
    val previousSha256Hex: String? = null,
    val previousSizeBytes: Long = -1L,
    // Supply-chain integrity & yanked-release resilience (Room v3)
    val pinnedAssetUpdatedAt: String? = null,
    val upstreamStatus: String = UpstreamSyncStatus.NORMAL.name,
    val latestAvailableSha256Hex: String? = null,
    val latestAvailableUpdatedAt: String? = null,
    // Repository lifecycle: DMCA/451 takedown & ownership transfer guard (Room v4)
    val upstreamStatusDetail: String? = null,
    val redirectedRepo: String? = null
) {
    fun kindEnum(): BinarySourceKind =
        runCatching { BinarySourceKind.valueOf(kind) }.getOrDefault(BinarySourceKind.LOCAL_SAF)

    fun upstreamStatusEnum(): UpstreamSyncStatus =
        runCatching { UpstreamSyncStatus.valueOf(upstreamStatus) }.getOrDefault(UpstreamSyncStatus.NORMAL)

    /** Active version tag currently pinned or cached on disk. */
    val activeVersionTag: String?
        get() = pinnedTag?.takeIf { it.isNotBlank() } ?: cachedTag?.takeIf { it.isNotBlank() }

    /** True when the remote binary under the SAME pinned tag has a different hash/size/timestamp. */
    val isSameTagBinaryChanged: Boolean
        get() = upstreamStatusEnum() == UpstreamSyncStatus.SAME_TAG_BINARY_CHANGED

    /** True when the upstream release/tag/repo was deleted (404 / yanked). */
    val isUpstreamRemoved: Boolean
        get() = upstreamStatusEnum() == UpstreamSyncStatus.UPSTREAM_REMOVED

    /** True when the upstream repository was blocked or taken down for legal/DMCA reasons (HTTP 451 / blocked 403). */
    val isUpstreamDmcaBlocked: Boolean
        get() = upstreamStatusEnum() == UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED

    /** True when upstream is unavailable due to deletion, 404, or DMCA/legal takedown. */
    val isUpstreamUnavailable: Boolean
        get() = isUpstreamRemoved || isUpstreamDmcaBlocked

    /** True when upstream silently redirected to a different repository owner or renamed repo. */
    val isRepoTransferred: Boolean
        get() = upstreamStatusEnum() == UpstreamSyncStatus.REPO_TRANSFERRED

    /** True when a newer version OR a same-tag re-upload awaits explicit user approval. */
    val hasPendingUpdate: Boolean
        get() {
            if (isRepoTransferred) return false
            val latest = latestAvailableTag?.takeIf { it.isNotBlank() } ?: return false
            val current = activeVersionTag ?: return false
            return latest != current || isSameTagBinaryChanged
        }

    /** True when a previous downloaded version (even under the same tag!) is retained on disk for rollback. */
    val canRollback: Boolean
        get() = !previousTag.isNullOrBlank() && !previousBlobPath.isNullOrBlank()
}

@Entity(tableName = "flows")
data class FlowEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val sortOrder: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class FlowStepType {
    WAIT_FOR_PORT,
    SEND_SOURCE,
    DELAY_MS,
    SEND_PACKET
}

@Entity(
    tableName = "flow_steps",
    foreignKeys = [
        ForeignKey(
            entity = FlowEntity::class,
            parentColumns = ["id"],
            childColumns = ["flowId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("flowId")]
)
data class FlowStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val flowId: String,
    val stepOrder: Int,
    val stepType: String, // FlowStepType.name
    val endpointId: String? = null,
    val sourceId: String? = null,
    val durationMs: Long = 0L,
    val timeoutSec: Int = 30,
    val packetPayload: String = "",
    val packetFormat: String = "UTF8",
    val packetProtocol: String = "TCP"
) {
    fun stepTypeEnum(): FlowStepType =
        runCatching { FlowStepType.valueOf(stepType) }.getOrDefault(FlowStepType.DELAY_MS)
}

data class FlowWithSteps(
    @Embedded val flow: FlowEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "flowId"
    )
    val steps: List<FlowStepEntity>
) {
    val orderedSteps: List<FlowStepEntity>
        get() = steps.sortedBy { it.stepOrder }
}

@Entity(tableName = "terminal_macros")
data class TerminalMacroEntity(
    @PrimaryKey val id: String,
    val label: String,
    val payload: String,
    val format: String = "UTF8", // UTF8 | HEX
    val lineEnding: String = "CRLF", // LF | CRLF | CR | NONE
    val sortOrder: Int = 0
)

enum class TransferDirection {
    SEND_FILE,
    RECEIVE_FILE,
    RUN_FLOW,
    TERMINAL_SESSION
}

@Entity(tableName = "transfer_history")
data class TransferHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val direction: String, // TransferDirection.name
    val title: String,
    val host: String,
    val port: Int,
    val bytesTransferred: Long,
    val durationMs: Long,
    val sha256Hex: String? = null,
    val replyPreview: String? = null,
    val sourceId: String? = null,
    val endpointId: String? = null,
    val succeeded: Boolean,
    val errorMessage: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val versionTag: String? = null
)

/**
 * Stored `.ncng.json` Preset Pack (imported from file / paste / HTTPS URL or saved from current setup).
 * Tracks the full JSON blueprint alongside the exact entity IDs imported from this pack so users can
 * re-open the cherry-picker anytime, refresh URL-subscribed packs, export/copy JSON, or cleanly remove
 * either the preset record alone or its imported library items.
 */
@Entity(tableName = "preset_packs")
data class SavedPresetPackEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val sourceUrl: String? = null,
    val rawJson: String,
    val endpointIdsCsv: String = "",
    val sourceIdsCsv: String = "",
    val flowIdsCsv: String = "",
    val macroIdsCsv: String = "",
    val importedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    // Auto-update metadata for URL-subscribed preset packs (Room v6)
    val cachedEtag: String? = null,
    val autoUpdate: Boolean = true,
    val lastSyncedAtMs: Long = 0L,
    val pendingNewItemsCount: Int = 0,
    val hasUnreviewedUpdate: Boolean = false
) {
    val hasSourceUrl: Boolean
        get() = !sourceUrl.isNullOrBlank()

    fun endpointIdList(): List<String> = splitIds(endpointIdsCsv)
    fun sourceIdList(): List<String> = splitIds(sourceIdsCsv)
    fun flowIdList(): List<String> = splitIds(flowIdsCsv)
    fun macroIdList(): List<String> = splitIds(macroIdsCsv)

    companion object {
        fun joinIds(ids: Collection<String>): String =
            ids.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(",")

        fun splitIds(csv: String): List<String> =
            csv.split(',').map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }
}
