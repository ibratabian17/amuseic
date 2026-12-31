package com.amuseic.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Mirrors `TopMobileHeader.qml`: 34dp floating circular pills with hairline border.
@Composable
fun TopMobileHeader(
    canGoBack: Boolean,
    onBackClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val fill = if (isDark) Color(0xBF1C1C20) else Color(0xD9FFFFFF)
    val border = if (isDark) Color(0x30FFFFFF) else Color(0x1F000000)
    val iconColor = if (isDark) Color(0xF2FFFFFF) else Color(0xE8141417)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canGoBack) {
            HeaderIconCircle(
                fill = fill,
                border = border,
                iconColor = iconColor,
                onClick = onBackClick,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Back",
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            Spacer(modifier = Modifier.size(34.dp))
        }

        HeaderIconCircle(
            fill = fill,
            border = border,
            iconColor = iconColor,
            onClick = onMoreClick,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = "More",
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun HeaderIconCircle(
    fill: Color,
    border: Color,
    iconColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = fill,
        contentColor = iconColor,
        border = BorderStroke(1.dp, border),
        shadowElevation = 6.dp,
        modifier = Modifier.size(34.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}
