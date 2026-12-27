package org.mewx.nc.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.ui.navigation.NetcatTab

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NetcatAppShell(
    enabledModules: EnabledModules,
    selectedTab: NetcatTab,
    onSelectTab: (NetcatTab) -> Unit,
    content: @Composable (NetcatTab) -> Unit
) {
    val visibleTabs = NetcatTab.visibleTabs(enabledModules)
    val effectiveTab = if (selectedTab in visibleTabs) selectedTab else NetcatTab.STREAM
    val useRail = LocalConfiguration.current.screenWidthDp >= 600

    if (useRail) {
        Row(modifier = Modifier.fillMaxSize()) {
            NavigationRail {
                visibleTabs.forEach { tab ->
                    val selected = tab == effectiveTab
                    val tabLabel = stringResource(tab.labelRes)
                    NavigationRailItem(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tabLabel) },
                        label = { Text(tabLabel) }
                    )
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                content(effectiveTab)
            }
        }
    } else {
        Scaffold(
            bottomBar = {
                ShortNavigationBar {
                    visibleTabs.forEach { tab ->
                        val selected = tab == effectiveTab
                        val tabLabel = stringResource(tab.labelRes)
                        ShortNavigationBarItem(
                            selected = selected,
                            onClick = { onSelectTab(tab) },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tabLabel) },
                            label = { Text(tabLabel) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                content(effectiveTab)
            }
        }
    }
}
