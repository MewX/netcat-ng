package org.mewx.nc.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.graphics.vector.ImageVector
import org.mewx.nc.R
import org.mewx.nc.data.prefs.EnabledModules

enum class NetcatTab(
    val route: String,
    @param:StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    STREAM("stream", R.string.nav_stream, Icons.Rounded.RocketLaunch, Icons.Outlined.RocketLaunch),
    LISTEN("listen", R.string.nav_listen, Icons.Rounded.Hearing, Icons.Outlined.Hearing),
    TERMINAL("terminal", R.string.nav_terminal, Icons.Rounded.Terminal, Icons.Outlined.Terminal),
    HOSTS("hosts", R.string.nav_hosts, Icons.Rounded.Dns, Icons.Outlined.Dns);

    companion object {
        fun visibleTabs(modules: EnabledModules): List<NetcatTab> = buildList {
            add(STREAM)
            if (modules.listenEnabled) add(LISTEN)
            if (modules.terminalEnabled) add(TERMINAL)
            add(HOSTS)
        }
    }
}
