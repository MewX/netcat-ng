package org.mewx.nc.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.mewx.nc.R
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors

/**
 * Rounded-square Netcat NG brand emblem for the home screen top bar.
 * Uses a dedicated full-bleed vector (`ic_brand_logo`) clipped cleanly in Compose with a subtle
 * hairline rim so it stays crisp on Cobalt Light, Deep Cobalt Dark, and Material You dynamic bars.
 */
@Composable
fun NetcatBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val extended = LocalNetcatExtendedColors.current
    val shape = RoundedCornerShape(10.dp)
    Image(
        painter = painterResource(R.drawable.ic_brand_logo),
        contentDescription = null,
        modifier = modifier
            .size(size)
            .clip(shape)
            .border(
                width = 1.dp,
                color = extended.onTopBar.copy(alpha = 0.24f),
                shape = shape
            )
    )
}

/**
 * Signature PlayStation Cobalt Blue / PS5 Midnight-Glow TopAppBar for Material 3 Expressive:
 * - Light mode: rich iconic Cobalt Blue (`#003791` -> `#0047AB`) with pure white title/icons.
 * - Dark mode: PS5 dashboard atmosphere (`#003791` smoothly fading into Midnight Black / Pure OLED).
 * - Dynamic mode: gracefully adapts to Material You wallpaper tokens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetcatBrandTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}
) {
    val extended = LocalNetcatExtendedColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(extended.topBarStart, extended.topBarEnd)
                )
            )
    ) {
        TopAppBar(
            title = title,
            navigationIcon = navigationIcon,
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
                navigationIconContentColor = extended.onTopBar,
                titleContentColor = extended.onTopBar,
                actionIconContentColor = extended.onTopBar
            )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(extended.topBarAccentLine)
        )
    }
}
