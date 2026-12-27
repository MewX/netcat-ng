# Netcat NG Preset Pack Specification (`.ncng.json`)

A **Preset Pack** (`*.ncng.json`) is a portable, human-readable JSON configuration file for **Netcat NG: TCP & ELF Stream**.

It lets you share or back up:
- **Saved Endpoints** (LAN IP/hostname, TCP port, Wi-Fi LAN binding, half-close & reply-timeout flags)
- **Remote Binary Sources** (GitHub / Forgejo / Gitea Releases repositories or direct HTTPS download URLs, optional pinned tag, and wildcard asset patterns)
- **Chained Flows** (Wait-for-Port → Send Source → Delay → Send Packet sequences)
- **Terminal Macros** (quick UTF-8 / HEX commands with configurable line endings)

> **Zero Binaries Inside:** `.ncng.json` files contain **only plain-text metadata and URLs** — never executable binaries. You can inspect every line in any text editor before importing, and Netcat NG validates the schema strictly before saving.

---

## Quick Start

1. **Pick a ready-to-import pack**: Browse [`presets/`](../presets/README.md) or **`https://nc.mewx.org/presets`** (includes the neutral `embedded-elf-demo.ncng.json` showcase plus synced community packs; public packs omit hardcoded LAN IPs so they bind cleanly to your own active target).
2. **Import into Netcat NG (Play & FOSS editions alike)**:
   - Open **Hosts → Presets → Import** (or tap **Import Preset Pack** from Onboarding / Stream empty state).
   - Tap **Paste from Clipboard** (auto-detects either an `https://…ncng.json` URL or raw JSON), enter an **HTTPS URL** directly (enables 1-tap **Refresh** later), paste JSON manually, or pick a local `.ncng.json` file.
   - Use the **Preview & Cherry-Pick Sheet** to select only the repositories, flows, hosts, or macros you want (or tap **Import All**).
3. **Manage, save & export**:
   - In **Hosts → Presets**, tap **Save Current** to capture your own setup as a reusable local preset, **Pick / Apply** on any saved preset to add remaining items, **↻** to refresh URL-subscribed packs, **Copy JSON / Export** to share, or **Delete** (choosing whether to remove the preset entry only or also clean up its linked library items). *(Device-local SAF file URIs are automatically excluded on export for privacy and portability.)*

---

## Minimal Example

```json
{
  "schemaVersion": 1,
  "packName": "My Lab Setup",
  "description": "Local TCP receiver and open-source ARM firmware releases.",
  "enableModules": ["stream", "listen", "terminal"],
  "endpoints": [
    {
      "id": "lab-receiver",
      "name": "Lab PC Receiver",
      "host": "192.168.1.50",
      "port": 9000,
      "bindToWifiLan": true,
      "halfCloseOnEof": true,
      "readReplyTimeoutMs": 1500,
      "waitForPortTimeoutSec": 0
    }
  ],
  "remoteSources": [
    {
      "id": "rpi-debugprobe",
      "name": "Raspberry Pi Debug Probe",
      "kind": "GITHUB_RELEASE",
      "tag": "ARM ELF",
      "repo": "raspberrypi/debugprobe",
      "assetPattern": "debugprobe.elf",
      "pinnedTag": "debugprobe-v2.2.0"
    }
  ],
  "flows": [
    {
      "id": "wait-and-send",
      "name": "Wait Port -> Send Firmware",
      "description": "Wait up to 30s for port 9000, then stream the binary.",
      "steps": [
        { "type": "WAIT_FOR_PORT", "endpointId": "lab-receiver", "timeoutSec": 30 },
        { "type": "SEND_SOURCE", "endpointId": "lab-receiver", "sourceId": "rpi-debugprobe" }
      ]
    }
  ],
  "macros": [
    {
      "id": "macro-ping",
      "label": "PING",
      "payload": "PING",
      "format": "UTF8",
      "lineEnding": "CRLF"
    }
  ]
}
```

---

## Schema Reference (`schemaVersion: 1`)

### Top-Level Fields

| Field | Type | Required | Description |
| :--- | :--- | :---: | :--- |
| `schemaVersion` | `int` | Yes | Must be `1`. |
| `packName` | `string` | Yes | Display name for the preset pack (non-blank). |
| `description` | `string` | No | Optional summary shown in preset cards. |
| `enableModules` | `string[]` | No | Optional module hints on first import: `"stream"`, `"listen"`, `"terminal"`. |
| `endpoints` | `Endpoint[]` | No | List of saved LAN/TCP target endpoints. |
| `remoteSources` | `RemoteSource[]` | No | List of GitHub/Forgejo release or HTTPS file sources. |
| `flows` | `Flow[]` | No | List of multi-step automation flows. |
| `macros` | `Macro[]` | No | List of reusable Socket Terminal quick commands. |

### `endpoints[]`

| Field | Type | Default | Constraints / Notes |
| :--- | :--- | :--- | :--- |
| `id` | `string` | auto UUID | Stable ID referenced by `flows[].steps[].endpointId`. |
| `name` | `string` | *(required)* | Friendly label shown in target selector. |
| `host` | `string` | *(required)* | IPv4, IPv6, or LAN hostname. |
| `port` | `int` | *(required)* | Must be in `1..65535`. |
| `bindToWifiLan` | `bool` | `true` | Forces socket traffic over Wi-Fi LAN even when cellular data is active. |
| `halfCloseOnEof` | `bool` | `true` | Calls `shutdownOutput()` after streaming so receivers detect EOF while still sending replies. |
| `readReplyTimeoutMs` | `int` | `1500` | Clamped to `0..30000` ms (`0` skips reply read). |
| `waitForPortTimeoutSec` | `int` | `0` | Clamped to `0..300` s (`0` connects immediately). |

### `remoteSources[]`

| Field | Type | Default | Constraints / Notes |
| :--- | :--- | :--- | :--- |
| `id` | `string` | auto UUID | Stable ID referenced by `flows[].steps[].sourceId`. |
| `name` | `string` | *(required)* | Display title in Send list. |
| `kind` | `string` | `"GITHUB_RELEASE"` | `"GITHUB_RELEASE"` or `"HTTPS_URL"`. |
| `tag` | `string` | `""` | Optional badge label (e.g. `"ARM ELF"`, `"BIN"`). |
| `repo` | `string` | `null` | Required for `GITHUB_RELEASE`. Accepts `"owner/repo"`, `"https://github.com/owner/repo"`, or Forgejo/Gitea `"https://host/owner/repo"`. |
| `url` | `string` | `null` | Required for `HTTPS_URL`. Must use `https://` (cleartext `http://` and `file://` are rejected). |
| `assetPattern` | `string` | `"*"` | Wildcard match against release asset filenames (e.g. `"*.elf"`, `"*.bin"`, `"firmware-*.elf"`). |
| `pinnedTag` | `string` | `null` | Optional release tag to pin (e.g. `"v1.8.0"`). If omitted, Netcat NG pins the release tag on first download and never auto-upgrades without confirmation. |

### `flows[]` and `steps[]`

Each step supports one of four `type` values:

| `type` | Relevant Fields | Behavior |
| :--- | :--- | :--- |
| `WAIT_FOR_PORT` | `endpointId`, `timeoutSec` | Polls TCP reachability until open or timeout. |
| `SEND_SOURCE` | `endpointId`, `sourceId` | Streams the specified remote source binary to the endpoint. |
| `DELAY_MS` | `durationMs` (`>= 0`) | Pauses the flow for `durationMs` milliseconds. |
| `SEND_PACKET` | `endpointId`, `payload`, `format` (`UTF8`\|`HEX`), `protocol` (`TCP`\|`UDP`) | Sends a raw control packet. |

### `macros[]`

| Field | Type | Default | Values |
| :--- | :--- | :--- | :--- |
| `id` | `string` | auto UUID | Stable identifier. |
| `label` | `string` | *(required)* | Button chip text in Socket Terminal. |
| `payload` | `string` | *(required)* | Command payload text or hex bytes (`"AA 55 01 00"`). |
| `format` | `string` | `"UTF8"` | `"UTF8"` or `"HEX"`. |
| `lineEnding` | `string` | `"CRLF"` | `"NONE"`, `"LF"`, or `"CRLF"`. |

---

## Security & Integrity Guarantees

- **Strict URL validation**: Only `https://` URLs and validated `owner/repo` / Forgejo repo paths are accepted; `file://`, `content://`, and unencrypted `http://` links are rejected during import.
- **Version pinning & SHA-256 TOFU**: Once a release binary is downloaded to local persistent storage, Netcat NG checks GitHub asset digests without silently overwriting your trusted copy, and aborts if a re-download hash mismatches.
- **Offline resilience**: Even if an upstream repository or release is deleted later, your pinned local binary remains intact, sendable offline, and exportable as a local backup.
