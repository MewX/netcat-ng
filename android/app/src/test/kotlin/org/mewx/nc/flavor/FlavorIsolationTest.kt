package org.mewx.nc.flavor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.BuildConfig
import org.mewx.nc.data.preset.PresetPackCodec

class FlavorIsolationTest {
    @Test
    fun flavorCatalogMatchesBuildConfigAndAllBuiltInPacksValidate() {
        val builtIn = FlavorPresetCatalog.builtInPresetPackJsonList()
        val entries = FlavorPresetCatalog.builtInPresetPacks()
        assertEquals(builtIn.size, entries.size)
        if (BuildConfig.IS_FOSS_FLAVOR) {
            assertTrue(FlavorPresetCatalog.isCommunityEdition)
            assertFalse("FOSS flavor must never advertise Play Store review distribution", FlavorReviewPlatform.isPlayDistribution)
            assertTrue("FOSS flavor should ship 3 built-in community preset packs", builtIn.size >= 3)
            assertTrue(
                "Built-in FOSS packs should carry canonical HTTPS nc.mewx.org subscription URLs",
                entries.all { it.sourceUrl?.startsWith("https://nc.mewx.org/presets/") == true }
            )
            var totalSources = 0
            for (raw in builtIn) {
                val decoded = PresetPackCodec.decode(raw)
                assertTrue("Built-in FOSS preset failed schema validation: ${decoded.exceptionOrNull()}", decoded.isSuccess)
                val mapped = PresetPackCodec.toEntities(decoded.getOrThrow())
                assertTrue(
                    "Built-in community preset packs should not hardcode placeholder hosts: ${decoded.getOrThrow().packName}",
                    mapped.endpoints.isEmpty()
                )
                totalSources += mapped.remoteSources.size
            }
            assertTrue("Expected full phantomptr PS5+PS4 ELF catalog (>= 35 sources), got $totalSources", totalSources >= 35)

            val ps5Core = PresetPackCodec.decode(builtIn.first()).getOrThrow()
            val allSources = builtIn.flatMap { PresetPackCodec.decode(it).getOrThrow().remoteSources }
            assertTrue(
                "ps5upload/ps4upload helper ELFs should be excluded because they are tightly coupled to their companion clients",
                allSources.none {
                    it.id == "ps5-ps5upload" ||
                        it.id == "ps4-ps4upload" ||
                        it.repo.equals("phantomptr/ps5upload", ignoreCase = true) ||
                        it.repo.equals("phantomptr/ps4upload", ignoreCase = true)
                }
            )
            assertEquals("ps5-kstuff-ng", ps5Core.remoteSources[0].id)
            assertEquals("*kstuff*.elf", ps5Core.remoteSources[0].assetPattern)
            assertEquals("ps5-shadowmountplus", ps5Core.remoteSources[1].id)
            assertTrue(
                "kstuff-ng should be a single unified entry (multi-ELF releases prompt interactively)",
                ps5Core.remoteSources.none { it.id == "ps5-kstuff-ng-14xx" }
            )
            assertEquals(
                "ftpsrv-ps5.elf",
                ps5Core.remoteSources.firstOrNull { it.id == "ps5-ftpsrv" }?.assetPattern
            )

            val starterFlow = ps5Core.flows.firstOrNull { it.id == "foss-ps5-boot-flow" }
            assertTrue("Expected starter Quick Flow in PS5 Core pack", starterFlow != null)
            assertTrue("Starter flow steps should bind to active target (null endpointId)", starterFlow!!.steps.all { it.endpointId == null })
            assertEquals("WAIT_FOR_PORT", starterFlow.steps[0].type)
            assertEquals("ps5-kstuff-ng", starterFlow.steps[1].sourceId)
            assertEquals("DELAY_MS", starterFlow.steps[2].type)
            assertEquals(3000L, starterFlow.steps[2].durationMs)
            assertEquals("ps5-shadowmountplus", starterFlow.steps[3].sourceId)
        } else {
            assertFalse(FlavorPresetCatalog.isCommunityEdition)
            assertTrue("Play flavor must expose Play Store review distribution", FlavorReviewPlatform.isPlayDistribution)
            assertTrue("Play flavor must ship strictly empty default catalog", builtIn.isEmpty())
        }
    }
}
