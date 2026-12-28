package org.mewx.nc.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class NetcatEngineInfoTest {
    @Test
    fun defaultBufferSizeIs64KiB() {
        assertEquals(65_536, NetcatEngineInfo.DEFAULT_BUFFER_SIZE_BYTES)
    }
}
