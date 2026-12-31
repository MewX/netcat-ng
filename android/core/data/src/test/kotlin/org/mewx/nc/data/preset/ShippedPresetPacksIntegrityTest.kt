package org.mewx.nc.data.preset

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mewx.nc.data.DataTestBuilders
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.engine.DefaultRemoteSourceFetcher
import java.io.File

/**
 * Validates EVERY shipped preset pack JSON on disk (in the `presets/` directory) against [PresetPackCodec],
 * checking schema validity, round-trip fidelity, unique IDs, valid GitHub/Forgejo repo specs,
 * flow step referential integrity, and zero PS4/PS5 cross-repo matching contamination.
 */
class ShippedPresetPacksIntegrityTest {

    private fun presetsDir(): File {
        // Test CWD is android/core/data -> repo root is ../../..
        val dir = File("../../../presets").canonicalFile
        assertTrue("Expected presets directory at ${dir.path}", dir.isDirectory)
        return dir
    }

    @Test
    fun allShippedPresetPacksOnDiskDecodeRoundTripAndHaveReferentialIntegrity() {
        val packFiles = presetsDir()
            .listFiles { f -> f.isFile && f.name.endsWith(".ncng.json") }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue("Expected at least 4 shipped preset packs, found ${packFiles.map { it.name }}", packFiles.size >= 4)

        val globalSourceIds = mutableSetOf<String>()
        val globalFlowIds = mutableSetOf<String>()

        for (file in packFiles) {
            val raw = file.readText(Charsets.UTF_8)
            val pack = PresetPackCodec.decode(raw).getOrElse { err ->
                throw AssertionError("Failed to decode shipped preset ${file.name}: ${err.message}", err)
            }
            // Encode -> decode round-trip must succeed cleanly
            val roundTripped = PresetPackCodec.decode(PresetPackCodec.encode(pack)).getOrThrow()
            assertEquals("Round-trip packName mismatch in ${file.name}", pack.packName, roundTripped.packName)

            val mapped = PresetPackCodec.toEntities(pack)
            val packSourceIds = pack.remoteSources.map { it.id }.toSet()
            assertEquals("Duplicate remoteSource IDs within ${file.name}", pack.remoteSources.size, packSourceIds.size)

            for (src in pack.remoteSources) {
                assertTrue("Source ID must be non-blank in ${file.name}", src.id.isNotBlank())
                assertTrue("Duplicate source ID '${src.id}' across shipped packs", globalSourceIds.add(src.id))
                if (src.kind.equals(BinarySourceKind.GITHUB_RELEASE.name, ignoreCase = true)) {
                    val repo = src.repo
                    assertNotNull("Missing repo on ${src.id} in ${file.name}", repo)
                    DefaultRemoteSourceFetcher.parseRepoSpec(repo!!)
                }
            }

            // Every SEND_SOURCE step in every flow must reference a source declared in its pack
            for ((flow, steps) in mapped.flowsWithSteps) {
                assertTrue("Duplicate flow ID '${flow.id}' across shipped packs", globalFlowIds.add(flow.id))
                for (step in steps) {
                    if (step.stepTypeEnum() == FlowStepType.SEND_SOURCE) {
                        assertTrue(
                            "Flow '${flow.id}' in ${file.name} references unknown sourceId '${step.sourceId}'",
                            step.sourceId in packSourceIds
                        )
                    }
                }
            }
        }
    }

    @Test
    fun ps4AndPs5SharedRepositoriesNeverCrossMatchEachOther() {
        val ps4Pack = PresetPackCodec.decode(File(presetsDir(), "ps4-community.ncng.json").readText()).getOrThrow()
        val ps5Core = PresetPackCodec.decode(File(presetsDir(), "ps5-core.ncng.json").readText()).getOrThrow()
        val ps5Ext = PresetPackCodec.decode(File(presetsDir(), "ps5-extended.ncng.json").readText()).getOrThrow()
        val allPs5Dtos = ps5Core.remoteSources + ps5Ext.remoteSources

        // Map all PS4 sources into live entities (both freshly imported AND cleared-cache manual additions)
        val ps4Live = PresetPackCodec.toEntities(ps4Pack).remoteSources
        val ps4MatchAgainstPs5Core = PresetPackCodec.resolvePackLibraryMatch(
            pack = ps5Core,
            endpoints = emptyList(),
            sources = ps4Live,
            flows = emptyList(),
            macros = emptyList()
        )
        assertEquals(
            "PS4 sources must NEVER match PS5 Core pack entries (matched=${ps4MatchAgainstPs5Core.matchedSourceIds})",
            0,
            ps4MatchAgainstPs5Core.matchedSourceCount
        )

        val ps4MatchAgainstPs5Ext = PresetPackCodec.resolvePackLibraryMatch(
            pack = ps5Ext,
            endpoints = emptyList(),
            sources = ps4Live,
            flows = emptyList(),
            macros = emptyList()
        )
        assertEquals(
            "PS4 sources must NEVER match PS5 Extended pack entries (matched=${ps4MatchAgainstPs5Ext.matchedSourceIds})",
            0,
            ps4MatchAgainstPs5Ext.matchedSourceCount
        )

        // Specific cleared-cache manual regression: manual "PS4Drive" pointing at "phantomptr/ps5drive"
        // with assetPattern="*" MUST match ps4-ps4drive and MUST NOT match ps5-ps5drive!
        val manualClearedPs4Drive = DataTestBuilders.githubSource(
            id = "remote-manual-uuid",
            name = "PS4Drive",
            repo = "phantomptr/ps5drive",
            assetPattern = "*",
            tag = "PS4 ELF",
            resolvedFileName = ""
        )
        val ps5DriveDto = allPs5Dtos.first { it.id == "ps5-ps5drive" }
        val ps4DriveDto = ps4Pack.remoteSources.first { it.id == "ps4-ps4drive" }
        assertNull(
            "Manual cleared-cache PS4Drive must NOT falsely match ps5-ps5drive via repo URL slug",
            PresetPackCodec.findMatchingSource(ps5DriveDto, listOf(manualClearedPs4Drive))
        )
        assertEquals(
            "remote-manual-uuid",
            PresetPackCodec.findMatchingSource(ps4DriveDto, listOf(manualClearedPs4Drive))?.id
        )
    }
}
