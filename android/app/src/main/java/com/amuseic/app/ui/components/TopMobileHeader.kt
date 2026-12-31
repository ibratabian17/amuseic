@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.amuseic.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.ui.theme.LocalAmuseicColors

internal val FloatingBarElementSize = 48.dp
internal val FloatingBarElementShadow = 4.dp

/**
 * Material 3 Expressive Floating Top Bar inspired by Metrolist's FloatingTopAppBar,
 * tailored to AMuseic's palette and branding:
 * - Root tabs: a 48dp floating CircleShape title pill (with subtle brand note + emphasized title)
 *   followed by separate 48dp floating circular action buttons (New Playlist on Library, Account).
 * - Subpages / Detail screens: a 48dp floating circular Back button, a scroll-revealed floating
 *   title pill (unobstructed at rest so detail hero artwork shines), and a contextual right circle button.
 */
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
    val effectiveDark = if (hasAmbientBg) isDarkAmbient else colors.isDark
    val clamped = collapseFraction.coerceIn(0f, 1f)
    val isRootBar = !canGoBack
    val subpageTitleAlpha = ((clamped - 0.30f) / 0.70f).coerceIn(0f, 1f)

    val pillContainer by animateColorAsState(
        targetValue = when {
            hasAmbientBg && effectiveDark -> Color(0xFF1E1E26)
            hasAmbientBg && !effectiveDark -> Color(0xFFF3F3F8)
            else -> scheme.surfaceContainerHigh
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "floatingTopBarSurface",
    )
    val primaryContentColor = when {
        hasAmbientBg && effectiveDark -> Color.White
        hasAmbientBg && !effectiveDark -> Color(0xFF14141A)
        else -> scheme.onSurface
    }
    val secondaryContentColor = when {
        hasAmbientBg && effectiveDark -> Color.White.copy(alpha = 0.88f)
        hasAmbientBg && !effectiveDark -> Color(0xFF14141A).copy(alpha = 0.82f)
        else -> scheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isRootBar) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(FloatingBarElementSize),
                shape = CircleShape,
                color = pillContainer,
                contentColor = primaryContentColor,
                shadowElevation = FloatingBarElementShadow,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_brand_music_note),
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = collapsedTitle,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (onNewPlaylistClick != null) {
                FloatingTopBarCircleButton(
                    iconRes = R.drawable.ic_actions_new_playlist,
                    contentDescription = "New Playlist",
                    onClick = onNewPlaylistClick,
                    containerColor = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                )
            }

            FloatingTopBarAccountButton(
                avatarUrl = userAvatarUrl,
                containerColor = pillContainer,
                contentColor = secondaryContentColor,
                onClick = onMoreClick,
            )
        } else {
            FloatingTopBarCircleButton(
                iconRes = R.drawable.ic_am_chevron_left,
                contentDescription = "Back",
                onClick = onBackClick,
                containerColor = pillContainer,
                contentColor = primaryContentColor,
            )

            if (collapsedTitle.isNotBlank() && subpageTitleAlpha > 0.01f) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(FloatingBarElementSize)
                        .graphicsLayer {
                            alpha = subpageTitleAlpha
                            val s = 0.94f + 0.06f * subpageTitleAlpha
                            scaleX = s
                            scaleY = s
                            translationY = (1f - subpageTitleAlpha) * (-6).dp.toPx()
                        },
                    shape = CircleShape,
                    color = pillContainer,
                    contentColor = primaryContentColor,
                    shadowElevation = FloatingBarElementShadow * subpageTitleAlpha,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = collapsedTitle,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            fontWeight = FontWeight.Bold,
                            color = primaryContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            if (isDetailRoute) {
                FloatingTopBarCircleButton(
                    iconRes = R.drawable.ic_actions_more,
                    contentDescription = "More",
                    onClick = onMoreClick,
                    containerColor = pillContainer,
                    contentColor = primaryContentColor,
                )
            } else {
                Spacer(modifier = Modifier.width(FloatingBarElementSize))
            }
        }
    }
}

@Composable
internal fun FloatingTopBarCircleButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 14.dp else 24.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "floatingBtnCorner",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "floatingBtnScale",
    )

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(corner),
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = FloatingBarElementShadow,
        modifier = modifier
            .size(FloatingBarElementSize)
            .scale(scale),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
fun FloatingTopBarAccountButton(
    avatarUrl: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 14.dp else 24.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "floatingAccountCorner",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "floatingAccountScale",
    )

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(corner),
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = FloatingBarElementShadow,
        modifier = modifier
            .size(FloatingBarElementSize)
            .scale(scale),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = "Account",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_nav_account),
                    contentDescription = "Account",
                    tint = contentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
