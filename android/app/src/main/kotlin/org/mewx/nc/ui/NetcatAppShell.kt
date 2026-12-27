package org.mewx.nc.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import org.mewx.nc.data.prefs.EnabledModules
import org.mewx.nc.ui.navigation.NetcatTab
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors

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
    val extended = LocalNetcatExtendedColors.current

    if (useRail) {
        val railColors = NavigationRailItemDefaults.colors(
            selectedIconColor = extended.onNavIndicator,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = extended.navIndicator,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxSize()) {
            NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                visibleTabs.forEach { tab ->
                    val selected = tab == effectiveTab
                    val tabLabel = stringResource(tab.labelRes)
                    NavigationRailItem(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tabLabel) },
                        label = { Text(tabLabel) },
                        colors = railColors
                    )
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                content(effectiveTab)
            }
        }
    } else {
        val navColors = ShortNavigationBarItemDefaults.colors(
            selectedIconColor = extended.onNavIndicator,
            selectedTextColorTopIconPosition = MaterialTheme.colorScheme.primary,
            selectedTextColorStartIconPosition = extended.onNavIndicator,
            selectedIndicatorColor = extended.navIndicator,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Scaffold(
            bottomBar = {
                ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    visibleTabs.forEach { tab ->
                        val selected = tab == effectiveTab
                        val tabLabel = stringResource(tab.labelRes)
                        ShortNavigationBarItem(
                            selected = selected,
                            onClick = { onSelectTab(tab) },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tabLabel) },
                            label = { Text(tabLabel) },
                            colors = navColors
                        )
                    }
                }
            }
        ) { innerPadding ->
            val bottomPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding())
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottomPadding)
                    .consumeWindowInsets(bottomPadding)
            ) {
                content(effectiveTab)
            }
        }
    }
}
