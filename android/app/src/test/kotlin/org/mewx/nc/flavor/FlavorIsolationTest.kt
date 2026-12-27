package org.mewx.nc.flavor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.BuildConfig

class FlavorIsolationTest {
    @Test
    fun flavorCatalogMatchesBuildConfig() {
        if (BuildConfig.IS_FOSS_FLAVOR) {
            assertTrue(FlavorPresetCatalog.isCommunityEdition)
        } else {
            assertFalse(FlavorPresetCatalog.isCommunityEdition)
            assertTrue(FlavorPresetCatalog.builtInPresetPackJsonList().isEmpty())
        }
    }
}
