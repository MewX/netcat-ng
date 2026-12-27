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
    val readReplyTimeoutMs: Int = 1_500,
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
                    DefaultRemoteSourceFetcher.validateDownloadUrl(url)
                }
                else -> throw IllegalArgumentException("Unsupported remoteSource kind '${src.kind}' on '${src.name}'")
            }
        }

        for (flow in pack.flows) {
            require(flow.name.isNotBlank()) { "Flow name must not be blank" }
            for (step in flow.steps) {
                val parsed = runCatching { FlowStepType.valueOf(step.type.uppercase()) }.getOrNull()
                    ?: throw IllegalArgumentException("Unknown flow step type '${step.type}' in flow '${flow.name}'")
                if (parsed == FlowStepType.DELAY_MS) {
                    require(step.durationMs >= 0L) { "Delay durationMs must be >= 0" }
                }
            }
        }

        for (macro in pack.macros) {
            require(macro.label.isNotBlank()) { "Macro label must not be blank" }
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
}
