package org.mewx.nc.data.preset

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.TerminalMacroEntity
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import java.util.UUID

@Serializable
data class PresetPackV1(
    val schemaVersion: Int = 1,
    val packName: String,
    val description: String = "",
    val enableModules: List<String> = emptyList(),
    val endpoints: List<PresetEndpointDto> = emptyList(),
    val remoteSources: List<PresetRemoteSourceDto> = emptyList(),
    val flows: List<PresetFlowDto> = emptyList(),
    val macros: List<PresetMacroDto> = emptyList()
)

@Serializable
data class PresetEndpointDto(
    val id: String = "",
    val name: String,
    val host: String,
    val port: Int,
    val bindToWifiLan: Boolean = true,
    val halfCloseOnEof: Boolean = true,
    val readReplyTimeoutMs: Int = 0,
    val waitForPortTimeoutSec: Int = 0
)

@Serializable
data class PresetRemoteSourceDto(
    val id: String = "",
    val name: String,
    val kind: String = "GITHUB_RELEASE", // GITHUB_RELEASE | HTTPS_URL
    val tag: String = "",
    val repo: String? = null,
    val url: String? = null,
    val assetPattern: String = "*",
    val pinnedTag: String? = null
)

@Serializable
data class PresetFlowDto(
    val id: String = "",
    val name: String,
    val description: String = "",
    val steps: List<PresetFlowStepDto> = emptyList()
)

@Serializable
data class PresetFlowStepDto(
    val type: String, // WAIT_FOR_PORT | SEND_SOURCE | DELAY_MS | SEND_PACKET
    val endpointId: String? = null,
    val sourceId: String? = null,
    val durationMs: Long = 0L,
    val timeoutSec: Int = 30,
    val payload: String = "",
    val format: String = "UTF8",
    val protocol: String = "TCP"
)

@Serializable
data class PresetMacroDto(
    val id: String = "",
    val label: String,
    val payload: String,
    val format: String = "UTF8",
    val lineEnding: String = "CRLF"
)

data class MappedPresetEntities(
    val endpoints: List<EndpointEntity>,
    val remoteSources: List<BinarySourceEntity>,
    val flowsWithSteps: List<Pair<FlowEntity, List<FlowStepEntity>>>,
    val macros: List<TerminalMacroEntity>
)

/**
 * Live resolution of which items from a [PresetPackV1] currently exist in the user's Room library.
 * Serves as the single source of truth across Preset cards, Cherry-Pick sheets, Delete dialogs,
 * and cascade deletions so Stream tab and Hosts -> Presets never drift out of sync.
 */
data class PresetLibraryMatch(
    val matchedEndpoints: List<EndpointEntity>,
    val matchedSources: List<BinarySourceEntity>,
    val matchedFlows: List<FlowWithSteps>,
    val matchedMacros: List<TerminalMacroEntity>,
    val packEndpointCount: Int,
    val packSourceCount: Int,
    val packFlowCount: Int,
    val packMacroCount: Int
) {
    val matchedEndpointIds: Set<String> get() = matchedEndpoints.mapTo(LinkedHashSet()) { it.id }
    val matchedSourceIds: Set<String> get() = matchedSources.mapTo(LinkedHashSet()) { it.id }
    val matchedFlowIds: Set<String> get() = matchedFlows.mapTo(LinkedHashSet()) { it.flow.id }
    val matchedMacroIds: Set<String> get() = matchedMacros.mapTo(LinkedHashSet()) { it.id }

    val matchedEndpointCount: Int get() = matchedEndpoints.size
    val matchedSourceCount: Int get() = matchedSources.size
    val matchedFlowCount: Int get() = matchedFlows.size
    val matchedMacroCount: Int get() = matchedMacros.size

    val totalMatchedCount: Int
        get() = matchedEndpoints.size + matchedSources.size + matchedFlows.size + matchedMacros.size

    val totalPackCount: Int
        get() = packEndpointCount + packSourceCount + packFlowCount + packMacroCount
}

/**
 * Semantic diff between an older saved preset snapshot and a freshly fetched remote preset pack.
 */
data class PresetPackDiff(
    val addedSources: Int = 0,
    val removedSources: Int = 0,
    val addedEndpoints: Int = 0,
    val removedEndpoints: Int = 0,
    val addedFlows: Int = 0,
    val removedFlows: Int = 0,
    val addedMacros: Int = 0,
    val removedMacros: Int = 0,
    val metadataChanged: Boolean = false
) {
    val totalAddedItems: Int
        get() = addedSources + addedEndpoints + addedFlows + addedMacros

    val totalRemovedItems: Int
        get() = removedSources + removedEndpoints + removedFlows + removedMacros

    val hasChanges: Boolean
        get() = totalAddedItems > 0 || totalRemovedItems > 0 || metadataChanged
}

/**
 * Serializer, validator, and mapper for `.ncng.json` v1 Preset Packs.
 */
object PresetPackCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(pack: PresetPackV1): String {
        validate(pack)
        return json.encodeToString(PresetPackV1.serializer(), pack)
    }

    /**
     * Canonicalizes a remote preset pack URL so visually equivalent variants (uppercase scheme/host,
     * default `:443`/`:80` port, trailing `/`, `#fragment`, surrounding whitespace) resolve to the
     * exact same identity for deduplication.
     */
    fun normalizePresetUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val uri = java.net.URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return trimmed
            val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return trimmed
            val isDefaultPort = (scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)
            val portPart = if (uri.port > 0 && !isDefaultPort) ":${uri.port}" else ""
            val rawPath = uri.rawPath.orEmpty()
            val cleanPath = rawPath.trimEnd('/')
            val queryPart = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
            "$scheme://$host$portPart$cleanPath$queryPart"
        }.getOrDefault(trimmed.trimEnd('/'))
    }

    fun decode(rawJson: String): Result<PresetPackV1> = runCatching {
        val pack = json.decodeFromString(PresetPackV1.serializer(), rawJson)
        validate(pack)
        pack
    }

    fun validate(pack: PresetPackV1) {
        require(pack.schemaVersion == 1) {
            "Unsupported preset schemaVersion=${pack.schemaVersion}; expected 1"
        }
        require(pack.packName.isNotBlank()) { "packName must not be blank" }

        for (ep in pack.endpoints) {
            require(ep.name.isNotBlank()) { "Endpoint name must not be blank" }
            require(ep.host.isNotBlank()) { "Endpoint '${ep.name}' host must not be blank" }
            require(ep.port in 1..65535) { "Endpoint '${ep.name}' has invalid port ${ep.port}" }
        }

        for (src in pack.remoteSources) {
            require(src.name.isNotBlank()) { "Remote source name must not be blank" }
            when (src.kind.uppercase()) {
                "GITHUB_RELEASE" -> {
                    val repo = src.repo
                    require(!repo.isNullOrBlank()) { "GitHub source '${src.name}' requires 'repo'" }
                    DefaultRemoteSourceFetcher.normalizeOwnerRepo(repo)
                }
                "HTTPS_URL" -> {
                    val url = src.url
                    require(!url.isNullOrBlank()) { "HTTPS source '${src.name}' requires 'url'" }
                    DefaultRemoteSourceFetcher.validateHttpsOrLoopbackUrl(url)
                }
                else -> throw IllegalArgumentException("Unsupported remoteSource kind '${src.kind}' on '${src.name}'")
            }
        }

        for (flow in pack.flows) {
            require(flow.name.isNotBlank()) { "Flow name must not be blank" }
            for (step in flow.steps) {
                val parsed = runCatching { FlowStepType.valueOf(step.type.uppercase()) }.getOrNull()
                    ?: throw IllegalArgumentException("Unknown flow step type '${step.type}' in flow '${flow.name}'")
                when (parsed) {
                    FlowStepType.DELAY_MS -> require(step.durationMs >= 0L) { "Delay durationMs must be >= 0" }
                    FlowStepType.WAIT_FOR_PORT -> require(step.timeoutSec > 0) { "WAIT_FOR_PORT timeoutSec must be > 0" }
                    FlowStepType.SEND_SOURCE -> require(!step.sourceId.isNullOrBlank()) {
                        "SEND_SOURCE step in flow '${flow.name}' requires non-blank sourceId"
                    }
                    FlowStepType.SEND_PACKET -> {
                        val fmt = step.format.uppercase()
                        require(fmt == "UTF8" || fmt == "HEX") {
                            "Unsupported packet format '${step.format}' in flow '${flow.name}'"
                        }
                        if (fmt == "HEX" && step.payload.isNotBlank()) {
                            org.mewx.nc.engine.HexCodec.decode(step.payload)
                        }
                        val proto = step.protocol.uppercase()
                        require(proto == "TCP" || proto == "UDP") {
                            "Unsupported packet protocol '${step.protocol}' in flow '${flow.name}'"
                        }
                    }
                }
            }
        }

        for (macro in pack.macros) {
            require(macro.label.isNotBlank()) { "Macro label must not be blank" }
            val fmt = macro.format.uppercase()
            require(fmt == "UTF8" || fmt == "HEX") { "Unsupported macro format '${macro.format}' on '${macro.label}'" }
            val le = macro.lineEnding.uppercase()
            require(le in setOf("LF", "CRLF", "CR", "NONE")) {
                "Unsupported macro lineEnding '${macro.lineEnding}' on '${macro.label}'"
            }
        }
    }

    fun toEntities(pack: PresetPackV1): MappedPresetEntities {
        validate(pack)
        val endpoints = pack.endpoints.mapIndexed { idx, ep ->
            EndpointEntity(
                id = ep.id.ifBlank { "ep-${UUID.randomUUID()}" },
                name = ep.name.trim(),
                host = ep.host.trim(),
                port = ep.port,
                bindToWifiLan = ep.bindToWifiLan,
                halfCloseOnEof = ep.halfCloseOnEof,
                readReplyTimeoutMs = ep.readReplyTimeoutMs.coerceIn(0, 30_000),
                waitForPortTimeoutSec = ep.waitForPortTimeoutSec.coerceIn(0, 300),
                sortOrder = idx
            )
        }

        val remoteSources = pack.remoteSources.mapIndexed { idx, src ->
            val kind = BinarySourceKind.valueOf(src.kind.uppercase())
            val normalizedTarget = if (kind == BinarySourceKind.GITHUB_RELEASE) {
                DefaultRemoteSourceFetcher.normalizeOwnerRepo(src.repo!!)
            } else {
                src.url!!.trim()
            }
            BinarySourceEntity(
                id = src.id.ifBlank { "src-${UUID.randomUUID()}" },
                name = src.name.trim(),
                kind = kind.name,
                tag = src.tag.trim(),
                uriOrUrl = normalizedTarget,
                assetPattern = src.assetPattern.ifBlank { "*" },
                pinnedTag = src.pinnedTag?.takeIf { it.isNotBlank() },
                sortOrder = idx
            )
        }

        val flowsWithSteps = pack.flows.mapIndexed { idx, fl ->
            val flowId = fl.id.ifBlank { "flow-${UUID.randomUUID()}" }
            val flowEntity = FlowEntity(
                id = flowId,
                name = fl.name.trim(),
                description = fl.description.trim(),
                sortOrder = idx
            )
            val steps = fl.steps.mapIndexed { sIdx, st ->
                FlowStepEntity(
                    flowId = flowId,
                    stepOrder = sIdx,
                    stepType = st.type.uppercase(),
                    endpointId = st.endpointId,
                    sourceId = st.sourceId,
                    durationMs = st.durationMs,
                    timeoutSec = st.timeoutSec,
                    packetPayload = st.payload,
                    packetFormat = st.format.uppercase(),
                    packetProtocol = st.protocol.uppercase()
                )
            }
            flowEntity to steps
        }

        val macros = pack.macros.mapIndexed { idx, m ->
            TerminalMacroEntity(
                id = m.id.ifBlank { "macro-${UUID.randomUUID()}" },
                label = m.label.trim(),
                payload = m.payload,
                format = m.format.uppercase(),
                lineEnding = m.lineEnding.uppercase(),
                sortOrder = idx
            )
        }

        return MappedPresetEntities(endpoints, remoteSources, flowsWithSteps, macros)
    }

    fun fromEntities(
        packName: String,
        description: String,
        endpoints: List<EndpointEntity>,
        sources: List<BinarySourceEntity>,
        flows: List<FlowWithSteps>,
        macros: List<TerminalMacroEntity>
    ): PresetPackV1 {
        // Export only portable remote sources (local SAF URIs are device-private and excluded)
        val portableSources = sources.filter { it.kindEnum() != BinarySourceKind.LOCAL_SAF }.map { src ->
            val isGithub = src.kindEnum() == BinarySourceKind.GITHUB_RELEASE
            PresetRemoteSourceDto(
                id = src.id,
                name = src.name,
                kind = src.kind,
                tag = src.tag,
                repo = if (isGithub) src.uriOrUrl else null,
                url = if (!isGithub) src.uriOrUrl else null,
                assetPattern = src.assetPattern,
                pinnedTag = src.activeVersionTag
            )
        }
        return PresetPackV1(
            schemaVersion = 1,
            packName = packName,
            description = description,
            endpoints = endpoints.map {
                PresetEndpointDto(
                    id = it.id,
                    name = it.name,
                    host = it.host,
                    port = it.port,
                    bindToWifiLan = it.bindToWifiLan,
                    halfCloseOnEof = it.halfCloseOnEof,
                    readReplyTimeoutMs = it.readReplyTimeoutMs,
                    waitForPortTimeoutSec = it.waitForPortTimeoutSec
                )
            },
            remoteSources = portableSources,
            flows = flows.map { fws ->
                PresetFlowDto(
                    id = fws.flow.id,
                    name = fws.flow.name,
                    description = fws.flow.description,
                    steps = fws.orderedSteps.map { st ->
                        PresetFlowStepDto(
                            type = st.stepType,
                            endpointId = st.endpointId,
                            sourceId = st.sourceId,
                            durationMs = st.durationMs,
                            timeoutSec = st.timeoutSec,
                            payload = st.packetPayload,
                            format = st.packetFormat,
                            protocol = st.packetProtocol
                        )
                    }
                )
            },
            macros = macros.map {
                PresetMacroDto(
                    id = it.id,
                    label = it.label,
                    payload = it.payload,
                    format = it.format,
                    lineEnding = it.lineEnding
                )
            }
        )
    }

    fun findMatchingEndpoint(
        dto: PresetEndpointDto,
        existing: List<EndpointEntity>
    ): EndpointEntity? {
        if (dto.id.isNotBlank()) {
            existing.firstOrNull { it.id == dto.id }?.let { return it }
        }
        val targetHost = dto.host.trim()
        return existing.firstOrNull {
            it.host.trim().equals(targetHost, ignoreCase = true) && it.port == dto.port
        }
    }

    fun findMatchingEndpointEntity(
        incoming: EndpointEntity,
        existing: List<EndpointEntity>
    ): EndpointEntity? {
        existing.firstOrNull { it.id == incoming.id }?.let { return it }
        val targetHost = incoming.host.trim()
        return existing.firstOrNull {
            it.host.trim().equals(targetHost, ignoreCase = true) && it.port == incoming.port
        }
    }

    fun findMatchingSource(
        dto: PresetRemoteSourceDto,
        existing: List<BinarySourceEntity>
    ): BinarySourceEntity? {
        if (dto.id.isNotBlank()) {
            existing.firstOrNull { it.id == dto.id }?.let { return it }
        }
        val kind = runCatching { BinarySourceKind.valueOf(dto.kind.uppercase()) }.getOrNull() ?: return null
        val targetPattern = dto.assetPattern.trim().ifBlank { "*" }
        return when (kind) {
            BinarySourceKind.GITHUB_RELEASE -> {
                val repo = dto.repo?.trim()?.takeIf { it.isNotBlank() } ?: return null
                findMatchingGithubSource(
                    targetId = dto.id.trim(),
                    repo = repo,
                    targetPattern = targetPattern,
                    existing = existing
                )
            }
            BinarySourceKind.HTTPS_URL -> {
                val url = dto.url?.trim()?.takeIf { it.isNotBlank() } ?: return null
                existing.firstOrNull { cur ->
                    cur.kindEnum() == BinarySourceKind.HTTPS_URL &&
                        cur.uriOrUrl.trim().equals(url, ignoreCase = true)
                }
            }
            BinarySourceKind.LOCAL_SAF -> null
        }
    }

    fun findMatchingSourceEntity(
        incoming: BinarySourceEntity,
        existing: List<BinarySourceEntity>
    ): BinarySourceEntity? {
        existing.firstOrNull { it.id == incoming.id }?.let { return it }
        val kind = incoming.kindEnum()
        val targetPattern = incoming.assetPattern.trim().ifBlank { "*" }
        return when (kind) {
            BinarySourceKind.GITHUB_RELEASE -> findMatchingGithubSource(
                targetId = incoming.id.trim(),
                repo = incoming.uriOrUrl,
                targetPattern = targetPattern,
                existing = existing
            )
            BinarySourceKind.HTTPS_URL -> existing.firstOrNull { cur ->
                cur.kindEnum() == BinarySourceKind.HTTPS_URL &&
                    cur.uriOrUrl.trim().equals(incoming.uriOrUrl.trim(), ignoreCase = true)
            }
            BinarySourceKind.LOCAL_SAF -> null
        }
    }

    /**
     * Glob-aware GitHub/Forgejo source matcher that bridges preset wildcard patterns
     * (e.g. `*tool*.elf`) with narrowed concrete patterns/filenames saved after manual picker
     * additions or first downloads (e.g. `tool.elf`, `tool-*.bin`), while strictly preventing
     * cross-variant false positives when a single repository publishes multiple distinct targets.
     */
    private fun findMatchingGithubSource(
        targetId: String,
        repo: String,
        targetPattern: String,
        existing: List<BinarySourceEntity>
    ): BinarySourceEntity? {
        val candidates = existing.filter { cur ->
            cur.kindEnum() == BinarySourceKind.GITHUB_RELEASE &&
                DefaultRemoteSourceFetcher.isSameRepo(cur.uriOrUrl, repo)
        }
        if (candidates.isEmpty()) return null

        val dtoPattern = targetPattern.trim().ifBlank { "*" }

        // 1. Exact case-insensitive pattern equality
        candidates.firstOrNull { cur ->
            cur.assetPattern.trim().ifBlank { "*" }.equals(dtoPattern, ignoreCase = true)
        }?.let { return it }

        // 2. Live resolved/downloaded filename matches the preset's glob pattern
        candidates.firstOrNull { cur ->
            cur.resolvedFileName.isNotBlank() &&
                DefaultRemoteSourceFetcher.matchesAssetPattern(cur.resolvedFileName, dtoPattern)
        }?.let { return it }

        // 3. Narrowed pattern compatibility (e.g. `tool-*.bin` matches `*tool*`, or `tool.elf` matches `*tool*.elf`)
        candidates.firstOrNull { cur ->
            val curPattern = cur.assetPattern.trim().ifBlank { "*" }
            !isGenericAssetPattern(curPattern) &&
                DefaultRemoteSourceFetcher.matchesAssetPattern(curPattern, dtoPattern)
        }?.let { return it }

        if (!isGenericAssetPattern(dtoPattern)) {
            candidates.firstOrNull { cur ->
                val curPattern = cur.assetPattern.trim().ifBlank { "*" }
                !isGenericAssetPattern(curPattern) &&
                    DefaultRemoteSourceFetcher.matchesAssetPattern(dtoPattern, curPattern)
            }?.let { return it }
        }

        // 4. Cleared-cache / unpinned generic (`*`) manual entry fallback with multi-variant guard
        val requiredStemTokens = extractDistinctivePatternTokens(dtoPattern)
        return candidates.firstOrNull { cur ->
            val curPattern = cur.assetPattern.trim().ifBlank { "*" }
            if (cur.resolvedFileName.isNotBlank() || curPattern != "*") return@firstOrNull false
            // Never cross-match an entity that explicitly carries a different preset ID
            if (targetId.isNotBlank() && !isAutoGeneratedSourceId(cur.id) && cur.id != targetId) {
                return@firstOrNull false
            }
            if (isGenericAssetPattern(dtoPattern) || requiredStemTokens.isEmpty()) {
                true
            } else {
                // Trap: Exclude cur.uriOrUrl from the haystack! Shared repos (e.g. "phantomptr/ps5drive")
                // contain one platform's name in the repo slug and would falsely match a manual PS4 source.
                val haystack = "${cur.name} ${cur.tag}".lowercase()
                requiredStemTokens.all { token -> haystack.contains(token) }
            }
        }
    }

    private fun isGenericAssetPattern(pattern: String): Boolean {
        val p = pattern.trim().lowercase()
        return p.isEmpty() ||
            p == "*" ||
            DefaultRemoteSourceFetcher.KNOWN_PAYLOAD_EXTENSIONS.any { ext -> p == "*$ext" }
    }

    private fun isAutoGeneratedSourceId(id: String): Boolean {
        val trimmed = id.trim()
        return trimmed.startsWith("remote-") ||
            trimmed.startsWith("https-") ||
            trimmed.startsWith("saf-") ||
            trimmed.startsWith("src-")
    }

    private fun extractDistinctivePatternTokens(pattern: String): List<String> {
        var stem = pattern.trim().lowercase()
        for (ext in DefaultRemoteSourceFetcher.KNOWN_PAYLOAD_EXTENSIONS) {
            if (stem.endsWith(ext)) {
                stem = stem.removeSuffix(ext)
                break
            }
        }
        return stem
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 }
            .distinct()
    }

    fun findMatchingFlow(
        dto: PresetFlowDto,
        existing: List<FlowWithSteps>
    ): FlowWithSteps? {
        if (dto.id.isNotBlank()) {
            existing.firstOrNull { it.flow.id == dto.id }?.let { return it }
        }
        val targetName = dto.name.trim()
        return existing.firstOrNull { it.flow.name.trim().equals(targetName, ignoreCase = true) }
    }

    fun findMatchingFlowEntity(
        incoming: FlowEntity,
        existing: List<FlowWithSteps>
    ): FlowWithSteps? {
        existing.firstOrNull { it.flow.id == incoming.id }?.let { return it }
        val targetName = incoming.name.trim()
        return existing.firstOrNull { it.flow.name.trim().equals(targetName, ignoreCase = true) }
    }

    fun findMatchingMacro(
        dto: PresetMacroDto,
        existing: List<TerminalMacroEntity>
    ): TerminalMacroEntity? {
        if (dto.id.isNotBlank()) {
            existing.firstOrNull { it.id == dto.id }?.let { return it }
        }
        val targetLabel = dto.label.trim()
        return existing.firstOrNull {
            it.label.trim().equals(targetLabel, ignoreCase = true) &&
                it.payload == dto.payload &&
                it.format.equals(dto.format, ignoreCase = true)
        }
    }

    fun findMatchingMacroEntity(
        incoming: TerminalMacroEntity,
        existing: List<TerminalMacroEntity>
    ): TerminalMacroEntity? {
        existing.firstOrNull { it.id == incoming.id }?.let { return it }
        val targetLabel = incoming.label.trim()
        return existing.firstOrNull {
            it.label.trim().equals(targetLabel, ignoreCase = true) &&
                it.payload == incoming.payload &&
                it.format.equals(incoming.format, ignoreCase = true)
        }
    }

    /**
     * Resolves every item in [pack] that currently exists in the user's live library.
     * When [pack] is non-null, matching is computed purely against [pack]'s current blueprint
     * (never inflated by stale `tracked*Ids` removed from a refreshed pack); [tracked*Ids] are
     * only consulted as a fallback if [pack] could not be decoded.
     */
    fun resolvePackLibraryMatch(
        pack: PresetPackV1?,
        endpoints: List<EndpointEntity>,
        sources: List<BinarySourceEntity>,
        flows: List<FlowWithSteps>,
        macros: List<TerminalMacroEntity>,
        trackedEndpointIds: Collection<String> = emptyList(),
        trackedSourceIds: Collection<String> = emptyList(),
        trackedFlowIds: Collection<String> = emptyList(),
        trackedMacroIds: Collection<String> = emptyList()
    ): PresetLibraryMatch {
        if (pack != null) {
            val matchedEp = LinkedHashMap<String, EndpointEntity>()
            pack.endpoints.forEach { dto ->
                findMatchingEndpoint(dto, endpoints)?.let { matchedEp.putIfAbsent(it.id, it) }
            }
            val matchedSrc = LinkedHashMap<String, BinarySourceEntity>()
            pack.remoteSources.forEach { dto ->
                findMatchingSource(dto, sources)?.let { matchedSrc.putIfAbsent(it.id, it) }
            }
            val matchedFl = LinkedHashMap<String, FlowWithSteps>()
            pack.flows.forEach { dto ->
                findMatchingFlow(dto, flows)?.let { matchedFl.putIfAbsent(it.flow.id, it) }
            }
            val matchedMc = LinkedHashMap<String, TerminalMacroEntity>()
            pack.macros.forEach { dto ->
                findMatchingMacro(dto, macros)?.let { matchedMc.putIfAbsent(it.id, it) }
            }
            return PresetLibraryMatch(
                matchedEndpoints = matchedEp.values.toList(),
                matchedSources = matchedSrc.values.toList(),
                matchedFlows = matchedFl.values.toList(),
                matchedMacros = matchedMc.values.toList(),
                packEndpointCount = pack.endpoints.size,
                packSourceCount = pack.remoteSources.size,
                packFlowCount = pack.flows.size,
                packMacroCount = pack.macros.size
            )
        }

        val epSet = trackedEndpointIds.toSet()
        val srcSet = trackedSourceIds.toSet()
        val flowSet = trackedFlowIds.toSet()
        val macroSet = trackedMacroIds.toSet()
        return PresetLibraryMatch(
            matchedEndpoints = endpoints.filter { it.id in epSet },
            matchedSources = sources.filter { it.id in srcSet },
            matchedFlows = flows.filter { it.flow.id in flowSet },
            matchedMacros = macros.filter { it.id in macroSet },
            packEndpointCount = 0,
            packSourceCount = 0,
            packFlowCount = 0,
            packMacroCount = 0
        )
    }

    /**
     * Counts how many distinct items belonging to [pack] currently exist in the user's live library.
     */
    fun countPackItemsInLibrary(
        pack: PresetPackV1?,
        endpoints: List<EndpointEntity>,
        sources: List<BinarySourceEntity>,
        flows: List<FlowWithSteps>,
        macros: List<TerminalMacroEntity>,
        trackedEndpointIds: Collection<String> = emptyList(),
        trackedSourceIds: Collection<String> = emptyList(),
        trackedFlowIds: Collection<String> = emptyList(),
        trackedMacroIds: Collection<String> = emptyList()
    ): Int = resolvePackLibraryMatch(
        pack = pack,
        endpoints = endpoints,
        sources = sources,
        flows = flows,
        macros = macros,
        trackedEndpointIds = trackedEndpointIds,
        trackedSourceIds = trackedSourceIds,
        trackedFlowIds = trackedFlowIds,
        trackedMacroIds = trackedMacroIds
    ).totalMatchedCount

    /**
     * Computes a semantic diff between [oldPack] and [newPack], ignoring JSON formatting/whitespace
     * differences so unchanged remote responses do not trigger false update badges.
     */
    fun diffPresetPacks(oldPack: PresetPackV1, newPack: PresetPackV1): PresetPackDiff {
        fun epKey(dto: PresetEndpointDto): String =
            dto.id.trim().lowercase().ifBlank { "${dto.host.trim().lowercase()}:${dto.port}" }

        fun srcKey(dto: PresetRemoteSourceDto): String {
            val id = dto.id.trim().lowercase()
            if (id.isNotBlank()) return "id:$id"
            val kind = dto.kind.trim().uppercase()
            return if (kind == "GITHUB_RELEASE") {
                val normRepo = runCatching { DefaultRemoteSourceFetcher.normalizeOwnerRepo(dto.repo.orEmpty()) }
                    .getOrDefault(dto.repo.orEmpty().trim())
                    .lowercase()
                "gh:$normRepo|${dto.assetPattern.trim().ifBlank { "*" }.lowercase()}"
            } else {
                "url:${dto.url.orEmpty().trim().lowercase()}"
            }
        }

        fun flowKey(dto: PresetFlowDto): String =
            dto.id.trim().lowercase().ifBlank { dto.name.trim().lowercase() }

        fun macroKey(dto: PresetMacroDto): String =
            dto.id.trim().lowercase().ifBlank { "${dto.label.trim().lowercase()}|${dto.format.uppercase()}|${dto.payload}" }

        val oldEpKeys = oldPack.endpoints.mapTo(HashSet(), ::epKey)
        val newEpKeys = newPack.endpoints.mapTo(HashSet(), ::epKey)
        val oldSrcKeys = oldPack.remoteSources.mapTo(HashSet(), ::srcKey)
        val newSrcKeys = newPack.remoteSources.mapTo(HashSet(), ::srcKey)
        val oldFlowKeys = oldPack.flows.mapTo(HashSet(), ::flowKey)
        val newFlowKeys = newPack.flows.mapTo(HashSet(), ::flowKey)
        val oldMacroKeys = oldPack.macros.mapTo(HashSet(), ::macroKey)
        val newMacroKeys = newPack.macros.mapTo(HashSet(), ::macroKey)

        val metaChanged = normalizePackForDiff(oldPack) != normalizePackForDiff(newPack)

        return PresetPackDiff(
            addedSources = (newSrcKeys - oldSrcKeys).size,
            removedSources = (oldSrcKeys - newSrcKeys).size,
            addedEndpoints = (newEpKeys - oldEpKeys).size,
            removedEndpoints = (oldEpKeys - newEpKeys).size,
            addedFlows = (newFlowKeys - oldFlowKeys).size,
            removedFlows = (oldFlowKeys - newFlowKeys).size,
            addedMacros = (newMacroKeys - oldMacroKeys).size,
            removedMacros = (oldMacroKeys - newMacroKeys).size,
            metadataChanged = metaChanged
        )
    }

    private fun normalizePackForDiff(pack: PresetPackV1): PresetPackV1 = pack.copy(
        packName = pack.packName.trim(),
        description = pack.description.trim(),
        enableModules = pack.enableModules.map { it.trim().lowercase() },
        endpoints = pack.endpoints.map {
            it.copy(id = it.id.trim(), name = it.name.trim(), host = it.host.trim())
        },
        remoteSources = pack.remoteSources.map {
            val normRepo = it.repo?.trim()?.takeIf { r -> r.isNotBlank() }?.let { r ->
                runCatching { DefaultRemoteSourceFetcher.normalizeOwnerRepo(r) }.getOrDefault(r)
            }
            it.copy(
                id = it.id.trim(),
                name = it.name.trim(),
                kind = it.kind.trim().uppercase(),
                tag = it.tag.trim(),
                repo = normRepo,
                url = it.url?.trim(),
                assetPattern = it.assetPattern.trim().ifBlank { "*" },
                pinnedTag = it.pinnedTag?.trim()?.takeIf { t -> t.isNotBlank() }
            )
        },
        flows = pack.flows.map { fl ->
            fl.copy(
                id = fl.id.trim(),
                name = fl.name.trim(),
                description = fl.description.trim(),
                steps = fl.steps.map { st ->
                    st.copy(
                        type = st.type.trim().uppercase(),
                        endpointId = st.endpointId?.trim()?.takeIf { e -> e.isNotBlank() },
                        sourceId = st.sourceId?.trim()?.takeIf { s -> s.isNotBlank() },
                        format = st.format.trim().uppercase(),
                        protocol = st.protocol.trim().uppercase()
                    )
                }
            )
        },
        macros = pack.macros.map { m ->
            m.copy(
                id = m.id.trim(),
                label = m.label.trim(),
                format = m.format.trim().uppercase(),
                lineEnding = m.lineEnding.trim().uppercase()
            )
        }
    )
}
