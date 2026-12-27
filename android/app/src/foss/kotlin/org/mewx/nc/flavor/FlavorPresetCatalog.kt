package org.mewx.nc.flavor

/**
 * GitHub Releases (FOSS) distribution catalog.
 * Source-isolated from the `play` flavor: never compiled into Play Store artifacts.
 */
object FlavorPresetCatalog {
    val isCommunityEdition: Boolean = true

    fun builtInPresetPackJsonList(): List<String> = emptyList()
}
