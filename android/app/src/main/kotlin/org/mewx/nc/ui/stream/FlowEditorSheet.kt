package org.mewx.nc.ui.stream

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.mewx.nc.R
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.RemoteSourceVersionManager
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.ui.components.NetcatConnectedButtonGroup
import org.mewx.nc.ui.theme.MonoTelemetryStyle
import java.util.UUID

private val DELAY_PRESET_SECONDS = listOf(0, 1, 2, 3, 5)

/**
 * Scrollable Material 3 Expressive bottom sheet to create or edit a Quick Flow.
 * Flows saved here default to `endpointId = null` so they always run against the active target.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlowEditorSheet(
    existing: FlowWithSteps?,
    sources: List<BinarySourceEntity>,
    initialSourceIds: List<String> = emptyList(),
    activeEndpointLabel: String?,
    onDismiss: () -> Unit,
    onSave: (FlowEntity, List<FlowStepEntity>) -> Unit
) {
    val sourcesById = remember(sources) { sources.associateBy { it.id } }
    val connectLabel = stringResource(R.string.flow_step_connect)

    val seededIds = remember(existing, initialSourceIds, sourcesById) {
        if (existing != null) {
            existing.orderedSteps
                .filter { it.stepTypeEnum() == FlowStepType.SEND_SOURCE }
                .mapNotNull { it.sourceId }
                .filter { it in sourcesById }
        } else {
            initialSourceIds.filter { it in sourcesById }
        }
    }

    val pickedSourceIds = remember(existing?.flow?.id, initialSourceIds) {
        mutableStateListOf<String>().apply { addAll(seededIds) }
    }

    var waitBeforeSend by remember(existing?.flow?.id) {
        mutableStateOf(
            existing?.orderedSteps?.any { it.stepTypeEnum() == FlowStepType.WAIT_FOR_PORT } ?: true
        )
    }

    val initialDelayIdx = remember(existing?.flow?.id) {
        val existingDelayMs = existing?.orderedSteps
            ?.firstOrNull { it.stepTypeEnum() == FlowStepType.DELAY_MS }
            ?.durationMs
        if (existing != null) {
            val sec = ((existingDelayMs ?: 0L) / 1_000L).toInt()
            DELAY_PRESET_SECONDS.indices.minByOrNull { kotlin.math.abs(DELAY_PRESET_SECONDS[it] - sec) } ?: 3
        } else {
            3 // 3s default
        }
    }
    var selectedDelayIdx by remember(existing?.flow?.id) { mutableIntStateOf(initialDelayIdx) }

    var customNameEdited by remember(existing?.flow?.id) { mutableStateOf(existing != null) }
    var flowName by remember(existing?.flow?.id) { mutableStateOf(existing?.flow?.name.orEmpty()) }

    val autoSuggestedName = remember(waitBeforeSend, pickedSourceIds.toList(), sourcesById, connectLabel) {
        val parts = buildList {
            if (waitBeforeSend) add(connectLabel)
            pickedSourceIds.mapNotNull { sourcesById[it]?.name }.forEach { add(it) }
        }
        parts.joinToString(" → ")
    }
    val effectiveName = if (customNameEdited) flowName else autoSuggestedName

    val delaySec = DELAY_PRESET_SECONDS[selectedDelayIdx.coerceIn(0, DELAY_PRESET_SECONDS.lastIndex)]
    val delayMs = delaySec * 1_000L

    val previewPipeline = remember(waitBeforeSend, delayMs, pickedSourceIds.toList(), sourcesById, connectLabel) {
        buildList {
            if (waitBeforeSend) add(connectLabel)
            pickedSourceIds.forEachIndexed { idx, sid ->
                add(sourcesById[sid]?.name ?: "?")
                if (delayMs > 0L && idx < pickedSourceIds.lastIndex) {
                    add(NetcatRepository.formatFlowDuration(delayMs))
                }
            }
        }.joinToString(" → ")
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (existing != null) R.string.flow_edit_title else R.string.stream_dialog_create_flow
                        ),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = activeEndpointLabel?.let {
                            stringResource(R.string.flow_uses_active_target, it)
                        } ?: stringResource(R.string.flow_uses_active_target_any),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = effectiveName,
                    onValueChange = {
                        customNameEdited = true
                        flowName = it
                    },
                    label = { Text(stringResource(R.string.stream_flow_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.stream_flow_wait_first),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = waitBeforeSend, onCheckedChange = { waitBeforeSend = it })
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.flow_delay_between_steps),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NetcatConnectedButtonGroup(
                        labels = DELAY_PRESET_SECONDS.map { sec ->
                            if (sec == 0) stringResource(R.string.flow_delay_none) else "${sec}s"
                        },
                        selectedIndex = selectedDelayIdx,
                        onSelect = { selectedDelayIdx = it }
                    )
                }

                if (pickedSourceIds.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = previewPipeline,
                                style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                                color = MaterialTheme.colorScheme.primary
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            pickedSourceIds.forEachIndexed { idx, sid ->
                                val srcName = sourcesById[sid]?.name ?: sid
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${idx + 1}. $srcName",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        enabled = idx > 0,
                                        onClick = {
                                            val item = pickedSourceIds.removeAt(idx)
                                            pickedSourceIds.add(idx - 1, item)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        enabled = idx < pickedSourceIds.lastIndex,
                                        onClick = {
                                            val item = pickedSourceIds.removeAt(idx)
                                            pickedSourceIds.add(idx + 1, item)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { pickedSourceIds.removeAt(idx) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.stream_flow_pick_sources),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (sources.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stream_flow_need_source),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    sources.forEach { src ->
                        val isReady = src.kindEnum() == BinarySourceKind.LOCAL_SAF ||
                            RemoteSourceVersionManager.hasUsableLocalCopy(src)
                        val count = pickedSourceIds.count { it == src.id }
                        Card(
                            onClick = { pickedSourceIds.add(src.id) },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (count > 0) "${src.name} (×$count)" else src.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isReady) {
                                            src.activeVersionTag ?: stringResource(R.string.status_ready)
                                        } else {
                                            stringResource(R.string.version_badge_unpinned)
                                        },
                                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    enabled = effectiveName.isNotBlank() && pickedSourceIds.isNotEmpty(),
                    onClick = {
                        val flowId = existing?.flow?.id ?: "flow-${UUID.randomUUID()}"
                        val steps = buildList {
                            var order = 0
                            if (waitBeforeSend) {
                                add(
                                    FlowStepEntity(
                                        flowId = flowId,
                                        stepOrder = order++,
                                        stepType = FlowStepType.WAIT_FOR_PORT.name,
                                        endpointId = null,
                                        timeoutSec = 30
                                    )
                                )
                            }
                            pickedSourceIds.forEachIndexed { idx, sid ->
                                add(
                                    FlowStepEntity(
                                        flowId = flowId,
                                        stepOrder = order++,
                                        stepType = FlowStepType.SEND_SOURCE.name,
                                        endpointId = null,
                                        sourceId = sid
                                    )
                                )
                                if (delayMs > 0L && idx < pickedSourceIds.lastIndex) {
                                    add(
                                        FlowStepEntity(
                                            flowId = flowId,
                                            stepOrder = order++,
                                            stepType = FlowStepType.DELAY_MS.name,
                                            durationMs = delayMs
                                        )
                                    )
                                }
                            }
                        }
                        val flowEntity = (existing?.flow ?: FlowEntity(id = flowId, name = effectiveName.trim()))
                            .copy(name = effectiveName.trim())
                        onSave(flowEntity, steps)
                    },
                    modifier = Modifier.weight(1.4f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Spacer(Modifier.width(2.dp))
                    Text(
                        stringResource(
                            if (existing != null) R.string.action_save else R.string.action_create
                        )
                    )
                }
            }
        }
    }
}
