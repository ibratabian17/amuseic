package com.amuseic.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.amuseic.app.R
import com.amuseic.app.bridge.NavTab
import com.amuseic.app.ui.motion.AmuseicMotion
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.theme.LocalReducedMotion

private data class TabMeta(
    val tab: NavTab,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val PrimaryTabs = listOf(
    TabMeta(NavTab.Home, R.string.ase_web_music_home_pageheader, AmuseicIcons.HomeFilled, AmuseicIcons.HomeOutlined),
    TabMeta(NavTab.New, R.string.ase_web_music_new_pageheader, AmuseicIcons.NewFilled, AmuseicIcons.NewOutlined),
    TabMeta(NavTab.Radio, R.string.ase_web_music_radio_pageheader, AmuseicIcons.RadioFilled, AmuseicIcons.RadioOutlined),
    TabMeta(NavTab.Library, R.string.ase_web_music_your_library, AmuseicIcons.LibraryFilled, AmuseicIcons.LibraryOutlined),
)

private val SearchTab = TabMeta(
    NavTab.Search,
    R.string.ase_web_music_search_pageheader,
    AmuseicIcons.SearchFilled,
    AmuseicIcons.SearchOutlined,
)

private val MobileTabs = PrimaryTabs + SearchTab

/**
 * Fixed-width tab Row prevents horizontal shift of the toolbar and Search FAB while active labels expand/collapse.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val colorSpec = if (reducedMotion) snap<Color>() else AmuseicMotion.NavColorSpec
    val labelExpandSpec = if (reducedMotion) snap<IntSize>() else AmuseicMotion.NavLabelExpandSpec
    val effectsFloatSpec = if (reducedMotion) snap<Float>() else AmuseicMotion.NavFadeSpec

    val containerBg by animateColorAsState(
        targetValue = scheme.surfaceContainer,
        animationSpec = colorSpec,
        label = "floatingToolbarNavBg",
    )
    val isSearchSelected = currentTab == NavTab.Search
    val searchFabBg by animateColorAsState(
        targetValue = if (isSearchSelected) scheme.primary else scheme.primaryContainer,
        animationSpec = colorSpec,
        label = "searchFabBg",
    )
    val searchFabFg by animateColorAsState(
        targetValue = if (isSearchSelected) scheme.onPrimary else scheme.onPrimaryContainer,
        animationSpec = colorSpec,
        label = "searchFabFg",
    )
    val activeToggleColors = ToggleButtonDefaults.colors(
        containerColor = Color.Transparent,
        contentColor = scheme.onSurfaceVariant,
        checkedContainerColor = scheme.secondaryContainer,
        checkedContentColor = scheme.onSecondaryContainer,
    )
    val searchLabel = amuseicString(SearchTab.labelRes)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val pillContentWidth = (maxWidth - 84.dp).coerceAtLeast(220.dp).coerceAtMost(280.dp)

        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = containerBg,
                toolbarContentColor = scheme.onSurface,
                fabContainerColor = searchFabBg,
                fabContentColor = searchFabFg,
            ),
            floatingActionButton = {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(searchLabel) } },
                    state = rememberTooltipState(),
                ) {
                    FloatingToolbarDefaults.StandardFloatingActionButton(
                        onClick = { onTabSelected(NavTab.Search) },
                        containerColor = searchFabBg,
                        contentColor = searchFabFg,
                    ) {
                        Icon(
                            imageVector = if (isSearchSelected) SearchTab.selectedIcon else SearchTab.unselectedIcon,
                            contentDescription = searchLabel,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            },
        ) {
            Row(
                modifier = Modifier.width(pillContentWidth),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (meta in PrimaryTabs) {
                    val selected = meta.tab == currentTab
                    val labelText = amuseicString(meta.labelRes)
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                        tooltip = { PlainTooltip { Text(labelText) } },
                        state = rememberTooltipState(),
                    ) {
                        ToggleButton(
                            checked = selected,
                            onCheckedChange = { onTabSelected(meta.tab) },
                            colors = activeToggleColors,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(
                                imageVector = if (selected) meta.selectedIcon else meta.unselectedIcon,
                                contentDescription = if (selected) null else labelText,
                                modifier = Modifier.size(22.dp),
                            )
                            AnimatedVisibility(
                                visible = selected,
                                enter = if (reducedMotion) EnterTransition.None else {
                                    expandHorizontally(
                                        animationSpec = labelExpandSpec,
                                        expandFrom = Alignment.Start,
                                    ) + fadeIn(animationSpec = effectsFloatSpec)
                                },
                                exit = if (reducedMotion) ExitTransition.None else {
                                    shrinkHorizontally(
                                        animationSpec = labelExpandSpec,
                                        shrinkTowards = Alignment.Start,
                                    ) + fadeOut(animationSpec = effectsFloatSpec)
                                },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Spacer(modifier = Modifier.size(ToggleButtonDefaults.IconSpacing))
                                    Text(
                                        text = labelText,
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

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
