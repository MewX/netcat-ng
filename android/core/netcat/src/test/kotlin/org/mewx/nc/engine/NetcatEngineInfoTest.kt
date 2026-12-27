package org.mewx.nc.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class NetcatEngineInfoTest {
    @Test
    fun defaultBufferSizeIs128KiB() {
        assertEquals(131_072, NetcatEngineInfo.DEFAULT_BUFFER_SIZE_BYTES)
    }
}
