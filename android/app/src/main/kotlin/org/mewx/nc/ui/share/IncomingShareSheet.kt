package org.mewx.nc.ui.share

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mewx.nc.R
import org.mewx.nc.data.NetcatRepository
import org.mewx.nc.data.SafFileMetadata
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.engine.HexCodec
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.theme.MonoTelemetryStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingShareSheet(
    sharedUri: Uri,
    endpoints: List<EndpointEntity>,
    selectedEndpointId: String? = null,
    onStreamNow: (EndpointEntity, String, Long) -> Unit,
    onSaveToSources: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val initialMeta = remember(sharedUri) {
        SafFileMetadata(
            displayName = sharedUri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.takeIf { it.isNotBlank() }
                ?: "binary.bin",
            sizeBytes = -1L
        )
    }
    val meta by produceState(initialValue = initialMeta, key1 = sharedUri) {
        value = withContext(Dispatchers.IO) {
            NetcatRepository.inspectSafUri(context, sharedUri)
        }
    }
    var selectedEp by remember(endpoints, selectedEndpointId) {
        mutableStateOf(
            endpoints.firstOrNull { it.id == selectedEndpointId } ?: endpoints.firstOrNull()
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(meta.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (meta.sizeBytes >= 0L) HexCodec.formatBytesReadable(meta.sizeBytes) else "…",
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (endpoints.isEmpty()) {
                Text(
                    text = stringResource(R.string.share_no_endpoints),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(stringResource(R.string.share_stream_to), style = MaterialTheme.typography.labelLarge)
                LazyRow(
                    modifier = Modifier.testTag(NetcatTestTags.SHARE_SHEET_ENDPOINTS_ROW),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(endpoints, key = { it.id }) { ep ->
                        AssistChip(
                            modifier = Modifier.testTag(NetcatTestTags.shareEndpointChip(ep.id)),
                            onClick = { selectedEp = ep },
                            label = {
                                Text(if (selectedEp?.id == ep.id) "✓ ${ep.name} :${ep.port}" else "${ep.name} :${ep.port}")
                            }
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onSaveToSources,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(NetcatTestTags.SHARE_SHEET_SAVE_BTN)
                ) {
                    Text(stringResource(R.string.share_save_to_sources))
                }
                Button(
                    enabled = selectedEp != null,
                    onClick = { selectedEp?.let { onStreamNow(it, meta.displayName, meta.sizeBytes) } },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(NetcatTestTags.SHARE_SHEET_STREAM_BTN),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.share_stream_now))
                }
            }
        }
    }
}
