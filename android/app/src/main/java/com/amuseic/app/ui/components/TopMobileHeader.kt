package com.amuseic.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.amuseic.app.R
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.motion.AmuseicMotion
import com.amuseic.app.ui.theme.LocalReducedMotion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amuseic.app.ui.theme.LocalAmuseicColors

internal val FloatingBarElementSize = 56.dp
internal val FloatingBarElementShadow = 0.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TopMobileHeader(
    canGoBack: Boolean,
    onBackClick: () -> Unit,
    onMoreClick: () -> Unit,
    onNewPlaylistClick: (() -> Unit)? = null,
    onUploadSongsClick: (() -> Unit)? = null,
    uploadSongsEnabled: Boolean = true,
    isDetailRoute: Boolean = false,
    userAvatarUrl: String = "",
    collapsedTitle: String = "",
    collapseFraction: Float = 0f,
    collapseFractionProvider: (() -> Float)? = null,
    hasAmbientBg: Boolean = false,
    isDarkAmbient: Boolean = false,
    ambientBgColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current
    val effectiveDark = if (hasAmbientBg) isDarkAmbient else colors.isDark
    val isRootBar = !canGoBack
    val scrolled by remember(collapseFractionProvider, collapseFraction) {
        derivedStateOf {
            (collapseFractionProvider?.invoke() ?: collapseFraction).coerceIn(0f, 1f) > 0.08f
        }
    }

    val colorSpec = if (reducedMotion) snap<Color>() else MaterialTheme.motionScheme.defaultEffectsSpec()
    val effectsSpec = if (reducedMotion) snap<Float>() else AmuseicMotion.HeaderFadeSpec

    val ambientScrolledBg = ambientBgColor?.let { bg ->
        lerp(bg, if (effectiveDark) Color.White else Color.Black, if (effectiveDark) 0.06f else 0.04f)
    } ?: scheme.surfaceContainer
    val barContainerColor by animateColorAsState(
        targetValue = when {
            !scrolled -> Color.Transparent
            hasAmbientBg -> ambientScrolledBg
            else -> scheme.surfaceContainer
        },
        animationSpec = colorSpec,
        label = "topAppBarBg",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            hasAmbientBg && effectiveDark -> Color.White
            hasAmbientBg && !effectiveDark -> Color(0xFF14141A)
            else -> scheme.onSurface
        },
        animationSpec = colorSpec,
        label = "topAppBarContent",
    )
    val actionIconColor by animateColorAsState(
        targetValue = when {
            hasAmbientBg && effectiveDark -> Color.White
            hasAmbientBg && !effectiveDark -> Color(0xFF14141A)
            else -> scheme.onSurfaceVariant
        },
        animationSpec = colorSpec,
        label = "topAppBarAction",
    )
    val ambientBtnBg by animateColorAsState(
        targetValue = if (hasAmbientBg && ambientBgColor != null) {
            lerp(ambientBgColor, if (effectiveDark) Color.White else Color.Black, if (effectiveDark) 0.14f else 0.09f)
        } else {
            scheme.surfaceContainerHigh
        },
        animationSpec = colorSpec,
        label = "topAppBarBtnBg",
    )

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
            AnimatedVisibility(
                visible = !isRootBar,
                enter = if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = effectsSpec),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = effectsSpec),
            ) {
                FilledTonalIconButton(
                    onClick = onBackClick,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = ambientBtnBg,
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
                        .graphicsLayer {
                            alpha = (collapseFractionProvider?.invoke() ?: collapseFraction).coerceIn(0f, 1f)
                        },
                )
            }
        },
        actions = {
            if (onUploadSongsClick != null) {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    FilledTonalIconButton(
                        onClick = { menuOpen = true },
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = ambientBtnBg,
                            contentColor = actionIconColor,
                        ),
                    ) {
                        Icon(
                            imageVector = AmuseicIcons.MoreVert,
                            contentDescription = "More",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(amuseicString(R.string.amuseic_songupload_button)) },
                            enabled = uploadSongsEnabled,
                            onClick = {
                                menuOpen = false
                                onUploadSongsClick()
                            },
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = isRootBar,
                enter = if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = effectsSpec),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = effectsSpec),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = onNewPlaylistClick != null,
                        enter = if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = effectsSpec),
                        exit = if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = effectsSpec),
                    ) {
                        FilledTonalIconButton(
                            onClick = { onNewPlaylistClick?.invoke() },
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
                }
            }
            AnimatedVisibility(
                visible = !isRootBar && isDetailRoute,
                enter = if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = effectsSpec),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = effectsSpec),
            ) {
                FilledTonalIconButton(
                    onClick = onMoreClick,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = ambientBtnBg,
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
            }
            if (!isRootBar && !isDetailRoute) {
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
