package org.mewx.nc.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test
import org.mewx.nc.data.prefs.EnabledModules

class NavigationDestinationTest {
    @Test
    fun dynamicallyTrimsVisibleTabsByEnabledModules() {
        assertEquals(
            listOf(NetcatTab.STREAM, NetcatTab.HOSTS),
            NetcatTab.visibleTabs(EnabledModules(listenEnabled = false, terminalEnabled = false))
        )
        assertEquals(
            listOf(NetcatTab.STREAM, NetcatTab.LISTEN, NetcatTab.HOSTS),
            NetcatTab.visibleTabs(EnabledModules(listenEnabled = true, terminalEnabled = false))
        )
        assertEquals(
            listOf(NetcatTab.STREAM, NetcatTab.TERMINAL, NetcatTab.HOSTS),
            NetcatTab.visibleTabs(EnabledModules(listenEnabled = false, terminalEnabled = true))
        )
        assertEquals(
            listOf(NetcatTab.STREAM, NetcatTab.LISTEN, NetcatTab.TERMINAL, NetcatTab.HOSTS),
            NetcatTab.visibleTabs(EnabledModules(listenEnabled = true, terminalEnabled = true))
        )
    }
}
