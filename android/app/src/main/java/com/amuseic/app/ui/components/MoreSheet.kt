package com.amuseic.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.AmuseicEngineNative
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.theme.LocalAmuseicColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreSheet(
    isAuthenticated: Boolean,
    userDisplayName: String,
    userHandle: String,
    userAvatarUrl: String,
    syncStage: String,
    onDismiss: () -> Unit,
    onOpenProfileClick: () -> Unit,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onSyncLibraryClick: () -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = scheme.onSurfaceVariant.copy(alpha = 0.35f),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val accountCount = if (isAuthenticated) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ExpressiveSegmentedCard(
                    index = 0,
                    count = accountCount,
                    onClick = {
                        onDismiss()
                        if (isAuthenticated) {
                            onOpenProfileClick()
                        } else {
                            onSignInClick()
                        }
                    },
                    containerColor = if (isAuthenticated) scheme.surfaceContainerHigh else scheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (isAuthenticated && userAvatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = userAvatarUrl,
                                contentDescription = userDisplayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(if (isAuthenticated) scheme.primaryContainer else scheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_nav_account),
                                    contentDescription = null,
                                    tint = if (isAuthenticated) scheme.onPrimaryContainer else scheme.onPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAuthenticated) {
                                    userDisplayName.ifBlank { amuseicString(R.string.ase_web_music_applemusic) }
                                } else {
                                    amuseicString(R.string.ase_web_platform_shared_ax_signin)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isAuthenticated) scheme.onSurface else scheme.onPrimaryContainer,
                            )
                            val sub = if (isAuthenticated) {
                                userHandle.ifBlank { amuseicString(R.string.ase_web_music_applemusic) }
                            } else {
                                "Apple Account / Media User Token"
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isAuthenticated) {
                                    scheme.onSurfaceVariant
                                } else {
                                    scheme.onPrimaryContainer.copy(alpha = 0.8f)
                                },
                            )
                        }
                        if (isAuthenticated) {
                            Icon(
                                painter = painterResource(R.drawable.ic_am_chevron_right),
                                contentDescription = "View Profile",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                if (isAuthenticated) {
                    ExpressiveSegmentedCard(
                        index = 1,
                        count = 2,
                        onClick = {
                            onDismiss()
                            onSignOutClick()
                        },
                        containerColor = scheme.surfaceContainer,
                    ) {
                        MoreSheetRow(
                            iconRes = R.drawable.ic_player_exit,
                            title = "Sign Out",
                            tintOverride = colors.destructiveColor,
                        )
                    }
                }
            }

            val activelySyncing = syncStage.isNotBlank() &&
                syncStage.lowercase() !in setOf("idle", "ready", "done", "complete", "error")
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ExpressiveSegmentedCard(
                    index = 0,
                    count = 3,
                    onClick = {
                        onDismiss()
                        onOpenSettingsClick()
                    },
                    containerColor = scheme.surfaceContainer,
                ) {
                    MoreSheetRow(
                        iconRes = R.drawable.ic_nav_settings,
                        title = "Settings",
                    )
                }
                ExpressiveSegmentedCard(
                    index = 1,
                    count = 3,
                    onClick = {
                        onDismiss()
                        onRefreshClick()
                    },
                    containerColor = scheme.surfaceContainer,
                ) {
                    MoreSheetRow(
                        iconRes = R.drawable.ic_actions_refresh,
                        title = amuseicString(R.string.ase_web_music_library_playlists_suggested_refresh),
                    )
                }
                ExpressiveSegmentedCard(
                    index = 2,
                    count = 3,
                    onClick = {
                        onDismiss()
                        onSyncLibraryClick()
                    },
                    containerColor = scheme.surfaceContainer,
                ) {
                    MoreSheetRow(
                        iconRes = R.drawable.ic_actions_refresh,
                        title = amuseicString(R.string.amuseic_librarysync_syncnow),
                        subtitle = if (activelySyncing) "Syncing: $syncStage" else null,
                    )
                }
            }

            Text(
                text = "AMuseic Engine v${AmuseicEngineNative.version()}",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun MoreSheetRow(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String? = null,
    tintOverride: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fg = tintOverride ?: scheme.onSurface
    val badgeBg = if (tintOverride != null) {
        tintOverride.copy(alpha = 0.16f)
    } else {
        scheme.primaryContainer
    }
    val badgeFg = tintOverride ?: scheme.onPrimaryContainer

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = badgeFg,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = fg,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
