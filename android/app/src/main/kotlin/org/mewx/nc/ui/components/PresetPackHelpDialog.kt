package org.mewx.nc.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.mewx.nc.R
import org.mewx.nc.ui.theme.MonoTelemetryStyle

const val PRESET_PACK_DOCS_URL =
    "https://nc.mewx.org/presets"

const val PRESET_PACK_EXAMPLE_URL =
    "https://github.com/MewX/netcat-ng/blob/main/presets/embedded-elf-demo.ncng.json"

private val PRESET_SNIPPET_PREVIEW = """
{
  "schemaVersion": 1,
  "packName": "My Lab Setup",
  "endpoints": [
    { "name": "Receiver", "host": "192.168.1.50", "port": 9021 }
  ],
  "remoteSources": [
    {
      "name": "Debug Probe",
      "kind": "GITHUB_RELEASE",
      "repo": "raspberrypi/debugprobe",
      "assetPattern": "*.elf"
    }
  ]
}
""".trimIndent()

/**
 * Reusable `?` help icon with long-press tooltip that opens [PresetPackHelpDialog].
 */
@Composable
fun PresetPackHelpButton(
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier
) {
    var showDialog by remember { mutableStateOf(false) }

    TooltipIconButton(
        tooltip = stringResource(R.string.preset_help_tooltip),
        icon = Icons.AutoMirrored.Rounded.HelpOutline,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
        iconModifier = iconModifier,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        PresetPackHelpDialog(onDismiss = { showDialog = false })
    }
}

/**
 * Lightweight in-app guide explaining `.ncng.json` Preset Packs offline, with direct links
 * to the official guide (`nc.mewx.org/presets`) and neutral example pack on GitHub.
 */
@Composable
fun PresetPackHelpDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current

    fun openExternal(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(
                context,
                context.getString(R.string.preset_help_open_failed, url),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.preset_help_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.preset_help_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = PRESET_SNIPPET_PREVIEW,
                        style = MonoTelemetryStyle.merge(MaterialTheme.typography.labelSmall),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { openExternal(PRESET_PACK_DOCS_URL) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(18.dp)
                                    .testTag("preset_help_docs_icon")
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.preset_help_open_docs),
                                textAlign = TextAlign.Start,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("preset_help_docs_external")
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { openExternal(PRESET_PACK_EXAMPLE_URL) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(18.dp)
                                    .testTag("preset_help_example_icon")
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.preset_help_open_example),
                                textAlign = TextAlign.Start,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("preset_help_example_external")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}
