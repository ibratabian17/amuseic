package com.amuseic.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.amuseic.app.R
import com.amuseic.app.bridge.NavTab
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.theme.LocalReducedMotion

private data class TabMeta(
    val tab: NavTab,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val MobileTabs = listOf(
    TabMeta(NavTab.Home, R.string.ase_web_music_home_pageheader, AmuseicIcons.HomeFilled, AmuseicIcons.HomeOutlined),
    TabMeta(NavTab.New, R.string.ase_web_music_new_pageheader, AmuseicIcons.NewFilled, AmuseicIcons.NewOutlined),
    TabMeta(NavTab.Radio, R.string.ase_web_music_radio_pageheader, AmuseicIcons.RadioFilled, AmuseicIcons.RadioOutlined),
    TabMeta(NavTab.Library, R.string.ase_web_music_your_library, AmuseicIcons.LibraryFilled, AmuseicIcons.LibraryOutlined),
    TabMeta(NavTab.Search, R.string.ase_web_music_search_pageheader, AmuseicIcons.SearchFilled, AmuseicIcons.SearchOutlined),
)

/**
 * Official Material 3 Expressive ShortNavigationBar (Compose Material3 1.5):
 * Uses ShortNavigationBar + ShortNavigationBarItem with native DefaultSpatial spring pill indicator,
 * 64dp compact height, edge-to-edge navigation bar insets, and labelMediumEmphasized active labels.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingNavBar(
    currentTab: NavTab,
    onTabSelected: (NavTab) -> Unit,
    hasAmbientBg: Boolean = false,
    isDarkAmbient: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current
    val targetBg = scheme.surfaceContainer
    val contentFg = scheme.onSurface
    val containerBg by animateColorAsState(
        targetValue = targetBg,
        animationSpec = if (reducedMotion) {
            androidx.compose.animation.core.snap()
        } else {
            MaterialTheme.motionScheme.defaultEffectsSpec()
        },
        label = "shortNavContainerBg",
    )

    Surface(
        shape = CircleShape,
        color = containerBg,
        contentColor = contentFg,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .padding(horizontal = 12.dp)
            .navigationBarsPadding()
            .padding(bottom = 12.dp),
    ) {
        ShortNavigationBar(
            containerColor = Color.Transparent,
            contentColor = contentFg,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            for (meta in MobileTabs) {
                val selected = meta.tab == currentTab
                val labelText = amuseicString(meta.labelRes)
                ShortNavigationBarItem(
                    selected = selected,
                    onClick = { onTabSelected(meta.tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) meta.selectedIcon else meta.unselectedIcon,
                            contentDescription = labelText,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    label = {
                        Text(
                            text = labelText,
                            style = if (selected) {
                                MaterialTheme.typography.labelSmallEmphasized
                            } else {
                                MaterialTheme.typography.labelSmall
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = ShortNavigationBarItemDefaults.colors(),
                )
            }
        }
    }
}

/**
 * Adaptive Material 3 NavigationRail for medium and expanded windows (>= 600dp).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AdaptiveNavigationRail(
    currentTab: NavTab,
    onTabSelected: (NavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    NavigationRail(
        modifier = modifier.fillMaxHeight(),
        containerColor = scheme.surfaceContainer,
        contentColor = scheme.onSurface,
    ) {
        Spacer(modifier = Modifier.statusBarsPadding())
        Spacer(modifier = Modifier.weight(1f))
        for (meta in MobileTabs) {
            val selected = meta.tab == currentTab
            val labelText = amuseicString(meta.labelRes)
            NavigationRailItem(
                selected = selected,
                onClick = { onTabSelected(meta.tab) },
                icon = {
                    Icon(
                        imageVector = if (selected) meta.selectedIcon else meta.unselectedIcon,
                        contentDescription = labelText,
                        modifier = Modifier.size(24.dp),
                    )
                },
                label = {
                    Text(
                        text = labelText,
                        style = if (selected) {
                            MaterialTheme.typography.labelMediumEmphasized
                        } else {
                            MaterialTheme.typography.labelMedium
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = NavigationRailItemDefaults.colors(),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.navigationBarsPadding())
    }
}
