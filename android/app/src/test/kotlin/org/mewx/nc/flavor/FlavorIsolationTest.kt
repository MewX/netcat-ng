package org.mewx.nc.flavor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.BuildConfig
import org.mewx.nc.data.preset.PresetPackCodec

class FlavorIsolationTest {
    @Test
    fun flavorCatalogMatchesBuildConfigAndAllBuiltInPacksValidate() {
        val builtIn = FlavorPresetCatalog.builtInPresetPackJsonList()
        if (BuildConfig.IS_FOSS_FLAVOR) {
            assertTrue(FlavorPresetCatalog.isCommunityEdition)
            assertTrue("FOSS flavor should ship built-in community preset packs", builtIn.isNotEmpty())
            for (raw in builtIn) {
                val decoded = PresetPackCodec.decode(raw)
                assertTrue("Built-in FOSS preset failed schema validation: ${decoded.exceptionOrNull()}", decoded.isSuccess)
            }
        } else {
            assertFalse(FlavorPresetCatalog.isCommunityEdition)
            assertTrue("Play flavor must ship strictly empty default catalog", builtIn.isEmpty())
        }
    }
}
