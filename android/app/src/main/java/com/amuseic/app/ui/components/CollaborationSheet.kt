package com.amuseic.app.ui.components

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CollaborationSheet(
    playlistId: String,
    playlistName: String,
    inviteUrl: String,
    busy: Boolean,
    error: String,
    onStartCollaboration: (Boolean) -> Unit,
    onEndCollaboration: () -> Unit,
    onLeaveCollaboration: () -> Unit,
    onJoinCollaboration: (String) -> Unit,
    onChangeInviteType: (Boolean) -> Unit,
    onResetInviteLink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        confirmValueChange = { it in setOf(SheetValue.Hidden, SheetValue.Expanded) },
    )
    var requireApproval by remember { mutableStateOf(false) }
    var joinLinkInput by remember { mutableStateOf("") }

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Playlist collaboration",
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = scheme.onSurface,
            )
            if (playlistName.isNotBlank()) {
                Text(
                    text = playlistName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (error.isNotBlank()) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Approve collaborators",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "Require your approval before people can join.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                ExpressiveSwitch(
                    checked = requireApproval,
                    enabled = !busy,
                    onCheckedChange = { next ->
                        requireApproval = next
                        if (inviteUrl.isNotBlank()) {
                            onChangeInviteType(next)
                        }
                    },
                )
            }

            if (inviteUrl.isNotBlank()) {
                OutlinedTextField(
                    value = inviteUrl,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Invite link") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { clipboard.setText(AnnotatedString(inviteUrl)) },
                        enabled = !busy,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Copy link")
                    }
                    FilledTonalButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, playlistName)
                                putExtra(Intent.EXTRA_TEXT, inviteUrl)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share invite link"))
                        },
                        enabled = !busy,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Share")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onResetInviteLink,
                        enabled = !busy,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Reset link")
                    }
                    Button(
                        onClick = onEndCollaboration,
                        enabled = !busy,
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.errorContainer,
                            contentColor = scheme.onErrorContainer,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Stop")
                    }
                }
            } else {
                Button(
                    onClick = { onStartCollaboration(requireApproval) },
                    enabled = !busy && playlistId.isNotBlank(),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (busy) {
                        ExpressiveLoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            color = scheme.onPrimary,
                        )
                    } else {
                        Text("Start collaboration")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onResetInviteLink,
                        enabled = !busy && playlistId.isNotBlank(),
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Get invite link")
                    }
                    OutlinedButton(
                        onClick = onLeaveCollaboration,
                        enabled = !busy && playlistId.isNotBlank(),
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Leave")
                    }
                }
            }

            OutlinedTextField(
                value = joinLinkInput,
                onValueChange = { joinLinkInput = it },
                label = { Text("Join via invite link") },
                placeholder = { Text("https://music.apple.com/...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(
                onClick = { onJoinCollaboration(joinLinkInput.trim()) },
                enabled = !busy && joinLinkInput.trim().isNotEmpty(),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Join collaborative playlist")
            }
        }
    }
}
