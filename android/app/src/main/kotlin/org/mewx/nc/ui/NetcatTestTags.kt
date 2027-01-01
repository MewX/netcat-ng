package org.mewx.nc.ui

/**
 * Stable, semantic `Modifier.testTag(...)` constants for key interactive UI surfaces and actions.
 * Prefer these tags (and `context.getString(R.string.*)`) in Compose tests so wording or i18n
 * copy refinements never break behavioral regression suites.
 */
object NetcatTestTags {
    const val HOME_BRAND_LOGO = "home_brand_logo"

    // Stream screen
    const val STREAM_TARGET_BAR = "stream_target_bar"
    const val STREAM_ADD_FAB = "stream_add_fab"
    const val TRANSFER_HERO_CARD = "transfer_hero_card"
    const val TRANSFER_HERO_CANCEL = "transfer_hero_cancel"
    const val TRANSFER_HERO_DISMISS = "transfer_hero_dismiss"
    const val TRANSFER_HERO_STATUS_SEAL = "transfer_hero_status_seal"
    const val TRANSFER_HERO_FILE_STATUS_SEAL = "transfer_hero_file_status_seal"
    const val TRANSFER_HERO_FLOW_STEPS_RAIL = "transfer_hero_flow_steps_rail"
    fun streamFlowRunBtn(flowId: String): String = "stream_flow_run_btn_$flowId"
    fun streamSourceSendBtn(sourceId: String): String = "stream_send_btn_$sourceId"
    fun streamSourceDownloadBtn(sourceId: String): String = "stream_download_btn_$sourceId"
    fun streamSourceMenuBtn(sourceId: String): String = "stream_menu_btn_$sourceId"

    // GitHub / Forgejo release picker
    const val PICKER_REPO_INPUT = "picker_repo_input"
    const val PICKER_FETCH_BTN = "picker_fetch_btn"
    const val PICKER_PIN_CTA = "picker_pin_cta"
    fun pickerTagChip(tagName: String): String = "picker_tag_$tagName"
    fun pickerAssetRow(assetName: String): String = "picker_asset_$assetName"

    // Listen screen
    const val LISTEN_PORT_INPUT = "listen_port_input"
    const val LISTEN_START_STOP_BTN = "listen_start_stop_btn"
    const val LISTEN_QR_BTN = "listen_qr_btn"
    const val LISTEN_COPY_CMD_BTN = "listen_copy_cmd_btn"

    // Terminal screen
    const val TERMINAL_HOST_INPUT = "terminal_host_input"
    const val TERMINAL_PORT_INPUT = "terminal_port_input"
    const val TERMINAL_CONNECT_BTN = "terminal_connect_btn"
    const val TERMINAL_INPUT_FIELD = "terminal_input_field"
    const val TERMINAL_SEND_BTN = "terminal_send_btn"
    const val TERMINAL_ADD_MACRO_BTN = "terminal_add_macro_btn"

    // Hosts & LAN Discovery
    const val HOSTS_ADD_ENDPOINT_BTN = "hosts_add_endpoint_btn"
    const val LAN_SCAN_BTN = "lan_scan_btn"

    // Settings
    const val SETTINGS_RATE_PLAY_BTN = "settings_rate_play_btn"

    // Incoming share bottom sheet
    const val SHARE_SHEET_ENDPOINTS_ROW = "share_sheet_endpoints_row"
    const val SHARE_SHEET_SAVE_BTN = "share_sheet_save_btn"
    const val SHARE_SHEET_STREAM_BTN = "share_sheet_stream_btn"
    fun shareEndpointChip(endpointId: String): String = "share_endpoint_$endpointId"
}
