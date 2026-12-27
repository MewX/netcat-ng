package org.mewx.nc.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mewx.nc.data.db.BinarySourceEntity
import org.mewx.nc.data.db.BinarySourceKind
import org.mewx.nc.data.db.FlowEntity
import org.mewx.nc.data.db.FlowStepEntity
import org.mewx.nc.data.db.FlowStepType
import org.mewx.nc.data.db.FlowWithSteps
import org.mewx.nc.data.db.UpstreamSyncStatus
import java.io.File

class LifecycleAndFlowReconciliationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun computeLifecycleStateCoversAllSixStates() {
        val localSaf = BinarySourceEntity(
            id = "saf-1",
            name = "local.elf",
            kind = BinarySourceKind.LOCAL_SAF.name,
            uriOrUrl = "content://doc/1"
        )
        assertEquals(
            BinarySourceLifecycleState.READY,
            RemoteSourceVersionManager.computeLifecycleState(localSaf, isDownloading = false, hasLocalCopy = false)
        )

        val undownloaded = BinarySourceEntity(
            id = "gh-1",
            name = "kstuff-ng",
            kind = BinarySourceKind.GITHUB_RELEASE.name,
            uriOrUrl = "EchoStretch/kstuff-ng"
        )
        assertEquals(
            BinarySourceLifecycleState.NOT_DOWNLOADED,
            RemoteSourceVersionManager.computeLifecycleState(undownloaded, isDownloading = false, hasLocalCopy = false)
        )
        assertEquals(
            BinarySourceLifecycleState.DOWNLOADING,
            RemoteSourceVersionManager.computeLifecycleState(undownloaded, isDownloading = true, hasLocalCopy = false)
        )

        val ready = undownloaded.copy(pinnedTag = "v1.8", cachedTag = "v1.8")
        assertEquals(
            BinarySourceLifecycleState.READY,
            RemoteSourceVersionManager.computeLifecycleState(ready, isDownloading = false, hasLocalCopy = true)
        )

        val withUpdate = ready.copy(
            upstreamStatus = UpstreamSyncStatus.UPDATE_AVAILABLE.name,
            latestAvailableTag = "v1.9"
        )
        assertEquals(
            BinarySourceLifecycleState.READY_UPDATE_AVAILABLE,
            RemoteSourceVersionManager.computeLifecycleState(withUpdate, isDownloading = false, hasLocalCopy = true)
        )

        val cachedAlert = ready.copy(upstreamStatus = UpstreamSyncStatus.UPSTREAM_DMCA_BLOCKED.name)
        assertEquals(
            BinarySourceLifecycleState.READY_WITH_ALERT,
            RemoteSourceVersionManager.computeLifecycleState(cachedAlert, isDownloading = false, hasLocalCopy = true)
        )

        val blockedNoCache = undownloaded.copy(
            upstreamStatus = UpstreamSyncStatus.REPO_TRANSFERRED.name,
            redirectedRepo = "other/kstuff-ng"
        )
        assertEquals(
            BinarySourceLifecycleState.BLOCKED_NEEDS_REVIEW,
            RemoteSourceVersionManager.computeLifecycleState(blockedNoCache, isDownloading = false, hasLocalCopy = false)
        )
    }

    @Test
    fun deleteLocalBlobsRemovesOnlyTargetSourceDirectory() {
        val root = tempFolder.newFolder("pinned_blobs")
        val targetDir = File(root, "src-a/v1.0-deadbeef").apply { mkdirs() }
        val targetFile = File(targetDir, "a.elf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val siblingDir = File(root, "src-b/v1.0-cafebabe").apply { mkdirs() }
        val siblingFile = File(siblingDir, "b.elf").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        RemoteSourceVersionManager.deleteLocalBlobsForSource(root, "src-a")

        assertFalse(targetFile.exists())
        assertFalse(File(root, "src-a").exists())
        assertTrue(siblingFile.exists())
    }

    @Test
    fun reconcileFlowRemovesEmptyFlowWhenAllReferencedPayloadsDeleted() {
        val steps = listOf(
            FlowStepEntity(flowId = "f1", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 30),
            FlowStepEntity(flowId = "f1", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "kstuff"),
            FlowStepEntity(flowId = "f1", stepOrder = 2, stepType = FlowStepType.DELAY_MS.name, durationMs = 3000),
            FlowStepEntity(flowId = "f1", stepOrder = 3, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "shadow")
        )
        val reconciled = NetcatRepository.reconcileFlowStepsAfterSourceDeletion(steps, setOf("kstuff", "shadow"))
        assertNull("Flow with zero remaining sends should be deleted", reconciled)
    }

    @Test
    fun reconcileFlowPrunesOrphanedDelayWhenOnePayloadDeleted() {
        val steps = listOf(
            FlowStepEntity(flowId = "f1", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 30),
            FlowStepEntity(flowId = "f1", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "kstuff"),
            FlowStepEntity(flowId = "f1", stepOrder = 2, stepType = FlowStepType.DELAY_MS.name, durationMs = 3000),
            FlowStepEntity(flowId = "f1", stepOrder = 3, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "shadow")
        )
        val reconciled = NetcatRepository.reconcileFlowStepsAfterSourceDeletion(steps, setOf("shadow"))
        assertNotNull(reconciled)
        assertEquals(2, reconciled!!.size)
        assertEquals(FlowStepType.WAIT_FOR_PORT.name, reconciled[0].stepType)
        assertEquals(0, reconciled[0].stepOrder)
        assertEquals(FlowStepType.SEND_SOURCE.name, reconciled[1].stepType)
        assertEquals("kstuff", reconciled[1].sourceId)
        assertEquals(1, reconciled[1].stepOrder)
    }

    @Test
    fun reconcileFlowCollapsesDuplicateDelaysWhenMiddlePayloadDeleted() {
        val steps = listOf(
            FlowStepEntity(flowId = "f1", stepOrder = 0, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "a"),
            FlowStepEntity(flowId = "f1", stepOrder = 1, stepType = FlowStepType.DELAY_MS.name, durationMs = 2000),
            FlowStepEntity(flowId = "f1", stepOrder = 2, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "b"),
            FlowStepEntity(flowId = "f1", stepOrder = 3, stepType = FlowStepType.DELAY_MS.name, durationMs = 3000),
            FlowStepEntity(flowId = "f1", stepOrder = 4, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "c")
        )
        val reconciled = NetcatRepository.reconcileFlowStepsAfterSourceDeletion(steps, setOf("b"))!!
        assertEquals(3, reconciled.size)
        assertEquals("a", reconciled[0].sourceId)
        assertEquals(FlowStepType.DELAY_MS.name, reconciled[1].stepType)
        assertEquals("c", reconciled[2].sourceId)
    }

    @Test
    fun findFlowsReferencingSourcesAndFormatDuration() {
        val flow = FlowWithSteps(
            flow = FlowEntity(id = "f1", name = "Connect → kstuff-ng → ShadowMount+"),
            steps = listOf(
                FlowStepEntity(flowId = "f1", stepOrder = 0, stepType = FlowStepType.WAIT_FOR_PORT.name, timeoutSec = 30),
                FlowStepEntity(flowId = "f1", stepOrder = 1, stepType = FlowStepType.SEND_SOURCE.name, sourceId = "ps5-kstuff-ng")
            )
        )
        assertEquals(1, NetcatRepository.findFlowsReferencingSources(listOf(flow), setOf("ps5-kstuff-ng")).size)
        assertEquals(0, NetcatRepository.findFlowsReferencingSources(listOf(flow), setOf("other")).size)

        assertEquals("0s", NetcatRepository.formatFlowDuration(0L))
        assertEquals("3s", NetcatRepository.formatFlowDuration(3000L))
        assertEquals("1.5s", NetcatRepository.formatFlowDuration(1500L))
        assertEquals("500ms", NetcatRepository.formatFlowDuration(500L))
    }
}
