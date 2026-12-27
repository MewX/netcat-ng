package org.mewx.nc.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.mewx.nc.R
import org.mewx.nc.ui.theme.MonoTelemetryStyle

const val PRESET_PACK_DOCS_URL =
    "https://github.com/MewX/netcat-ng/blob/main/docs/PRESET_PACKS.md"

const val PRESET_PACK_EXAMPLE_URL =
    "https://github.com/MewX/netcat-ng/blob/main/presets/embedded-elf-demo.ncng.json"

private val PRESET_SNIPPET_PREVIEW = """
{
  "schemaVersion": 1,
  "packName": "My Lab Setup",
  "endpoints": [
    { "name": "Receiver", "host": "192.168.1.50", "port": 9000 }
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
fun PresetPackHelpButton(modifier: Modifier = Modifier) {
    var showDialog by remember { mutableStateOf(false) }

    TooltipIconButton(
        tooltip = stringResource(R.string.preset_help_tooltip),
        icon = Icons.AutoMirrored.Rounded.HelpOutline,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        PresetPackHelpDialog(onDismiss = { showDialog = false })
    }
}

/**
 * Lightweight in-app guide explaining `.ncng.json` Preset Packs offline, with direct links
 * to the open specification and neutral example pack on GitHub.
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

                Button(
                    onClick = { openExternal(PRESET_PACK_DOCS_URL) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.preset_help_open_docs))
                }

                OutlinedButton(
                    onClick = { openExternal(PRESET_PACK_EXAMPLE_URL) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.preset_help_open_example))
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
