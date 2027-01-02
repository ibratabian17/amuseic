package com.amuseic.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.ConcertLocationUi
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.RoutePageUi
import com.amuseic.app.bridge.ShelfUi
import com.amuseic.app.bridge.SocialProfileEditorUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.AnimatedArtworkVideo
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveActionPill
import com.amuseic.app.ui.components.ExpressiveSwitch
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.components.ExpressiveMorphIconButton
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.components.ImageCropDialog
import com.amuseic.app.ui.components.PLAYLIST_COVER_SLIDES
import com.amuseic.app.ui.components.PlaylistCoverPresetArtwork
import com.amuseic.app.ui.components.ShelfSection
import com.amuseic.app.ui.components.derivePlaylistCoverPalette
import com.amuseic.app.ui.theme.AmuseicColorMath
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalReducedMotion

@Composable
internal fun EditPlaylistDialog(
    initialName: String,
    initialDescription: String,
    initialIsPublic: Boolean,
    initialArtworkUrl: String,
    initialBgColor: String,
    initialKeyColor: String,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        description: String,
        isPublic: Boolean,
        pickedArtworkUri: Uri?,
        selectedPresetId: Int?,
        selectedPaletteJson: String?,
    ) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var name by remember(initialName) { mutableStateOf(initialName) }
    var description by remember(initialDescription) { mutableStateOf(initialDescription) }
    var isPublic by remember(initialIsPublic) { mutableStateOf(initialIsPublic) }
    var selectedSlideIdx by remember(initialArtworkUrl) { mutableStateOf(0) }
    var rawPickedArtworkUri by remember(initialArtworkUrl) { mutableStateOf<Uri?>(null) }
    var croppedArtworkUri by remember(initialArtworkUrl) { mutableStateOf<Uri?>(null) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }

    val palette = remember(initialBgColor, initialKeyColor) {
        derivePlaylistCoverPalette(initialBgColor, initialKeyColor)
    }
    val currentSlide = PLAYLIST_COVER_SLIDES.getOrElse(selectedSlideIdx) { PLAYLIST_COVER_SLIDES.first() }

    val artworkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            rawPickedArtworkUri = uri
            pendingCropUri = uri
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "Edit Playlist",
                fontWeight = FontWeight.ExtraBold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colorScheme.surfaceContainer)
                        .clickable {
                            if (currentSlide.isPhoto) {
                                artworkPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (currentSlide.isPhoto) {
                        val previewModel: Any? = croppedArtworkUri ?: initialArtworkUrl.takeIf { it.isNotBlank() }
                        if (previewModel != null) {
                            AsyncImage(
                                model = previewModel,
                                contentDescription = "Playlist artwork",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = AmuseicIcons.Playlists,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    } else {
                        PlaylistCoverPresetArtwork(
                            slide = currentSlide,
                            palette = palette,
                            title = name.ifBlank { "Playlist" },
                            showTitle = true,
                            titleFontSize = 18.sp,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                if (currentSlide.isPhoto) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                artworkPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            shape = CircleShape,
                        ) {
                            Text(
                                text = if (croppedArtworkUri != null) "Change Photo" else "Choose Photo",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (rawPickedArtworkUri != null) {
                            OutlinedButton(
                                onClick = { pendingCropUri = rawPickedArtworkUri },
                                shape = CircleShape,
                            ) {
                                Text("Crop", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Cover Style: ${currentSlide.label}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary,
                    )
                }

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    itemsIndexed(
                        items = PLAYLIST_COVER_SLIDES,
                        key = { _, slide -> slide.id },
                        contentType = { _, slide -> if (slide.isPhoto) "cover_photo" else "cover_preset" },
                    ) { idx, slide ->
                        val selected = idx == selectedSlideIdx
                        Surface(
                            onClick = { selectedSlideIdx = idx },
                            shape = RoundedCornerShape(14.dp),
                            color = colorScheme.surfaceContainer,
                            border = if (selected) BorderStroke(2.5.dp, colorScheme.primary) else null,
                            modifier = Modifier.size(56.dp),
                        ) {
                            if (slide.isPhoto) {
                                val thumbModel: Any? = croppedArtworkUri ?: initialArtworkUrl.takeIf { it.isNotBlank() }
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    if (thumbModel != null) {
                                        AsyncImage(
                                            model = thumbModel,
                                            contentDescription = "Custom photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = AmuseicIcons.Photo,
                                            contentDescription = "Photo",
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            } else {
                                PlaylistCoverPresetArtwork(
                                    slide = slide,
                                    palette = palette,
                                    title = "",
                                    showTitle = false,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Public Playlist",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        ExpressiveSwitch(
                            checked = isPublic,
                            onCheckedChange = { isPublic = it },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val presetId = if (!currentSlide.isPhoto) currentSlide.id else null
                    val paletteJson = if (!currentSlide.isPhoto) palette.toPaletteJson(currentSlide.textColorHex) else null
                    onSave(name, description, isPublic, croppedArtworkUri, presetId, paletteJson)
                },
                enabled = name.isNotBlank(),
                shape = CircleShape,
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(amuseicString(R.string.ase_web_music_cancel))
            }
        },
    )

    val cropTarget = pendingCropUri
    if (cropTarget != null) {
        ImageCropDialog(
            sourceUri = cropTarget,
            title = "Crop Playlist Artwork",
            isCircular = false,
            onDismiss = { pendingCropUri = null },
            onCropped = { cropped ->
                croppedArtworkUri = cropped
                selectedSlideIdx = 0
                pendingCropUri = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EditProfileSheet(
    editor: SocialProfileEditorUi?,
    loading: Boolean,
    saving: Boolean,
    errorMessage: String,
    fallbackName: String,
    fallbackHandle: String,
    fallbackAvatarUrl: String,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        handle: String,
        isPrivate: Boolean,
        hideListeningTo: Boolean,
        sharedPlaylistIds: List<String>,
        avatarMode: String,
        avatarUri: Uri?,
    ) -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    var name by remember(editor) { mutableStateOf(editor?.name?.ifBlank { fallbackName } ?: fallbackName) }
    var handle by remember(editor) { mutableStateOf(editor?.handle?.ifBlank { fallbackHandle } ?: fallbackHandle) }
    var isPrivate by remember(editor) { mutableStateOf(editor?.isPrivate ?: false) }
    var hideListeningTo by remember(editor) { mutableStateOf(editor?.hideListeningTo ?: false) }
    var sharedPlaylistIds by remember(editor) {
        mutableStateOf(
            editor?.shareablePlaylists?.filter { it.isPublic }?.map { it.id }?.toSet().orEmpty(),
        )
    }
    var avatarMode by remember(editor) { mutableStateOf("keep") }
    var rawAvatarUri by remember(editor) { mutableStateOf<Uri?>(null) }
    var pickedAvatarUri by remember(editor) { mutableStateOf<Uri?>(null) }
    var pendingAvatarCropUri by remember { mutableStateOf<Uri?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            rawAvatarUri = uri
            pendingAvatarCropUri = uri
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        containerColor = colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Edit Profile",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.systemPrimary,
                )
                TextButton(
                    onClick = onDismiss,
                    enabled = !saving,
                ) {
                    Text(amuseicString(R.string.ase_web_music_cancel))
                }
            }

            if (loading && editor == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveLoadingIndicator(
                        modifier = Modifier.size(44.dp),
                        contained = true,
                    )
                }
            } else {
                val previewModel: Any? = when (avatarMode) {
                    "upload" -> pickedAvatarUri
                    "remove" -> null
                    else -> (editor?.artworkUrl?.ifBlank { fallbackAvatarUrl } ?: fallbackAvatarUrl)
                        .takeIf { it.isNotBlank() }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(colorScheme.surfaceContainerHigh)
                            .clickable(enabled = !saving) {
                                avatarPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewModel != null) {
                            AsyncImage(
                                model = previewModel,
                                contentDescription = "Profile photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = AmuseicIcons.Account,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    avatarPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                enabled = !saving,
                                shape = CircleShape,
                            ) {
                                Text("Change photo", fontWeight = FontWeight.SemiBold)
                            }
                            if (rawAvatarUri != null && avatarMode == "upload") {
                                OutlinedButton(
                                    onClick = { pendingAvatarCropUri = rawAvatarUri },
                                    enabled = !saving,
                                    shape = CircleShape,
                                ) {
                                    Text("Crop", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (previewModel != null) {
                                TextButton(
                                    onClick = {
                                        rawAvatarUri = null
                                        pickedAvatarUri = null
                                        avatarMode = "remove"
                                    },
                                    enabled = !saving,
                                ) {
                                    Text("Remove", color = colorScheme.error)
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    enabled = !saving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it.trimStart('@') },
                    label = { Text("Username") },
                    prefix = { Text("@") },
                    singleLine = true,
                    enabled = !saving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                val suggested = editor?.suggestedHandles.orEmpty()
                if (suggested.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Suggested handles",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.systemSecondary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            suggested.take(5).forEach { suggestion ->
                                val clean = suggestion.trimStart('@')
                                Surface(
                                    onClick = { if (!saving) handle = clean },
                                    shape = CircleShape,
                                    color = colorScheme.surfaceContainerHigh,
                                ) {
                                    Text(
                                        text = "@$clean",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.systemPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Private Profile",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.systemPrimary,
                                )
                                Text(
                                    text = "Approve who can follow you",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.systemSecondary,
                                )
                            }
                            ExpressiveSwitch(
                                checked = isPrivate,
                                onCheckedChange = { isPrivate = it },
                                enabled = !saving,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Hide Listening To",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.systemPrimary,
                                )
                                Text(
                                    text = "Don't share recently played music on your profile",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.systemSecondary,
                                )
                            }
                            ExpressiveSwitch(
                                checked = hideListeningTo,
                                onCheckedChange = { hideListeningTo = it },
                                enabled = !saving,
                            )
                        }
                    }
                }

                val shareable = editor?.shareablePlaylists.orEmpty()
                if (shareable.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Playlists on Profile",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.systemPrimary,
                        )
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                shareable.forEach { pl ->
                                    val checked = pl.id in sharedPlaylistIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !saving) {
                                                sharedPlaylistIds = if (checked) {
                                                    sharedPlaylistIds - pl.id
                                                } else {
                                                    sharedPlaylistIds + pl.id
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        if (pl.artworkUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = pl.artworkUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(10.dp)),
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(colorScheme.surfaceContainerHigh),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = AmuseicIcons.Playlists,
                                                    contentDescription = null,
                                                    tint = colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pl.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.systemPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (pl.trackCount > 0) {
                                                Text(
                                                    text = "${pl.trackCount} songs",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.systemSecondary,
                                                )
                                            }
                                        }
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = {
                                                sharedPlaylistIds = if (it) {
                                                    sharedPlaylistIds + pl.id
                                                } else {
                                                    sharedPlaylistIds - pl.id
                                                }
                                            },
                                            enabled = !saving,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (errorMessage.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                Button(
                    onClick = {
                        onSave(
                            name,
                            handle,
                            isPrivate,
                            hideListeningTo,
                            sharedPlaylistIds.toList(),
                            avatarMode,
                            pickedAvatarUri,
                        )
                    },
                    enabled = !saving && name.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    if (saving) {
                        ExpressiveLoadingIndicator(
                            color = colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    val avatarCropTarget = pendingAvatarCropUri
    if (avatarCropTarget != null) {
        ImageCropDialog(
            sourceUri = avatarCropTarget,
            title = "Crop Profile Photo",
            isCircular = true,
            onDismiss = { pendingAvatarCropUri = null },
            onCropped = { cropped ->
                pickedAvatarUri = cropped
                avatarMode = "upload"
                pendingAvatarCropUri = null
            },
        )
    }
}

