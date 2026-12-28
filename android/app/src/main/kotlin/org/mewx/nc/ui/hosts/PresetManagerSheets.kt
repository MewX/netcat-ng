package org.mewx.nc.ui.hosts

import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.mewx.nc.R
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.EndpointEntity
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.SavedPresetPackEntity
import org.mewx.nc.data.db.TerminalMacroEntity
import org.mewx.nc.data.preset.PresetPackCodec
import org.mewx.nc.data.preset.PresetPackV1
import org.mewx.nc.engine.RemoteSourceFetcher
import org.mewx.nc.engine.TextDocumentResult
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors
import org.mewx.nc.ui.theme.MonoTelemetryStyle

/**
 * Validated preset pack awaiting user selection in [PresetPackCherryPickSheet].
 */
data class PendingPresetImport(
    val pack: PresetPackV1,
    val rawJson: String,
    val sourceUrl: String? = null,
    val existingPackId: String? = null,
    val etag: String? = null
)

/**
 * Unified entry dialog for importing a `.ncng.json` Preset Pack via:
 * 1. One-tap smart Clipboard Paste (auto-detects either an `https://` preset URL or raw JSON),
 * 2. Manual HTTPS URL entry,
 * 3. Manual JSON paste/edit, or
 * 4. System file picker (`.ncng.json`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportPresetDialog(
    fetcher: RemoteSourceFetcher,
    onPickFile: () -> Unit,
    onPresetLoaded: (PendingPresetImport) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableIntStateOf(0) } // 0 = HTTPS URL, 1 = Paste JSON
    var urlInput by remember { mutableStateOf("") }
    var jsonInput by remember { mutableStateOf("") }
    var isFetching by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun fetchUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            errorMessage = context.getString(R.string.preset_import_url_label)
            return
        }
        errorMessage = null
        isFetching = true
        scope.launch {
            val canonicalUrl = PresetPackCodec.normalizePresetUrl(trimmed)
            runCatching {
                when (val fetched = fetcher.fetchTextDocumentConditional(canonicalUrl)) {
                    is TextDocumentResult.Content -> {
                        val decoded = PresetPackCodec.decode(fetched.text).getOrThrow()
                        PendingPresetImport(
                            pack = decoded,
                            rawJson = fetched.text,
                            sourceUrl = canonicalUrl,
                            etag = fetched.etag
                        )
                    }
                    is TextDocumentResult.NotModified -> {
                        val doc = fetcher.fetchTextDocument(canonicalUrl)
                        val decoded = PresetPackCodec.decode(doc).getOrThrow()
                        PendingPresetImport(pack = decoded, rawJson = doc, sourceUrl = canonicalUrl, etag = fetched.etag)
                    }
                }
            }.fold(
                onSuccess = { loaded ->
                    isFetching = false
                    onPresetLoaded(loaded)
                },
                onFailure = { err ->
                    isFetching = false
                    errorMessage = err.message ?: err.javaClass.simpleName
                }
            )
        }
    }

    fun parseJson(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) {
            errorMessage = context.getString(R.string.toast_preset_empty)
            return
        }
        errorMessage = null
        PresetPackCodec.decode(trimmed).fold(
            onSuccess = { decoded ->
                onPresetLoaded(PendingPresetImport(pack = decoded, rawJson = trimmed))
            },
            onFailure = { err ->
                errorMessage = err.message ?: err.javaClass.simpleName
            }
        )
    }

    fun pasteSmartFromClipboard() {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
            ?.trim()
            .orEmpty()
        if (clipText.isBlank()) {
            errorMessage = context.getString(R.string.preset_import_clipboard_empty)
            return
        }
        val lower = clipText.lowercase()
        if (lower.startsWith("https://") || lower.startsWith("http://127.0.0.1") || lower.startsWith("http://localhost")) {
            mode = 0
            urlInput = clipText
            fetchUrl(clipText)
        } else {
            mode = 1
            jsonInput = clipText
            parseJson(clipText)
        }
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = { if (!isFetching) onDismiss() },
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.preset_import_dialog_title),
                style = MaterialTheme.typography.titleLarge
            )

            FilledTonalButton(
                onClick = { pasteSmartFromClipboard() },
                enabled = !isFetching,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.preset_import_paste_clipboard),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == 0,
                    onClick = {
                        mode = 0
                        errorMessage = null
                    },
                    enabled = !isFetching,
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    label = { Text(stringResource(R.string.preset_import_tab_url), maxLines = 1) }
                )
                SegmentedButton(
                    selected = mode == 1,
                    onClick = {
                        mode = 1
                        errorMessage = null
                    },
                    enabled = !isFetching,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    label = { Text(stringResource(R.string.preset_import_tab_json), maxLines = 1) }
                )
            }

            if (mode == 0) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        errorMessage = null
                    },
                    enabled = !isFetching,
                    label = { Text(stringResource(R.string.preset_import_url_label)) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.preset_import_url_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = {
                        jsonInput = it
                        errorMessage = null
                    },
                    enabled = !isFetching,
                    label = { Text(stringResource(R.string.preset_import_json_label)) },
                    minLines = 4,
                    maxLines = 8,
                    textStyle = MonoTelemetryStyle.merge(MaterialTheme.typography.bodySmall),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onPickFile()
                },
                enabled = !isFetching,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.preset_import_pick_file))
            }

            if (isFetching) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.preset_import_fetching),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isFetching,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = { if (mode == 0) fetchUrl(urlInput) else parseJson(jsonInput) },
                    enabled = !isFetching && (if (mode == 0) urlInput.isNotBlank() else jsonInput.isNotBlank()),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(stringResource(R.string.preset_import_preview))
                }
            }
        }
    }
}

/**
 * Unified preview & cherry-picker sheet for ANY `.ncng.json` Preset Pack (Play and FOSS alike).
 * Lets users inspect endpoints, remote sources, flows, and terminal macros and import either a
 * chosen subset or the complete pack in 1 tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetPackCherryPickSheet(
    pending: PendingPresetImport,
    existingEndpointIds: Set<String> = emptySet(),
    existingSourceIds: Set<String> = emptySet(),
    existingFlowIds: Set<String> = emptySet(),
    existingMacroIds: Set<String> = emptySet(),
    existingEndpoints: List<EndpointEntity> = emptyList(),
    existingSources: List<BinarySourceEntity> = emptyList(),
    existingFlows: List<FlowWithSteps> = emptyList(),
    existingMacros: List<TerminalMacroEntity> = emptyList(),
    hasAnyEndpoints: Boolean,
    onImportSelected: (
        selectedEndpointIndices: Set<Int>,
        selectedSourceIndices: Set<Int>,
        selectedFlowIndices: Set<Int>,
        selectedMacroIndices: Set<Int>
    ) -> Unit,
    onImportAll: () -> Unit,
    onSavePresetOnly: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val pack = pending.pack
    val extended = LocalNetcatExtendedColors.current

    fun isEndpointInLibrary(ep: org.mewx.nc.data.preset.PresetEndpointDto): Boolean =
        (ep.id.isNotBlank() && ep.id in existingEndpointIds) ||
            PresetPackCodec.findMatchingEndpoint(ep, existingEndpoints) != null

    fun isSourceInLibrary(src: org.mewx.nc.data.preset.PresetRemoteSourceDto): Boolean =
        (src.id.isNotBlank() && src.id in existingSourceIds) ||
            PresetPackCodec.findMatchingSource(src, existingSources) != null

    fun isFlowInLibrary(fl: org.mewx.nc.data.preset.PresetFlowDto): Boolean =
        (fl.id.isNotBlank() && fl.id in existingFlowIds) ||
            PresetPackCodec.findMatchingFlow(fl, existingFlows) != null

    fun isMacroInLibrary(m: org.mewx.nc.data.preset.PresetMacroDto): Boolean =
        (m.id.isNotBlank() && m.id in existingMacroIds) ||
            PresetPackCodec.findMatchingMacro(m, existingMacros) != null

    var searchQuery by remember(pending) { mutableStateOf("") }

    val selectedEndpoints = remember(pending) {
        mutableStateListOf<Int>().apply {
            pack.endpoints.forEachIndexed { idx, ep ->
                val alreadyExists = isEndpointInLibrary(ep)
                if (!alreadyExists && (!hasAnyEndpoints || pack.endpoints.size <= 2)) {
                    add(idx)
                }
            }
        }
    }
    val selectedSources = remember(pending) {
        mutableStateListOf<Int>().apply {
            // Auto-select small packs (<= 4 sources); keep large packs clear so users can cherry-pick cleanly
            if (pack.remoteSources.size <= 4) {
                pack.remoteSources.forEachIndexed { idx, src ->
                    if (!isSourceInLibrary(src)) {
                        add(idx)
                    }
                }
            }
        }
    }
    val selectedFlows = remember(pending) { mutableStateListOf<Int>() }
    val selectedMacros = remember(pending) {
        mutableStateListOf<Int>().apply {
            pack.macros.forEachIndexed { idx, m ->
                if (!isMacroInLibrary(m)) add(idx)
            }
        }
    }

    // Auto-select flows whose required SEND_SOURCE IDs become satisfied as user checks sources
    val availableSourceIds = remember(selectedSources.toList(), existingSourceIds, existingSources, pack) {
        val presentPackSourceIds = pack.remoteSources.mapNotNull { src ->
            if (src.id.isNotBlank() && isSourceInLibrary(src)) src.id else null
        }
        existingSourceIds + presentPackSourceIds + selectedSources.mapNotNull { idx ->
            pack.remoteSources.getOrNull(idx)?.id?.takeIf { it.isNotBlank() }
        }
    }
    val userTouchedFlows = remember(pending) { mutableStateListOf<Int>() }
    LaunchedEffect(availableSourceIds) {
        pack.flows.forEachIndexed { idx, fl ->
            if (idx in userTouchedFlows) return@forEachIndexed
            val reqIds = fl.steps
                .filter { it.type.equals("SEND_SOURCE", ignoreCase = true) }
                .mapNotNull { it.sourceId?.takeIf { id -> id.isNotBlank() } }
            val ready = reqIds.isEmpty() || reqIds.all { it in availableSourceIds }
            val alreadyInLib = isFlowInLibrary(fl)
            if (ready && !alreadyInLib) {
                if (idx !in selectedFlows) selectedFlows.add(idx)
            } else {
                selectedFlows.remove(idx)
            }
        }
    }

    val filteredSources = remember(pack.remoteSources, searchQuery) {
        val q = searchQuery.trim()
        pack.remoteSources.mapIndexedNotNull { idx, src ->
            val match = q.isEmpty() ||
                src.name.contains(q, ignoreCase = true) ||
                src.repo.orEmpty().contains(q, ignoreCase = true) ||
                src.url.orEmpty().contains(q, ignoreCase = true) ||
                src.tag.contains(q, ignoreCase = true)
            if (match) idx to src else null
        }
    }

    val totalSelected = selectedEndpoints.size + selectedSources.size + selectedFlows.size + selectedMacros.size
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
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = pack.packName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!pending.sourceUrl.isNullOrBlank()) {
                Text(
                    text = pending.sourceUrl,
                    style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (pack.description.isNotBlank()) {
                Text(
                    text = pack.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = stringResource(
                    R.string.preset_picker_summary,
                    pack.endpoints.size,
                    pack.remoteSources.size,
                    pack.flows.size,
                    pack.macros.size
                ),
                style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelMedium),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (pack.remoteSources.size > 4) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text(stringResource(R.string.community_presets_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (pack.endpoints.isNotEmpty()) {
                    item(key = "hdr-endpoints") {
                        Text(
                            text = stringResource(R.string.preset_picker_section_hosts, pack.endpoints.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    itemsIndexed(pack.endpoints, key = { idx, ep -> "ep-$idx-${ep.id}" }) { idx, ep ->
                        val checked = idx in selectedEndpoints
                        val alreadyAdded = isEndpointInLibrary(ep)
                        PresetPickRowCard(
                            checked = checked,
                            title = ep.name,
                            subtitle = "${ep.host}:${ep.port}",
                            alreadyAdded = alreadyAdded,
                            onlineColor = extended.online,
                            onToggle = {
                                if (checked) selectedEndpoints.remove(idx) else selectedEndpoints.add(idx)
                            }
                        )
                    }
                }

                if (pack.remoteSources.isNotEmpty()) {
                    item(key = "hdr-sources") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.preset_picker_section_sources, pack.remoteSources.size),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        selectedSources.clear()
                                        filteredSources.forEach { (idx, _) -> selectedSources.add(idx) }
                                    }
                                ) {
                                    Text(stringResource(R.string.preset_picker_select_all))
                                }
                                TextButton(onClick = { selectedSources.clear() }) {
                                    Text(stringResource(R.string.preset_picker_clear))
                                }
                            }
                        }
                    }
                    itemsIndexed(filteredSources, key = { _, (idx, src) -> "src-$idx-${src.id}-${src.name}" }) { _, (idx, src) ->
                        val checked = idx in selectedSources
                        val alreadyAdded = isSourceInLibrary(src)
                        val subtitle = buildString {
                            append(src.repo ?: src.url.orEmpty())
                            if (src.assetPattern.isNotBlank() && src.assetPattern != "*") {
                                append(" • ")
                                append(src.assetPattern)
                            }
                        }
                        PresetPickRowCard(
                            checked = checked,
                            title = src.name,
                            subtitle = subtitle,
                            alreadyAdded = alreadyAdded,
                            onlineColor = extended.online,
                            onToggle = {
                                if (checked) selectedSources.remove(idx) else selectedSources.add(idx)
                            }
                        )
                    }
                }

                if (pack.flows.isNotEmpty()) {
                    item(key = "hdr-flows") {
                        Text(
                            text = stringResource(R.string.preset_picker_section_flows, pack.flows.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    itemsIndexed(pack.flows, key = { idx, fl -> "fl-$idx-${fl.id}" }) { idx, fl ->
                        val checked = idx in selectedFlows
                        val alreadyAdded = isFlowInLibrary(fl)
                        PresetPickRowCard(
                            checked = checked,
                            title = fl.name,
                            subtitle = fl.description.ifBlank { "${fl.steps.size} steps" },
                            alreadyAdded = alreadyAdded,
                            onlineColor = extended.online,
                            onToggle = {
                                if (idx !in userTouchedFlows) userTouchedFlows.add(idx)
                                if (checked) selectedFlows.remove(idx) else selectedFlows.add(idx)
                            }
                        )
                    }
                }

                if (pack.macros.isNotEmpty()) {
                    item(key = "hdr-macros") {
                        Text(
                            text = stringResource(R.string.preset_picker_section_macros, pack.macros.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    itemsIndexed(pack.macros, key = { idx, m -> "mc-$idx-${m.id}" }) { idx, m ->
                        val checked = idx in selectedMacros
                        val alreadyAdded = isMacroInLibrary(m)
                        PresetPickRowCard(
                            checked = checked,
                            title = m.label,
                            subtitle = "${m.format} • ${m.payload}",
                            alreadyAdded = alreadyAdded,
                            onlineColor = extended.online,
                            onToggle = {
                                if (checked) selectedMacros.remove(idx) else selectedMacros.add(idx)
                            }
                        )
                    }
                }
            }

            val canSavePresetOnly = pending.existingPackId == null && onSavePresetOnly != null
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (totalSelected == 0 && canSavePresetOnly) {
                    Button(
                        onClick = { onSavePresetOnly.invoke() },
                        modifier = Modifier.weight(1.35f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.preset_picker_save_only),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            onImportSelected(
                                selectedEndpoints.toSet(),
                                selectedSources.toSet(),
                                selectedFlows.toSet(),
                                selectedMacros.toSet()
                            )
                        },
                        enabled = totalSelected > 0,
                        modifier = Modifier.weight(1.35f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.preset_picker_import_selected, totalSelected),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = onImportAll,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.preset_picker_import_all),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (canSavePresetOnly && totalSelected > 0) {
                TextButton(
                    onClick = { onSavePresetOnly.invoke() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.preset_picker_save_only_skip_items),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetPickRowCard(
    checked: Boolean,
    title: String,
    subtitle: String,
    alreadyAdded: Boolean,
    onlineColor: androidx.compose.ui.graphics.Color,
    onToggle: () -> Unit
) {
    Card(
        onClick = onToggle,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        border = if (checked) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (alreadyAdded) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = onlineColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = stringResource(R.string.preset_already_added),
                                style = MaterialTheme.typography.labelSmall,
                                color = onlineColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Bottom sheet for saving the user's current hosts, portable remote sources, flows, and terminal
 * macros as a reusable local Preset Pack.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavePresetDialog(
    endpointsCount: Int,
    portableSourcesCount: Int,
    flowsCount: Int,
    macrosCount: Int,
    onSave: (name: String, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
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
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.preset_save_dialog_title),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = stringResource(
                    R.string.preset_save_summary,
                    endpointsCount,
                    portableSourcesCount,
                    flowsCount,
                    macrosCount
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.preset_save_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.preset_save_desc_label)) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = { onSave(name.trim(), description.trim()) },
                    enabled = name.trim().isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

/**
 * Confirmation dialog for deleting a saved preset pack, allowing users to either remove the preset
 * metadata entry alone or also clean up all linked library items imported from that pack.
 */
@Composable
fun DeletePresetDialog(
    pack: SavedPresetPackEntity,
    linkedItemsInLibraryCount: Int,
    onDeleteEntryOnly: () -> Unit,
    onDeleteWithItems: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.preset_delete_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.preset_delete_dialog_body, pack.name, linkedItemsInLibraryCount),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (linkedItemsInLibraryCount > 0) {
                    OutlinedButton(
                        onClick = onDeleteEntryOnly,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.preset_delete_entry_only))
                    }
                    Button(
                        onClick = onDeleteWithItems,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(stringResource(R.string.preset_delete_with_items, linkedItemsInLibraryCount))
                    }
                }
            }
        },
        confirmButton = {
            if (linkedItemsInLibraryCount <= 0) {
                Button(
                    onClick = onDeleteEntryOnly,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
