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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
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
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.data.preset.PresetPackV1
import org.mewx.nc.data.preset.PresetRemoteSourceDto
import org.mewx.nc.flavor.FlavorPresetCatalog
import org.mewx.nc.ui.theme.MonoTelemetryStyle

/**
 * Community Preset Pack browser & cherry-picker (ONLY shown in `foss` flavor; completely empty
 * and stripped in `play` flavor). Lets users either load an entire preset pack in 1 tap OR pick
 * specific repositories (e.g. just 2-3 ELF tools) without cluttering their library.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityPresetPickerSheet(
    initialPackIndex: Int = 0,
    existingSourceIds: Set<String> = emptySet(),
    existingSources: List<BinarySourceEntity> = emptyList(),
    onLoadFullPack: (rawJson: String, packName: String) -> Unit,
    onAddSelectedSources: (pack: PresetPackV1, selectedSources: List<PresetRemoteSourceDto>) -> Unit,
    onSavePresetOnly: ((rawJson: String, packName: String, sourceUrl: String?) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val packs = remember {
        FlavorPresetCatalog.builtInPresetPacks().mapNotNull { entry ->
            PresetPackCodec.decode(entry.rawJson).getOrNull()?.let { decoded -> Triple(entry.rawJson, entry.sourceUrl, decoded) }
        }
    }
    if (packs.isEmpty()) {
        onDismiss()
        return
    }

    var selectedPackIdx by remember(initialPackIndex) {
        mutableIntStateOf(initialPackIndex.coerceIn(0, packs.lastIndex))
    }
    var searchQuery by remember { mutableStateOf("") }
    val selectedKeys = remember(selectedPackIdx) { mutableStateListOf<String>() }

    val (activeRawJson, activeSourceUrl, activePack) = packs[selectedPackIdx.coerceIn(0, packs.lastIndex)]
    val filteredSources = remember(activePack, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            activePack.remoteSources
        } else {
            activePack.remoteSources.filter { src ->
                src.name.contains(q, ignoreCase = true) ||
                    src.repo.orEmpty().contains(q, ignoreCase = true) ||
                    src.tag.contains(q, ignoreCase = true)
            }
        }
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.community_presets_title), style = MaterialTheme.typography.titleLarge)
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(packs) { idx, (_, _, pack) ->
                    FilterChip(
                        selected = idx == selectedPackIdx,
                        onClick = {
                            selectedPackIdx = idx
                            searchQuery = ""
                        },
                        label = { Text("${pack.packName} (${pack.remoteSources.size})") }
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = activePack.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(
                        onClick = { onLoadFullPack(activeRawJson, activePack.packName) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.community_presets_load_all, activePack.remoteSources.size))
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                label = { Text(stringResource(R.string.community_presets_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredSources, key = { it.id.ifBlank { "${it.name}-${it.repo}" } }) { src ->
                    val key = src.id.ifBlank { "${src.name}-${src.repo}" }
                    val checked = key in selectedKeys
                    Card(
                        onClick = {
                            if (checked) selectedKeys.remove(key) else selectedKeys.add(key)
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (checked) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ),
                        border = if (checked) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) {
                                        if (key !in selectedKeys) selectedKeys.add(key)
                                    } else {
                                        selectedKeys.remove(key)
                                    }
                                }
                            )
                            Spacer(Modifier.width(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = src.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(src.repo ?: src.url.orEmpty())
                                        if (src.tag.isNotBlank()) append(" • ${src.tag}")
                                    },
                                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val alreadyInLibrary = (src.id.isNotBlank() && src.id in existingSourceIds) ||
                                PresetPackCodec.findMatchingSource(src, existingSources) != null
                            if (alreadyInLibrary) {
                                Text(
                                    text = stringResource(R.string.preset_already_added),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (selectedKeys.isEmpty() && onSavePresetOnly != null) {
                Button(
                    onClick = { onSavePresetOnly(activeRawJson, activePack.packName, activeSourceUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(stringResource(R.string.preset_picker_save_only))
                }
            } else {
                Button(
                    enabled = selectedKeys.isNotEmpty(),
                    onClick = {
                        val picked = activePack.remoteSources.filter { src ->
                            val key = src.id.ifBlank { "${src.name}-${src.repo}" }
                            key in selectedKeys
                        }
                        onAddSelectedSources(activePack, picked)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(stringResource(R.string.community_presets_add_selected, selectedKeys.size))
                }
            }
        }
    }
}
