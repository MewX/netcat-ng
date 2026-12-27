package org.mewx.nc.ui.stream

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveTransferUiStateTest {
    @Test
    fun reportsIsActiveOnlyDuringInFlightPhases() {
        assertFalse(ActiveTransferUiState(phase = TransferPhase.IDLE).isActive)
        assertTrue(ActiveTransferUiState(phase = TransferPhase.PREPARING).isActive)
        assertTrue(ActiveTransferUiState(phase = TransferPhase.WAITING_FOR_PORT).isActive)
        assertTrue(ActiveTransferUiState(phase = TransferPhase.STREAMING).isActive)
        assertTrue(ActiveTransferUiState(phase = TransferPhase.RUNNING_FLOW).isActive)
        assertFalse(ActiveTransferUiState(phase = TransferPhase.COMPLETED).isActive)
        assertFalse(ActiveTransferUiState(phase = TransferPhase.FAILED).isActive)
    }
}
