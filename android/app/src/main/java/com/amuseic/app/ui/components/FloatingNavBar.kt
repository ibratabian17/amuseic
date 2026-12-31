package com.amuseic.app.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amuseic.app.R
import com.amuseic.app.bridge.NavTab
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.theme.LocalAmuseicColors

private data class TabMeta(
    val tab: NavTab,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
)

private val MobileTabs = listOf(
    TabMeta(NavTab.Home, R.string.ase_web_music_home_pageheader, R.drawable.ic_nav_home),
    TabMeta(NavTab.New, R.string.ase_web_music_new_pageheader, R.drawable.ic_nav_new),
    TabMeta(NavTab.Radio, R.string.ase_web_music_radio_pageheader, R.drawable.ic_nav_radio),
    TabMeta(NavTab.Library, R.string.ase_web_music_your_library, R.drawable.ic_nav_library),
    TabMeta(NavTab.Search, R.string.ase_web_music_search_pageheader, R.drawable.ic_nav_search),
)

@Composable
fun FloatingNavBar(
    currentTab: NavTab,
    onTabSelected: (NavTab) -> Unit,
    hasAmbientBg: Boolean = false,
    isDarkAmbient: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    val effectiveDark = if (hasAmbientBg) isDarkAmbient else colors.isDark

    val containerBg = when {
        hasAmbientBg && effectiveDark -> Color(0xFF202028)
        hasAmbientBg && !effectiveDark -> Color(0xFFF2F2F8)
        else -> scheme.surfaceContainerHigh
    }
    val inactiveTint = when {
        hasAmbientBg && effectiveDark -> Color(0xCCFFFFFF)
        hasAmbientBg && !effectiveDark -> Color(0xB8181820)
        else -> scheme.onSurfaceVariant
    }
    val activePillColor = if (hasAmbientBg) {
        lerp(containerBg, colors.accent, if (effectiveDark) 0.32f else 0.18f)
    } else {
        scheme.primaryContainer
    }
    val activeIconTint = if (hasAmbientBg) {
        if (effectiveDark) Color.White else colors.accent
    } else {
        scheme.onPrimaryContainer
    }
    val activeLabelTint = if (hasAmbientBg) {
        if (effectiveDark) Color.White else colors.accent
    } else {
        scheme.primary
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp)
            .padding(bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = containerBg,
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .shadow(
                    elevation = if (effectiveDark) 18.dp else 10.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.28f),
                    spotColor = Color.Black.copy(alpha = 0.28f),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (meta in MobileTabs) {
                    val selected = meta.tab == currentTab
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val labelText = amuseicString(meta.labelRes)

                    val pillWidth by animateDpAsState(
                        targetValue = if (selected) 52.dp else 32.dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "navPillWidth",
                    )
                    val pillColor by animateColorAsState(
                        targetValue = when {
                            selected -> activePillColor
                            pressed -> scheme.onSurface.copy(alpha = 0.08f)
                            else -> Color.Transparent
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "navPillColor",
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) activeIconTint else inactiveTint,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "navIconTint",
                    )
                    val labelTint by animateColorAsState(
                        targetValue = if (selected) activeLabelTint else inactiveTint,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "navLabelTint",
                    )
                    val itemScale by animateFloatAsState(
                        targetValue = if (pressed) 0.90f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "navItemScale",
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .scale(itemScale)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onTabSelected(meta.tab) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(pillWidth)
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(pillColor),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(meta.iconRes),
                                contentDescription = labelText,
                                tint = iconTint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = labelText,
                            color = labelTint,
                            fontSize = if (labelText.length > 10) 9.5.sp else 10.5.sp,
                            lineHeight = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
