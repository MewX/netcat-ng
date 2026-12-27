package org.mewx.nc.flavor

/**
 * Play Store distribution catalog.
 * Strictly neutral and empty out of the box: zero third-party console strings or links.
 */
object FlavorPresetCatalog {
    val isCommunityEdition: Boolean = false

    fun builtInPresetPackJsonList(): List<String> = emptyList()
}
