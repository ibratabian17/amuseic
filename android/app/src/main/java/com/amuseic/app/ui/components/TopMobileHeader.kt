package com.amuseic.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import com.amuseic.app.ui.theme.LocalReducedMotion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amuseic.app.ui.theme.LocalAmuseicColors

internal val FloatingBarElementSize = 56.dp
internal val FloatingBarElementShadow = 0.dp

/**
 * Material 3 Expressive Top App Bar:
 * - Emphasized display/headline typography (headlineSmallEmphasized on root tabs, titleLargeEmphasized on subpages)
 * - Expressive motionScheme color fill on scroll to separate from scrolling content
 * - Native M3E morphing FilledTonalIconButton (IconButtonDefaults.shapes())
 * - Organic MaterialShapes.Cookie9Sided account avatar badge
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TopMobileHeader(
    canGoBack: Boolean,
    onBackClick: () -> Unit,
    onMoreClick: () -> Unit,
    onNewPlaylistClick: (() -> Unit)? = null,
    isDetailRoute: Boolean = false,
    userAvatarUrl: String = "",
    collapsedTitle: String = "",
    collapseFraction: Float = 0f,
    hasAmbientBg: Boolean = false,
    isDarkAmbient: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current
    val effectiveDark = if (hasAmbientBg) isDarkAmbient else colors.isDark
    val clamped = collapseFraction.coerceIn(0f, 1f)
    val isRootBar = !canGoBack
    val scrolled = clamped > 0.08f
    val subpageTitleAlpha = clamped

    val barContainerColor by animateColorAsState(
        targetValue = when {
            isRootBar && scrolled -> scheme.surfaceContainer
            isRootBar -> scheme.background
            hasAmbientBg && scrolled -> scheme.surfaceContainer
            hasAmbientBg -> Color.Transparent
            scrolled -> scheme.surfaceContainer
            else -> scheme.background
        },
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "topAppBarBg",
    )
    val contentColor = when {
        hasAmbientBg && !scrolled && effectiveDark -> Color.White
        hasAmbientBg && !scrolled && !effectiveDark -> Color(0xFF14141A)
        else -> scheme.onSurface
    }
    val actionIconColor = when {
        hasAmbientBg && !scrolled && effectiveDark -> Color.White
        hasAmbientBg && !scrolled && !effectiveDark -> Color(0xFF14141A)
        else -> scheme.onSurfaceVariant
    }
    val subtleScrim = hasAmbientBg && !scrolled

    TopAppBar(
        modifier = modifier,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = barContainerColor,
            scrolledContainerColor = barContainerColor,
            navigationIconContentColor = contentColor,
            titleContentColor = contentColor,
            actionIconContentColor = actionIconColor,
        ),
        navigationIcon = {
            if (!isRootBar) {
                FilledTonalIconButton(
                    onClick = onBackClick,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (subtleScrim) {
                            if (effectiveDark) Color(0x66000000) else Color(0x73FFFFFF)
                        } else {
                            scheme.surfaceContainerHigh
                        },
                        contentColor = contentColor,
                    ),
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    Icon(
                        imageVector = AmuseicIcons.Back,
                        contentDescription = "Back",
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        },
        title = {
            if (isRootBar) {
                Text(
                    text = collapsedTitle,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (collapsedTitle.isNotBlank()) {
                Text(
                    text = collapsedTitle,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .graphicsLayer { alpha = subpageTitleAlpha },
                )
            }
        },
        actions = {
            if (isRootBar) {
                if (onNewPlaylistClick != null) {
                    FilledTonalIconButton(
                        onClick = onNewPlaylistClick,
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer,
                        ),
                    ) {
                        Icon(
                            imageVector = AmuseicIcons.NewPlaylist,
                            contentDescription = "New Playlist",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                FloatingTopBarAccountButton(
                    avatarUrl = userAvatarUrl,
                    containerColor = scheme.tertiaryContainer,
                    contentColor = scheme.onTertiaryContainer,
                    onClick = onMoreClick,
                    modifier = Modifier.padding(end = 4.dp),
                )
            } else if (isDetailRoute) {
                FilledTonalIconButton(
                    onClick = onMoreClick,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (subtleScrim) {
                            if (effectiveDark) Color(0x66000000) else Color(0x73FFFFFF)
                        } else {
                            scheme.surfaceContainerHigh
                        },
                        contentColor = actionIconColor,
                    ),
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    Icon(
                        imageVector = AmuseicIcons.MoreVert,
                        contentDescription = "More",
                        modifier = Modifier.size(22.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(8.dp))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingTopBarAccountButton(
    avatarUrl: String,
    containerColor: Color,
    contentColor: Color,
    shadowElevation: androidx.compose.ui.unit.Dp = 0.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val avatarShape = MaterialShapes.Cookie9Sided.toShape()
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier.size(48.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(avatarShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            if (avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = "Account",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = AmuseicIcons.Account,
                    contentDescription = "Account",
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
