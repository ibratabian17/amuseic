package com.amuseic.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.amuseic.app.R
import com.amuseic.app.bridge.AmuseicUiState
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.tv.TvAccountMoreDialog
import com.amuseic.app.tv.TvArtistBioDialog
import com.amuseic.app.tv.TvCastDialog
import com.amuseic.app.tv.TvFindFriendsDialog
import com.amuseic.app.tv.TvMaxPinsDialog
import com.amuseic.app.tv.TvMusicVideoPlayerOverlay
import com.amuseic.app.tv.TvPlaylistPickerDialog
import com.amuseic.app.tv.TvSignInDialog
import com.amuseic.app.tv.TvTrackOptionsDialog
import com.amuseic.app.ui.components.CastPickerSheet
import com.amuseic.app.ui.components.CollaborationSheet
import com.amuseic.app.ui.components.EditSongInfoDialog
import com.amuseic.app.ui.components.FindFriendsSheet
import com.amuseic.app.ui.components.LyricsSnippetDialog
import com.amuseic.app.ui.components.MoreSheet
import com.amuseic.app.ui.components.MoveToFolderDialog
import com.amuseic.app.ui.components.NewFolderDialog
import com.amuseic.app.ui.components.NewPlaylistDialog
import com.amuseic.app.ui.components.PlaylistAddSearchSheet
import com.amuseic.app.ui.components.PlaylistPickerSheet
import com.amuseic.app.ui.components.SignInSheet
import com.amuseic.app.ui.components.TrackActionSheet
import com.amuseic.app.ui.player.MusicVideoPlayerOverlay
import com.amuseic.app.ui.theme.LocalIsTv

@Composable
internal fun AppModalsHost(
    state: AmuseicUiState,
    viewModel: AmuseicViewModel,
    context: Context,
) {
    val isTv = LocalIsTv.current
    val nowPlaying = state.nowPlaying

    if (state.showMoreSheet) {
        if (isTv) {
            TvAccountMoreDialog(
                isAuthenticated = state.isAuthenticated,
                userDisplayName = state.userDisplayName,
                userHandle = state.userHandle,
                userAvatarUrl = state.userAvatarUrl,
                syncStage = state.syncStage,
                onDismiss = { viewModel.setMoreSheetVisible(false) },
                onOpenProfile = { viewModel.navigateTo("/profile/me") },
                onFindFriends = { viewModel.setFindFriendsSheetVisible(true) },
                onOpenSettings = { viewModel.navigateTo("/settings") },
                onRefresh = viewModel::refreshCurrentRoute,
                onSyncLibrary = viewModel::requestLibrarySync,
                onSignIn = { viewModel.setSignInSheetVisible(true) },
                onSignOut = viewModel::signOut,
            )
        } else {
            MoreSheet(
                isAuthenticated = state.isAuthenticated,
                userDisplayName = state.userDisplayName,
                userHandle = state.userHandle,
                userAvatarUrl = state.userAvatarUrl,
                syncStage = state.syncStage,
                onDismiss = { viewModel.setMoreSheetVisible(false) },
                onOpenProfileClick = { viewModel.navigateTo("/profile/me") },
                onFindFriendsClick = { viewModel.setFindFriendsSheetVisible(true) },
                onSignInClick = { viewModel.setSignInSheetVisible(true) },
                onSignOutClick = viewModel::signOut,
                onOpenSettingsClick = { viewModel.navigateTo("/settings") },
                onRefreshClick = viewModel::refreshCurrentRoute,
                onSyncLibraryClick = viewModel::requestLibrarySync,
            )
        }
    }

    if (state.showSignInSheet) {
        if (isTv) {
            TvSignInDialog(
                state = state,
                onDismiss = { viewModel.setSignInSheetVisible(false) },
                onSignInAppleAccount = viewModel::signInAppleAccount,
                onSubmit2fa = viewModel::submitAppleAccount2fa,
                onCancel2fa = viewModel::cancelAppleAccount2fa,
                onImportToken = viewModel::importUserToken,
            )
        } else {
            SignInSheet(
                busy = state.authBusy,
                needs2fa = state.authNeeds2fa,
                error = state.authError,
                onDismiss = { viewModel.setSignInSheetVisible(false) },
                onSignInAppleAccount = viewModel::signInAppleAccount,
                onSubmit2fa = viewModel::submitAppleAccount2fa,
                onCancel2fa = viewModel::cancelAppleAccount2fa,
                onImportUserToken = viewModel::importUserToken,
            )
        }
    }

    val menuTrack = state.selectedTrackMenu
    if (menuTrack != null) {
        val menuPlaylistId = state.selectedTrackMenuPlaylistId
        val isDownloaded = viewModel.isTrackDownloaded(menuTrack)
        if (isTv) {
            TvTrackOptionsDialog(
                track = menuTrack,
                isDownloaded = isDownloaded,
                onDismiss = viewModel::dismissTrackMenu,
                onPlayNow = { viewModel.playTrack(menuTrack) },
                onPlayNext = { viewModel.playNext(menuTrack) },
                onPlayLater = { viewModel.playLater(menuTrack) },
                onAddToPlaylist = {
                    if (state.isAuthenticated) viewModel.openPlaylistPicker(menuTrack)
                    else viewModel.setSignInSheetVisible(true)
                },
                onToggleFavorite = { viewModel.toggleFavorite(menuTrack.kind, menuTrack.id, menuTrack.isFavorited) },
                onToggleLibrary = {
                    if (menuTrack.inLibrary) viewModel.removeFromLibrary(menuTrack.kind, menuTrack.id)
                    else viewModel.addToLibrary(menuTrack.kind, menuTrack.id)
                },
                onToggleDownload = {
                    if (isDownloaded) {
                        val ids = listOfNotNull(
                            menuTrack.id.takeIf { it.isNotBlank() },
                            menuTrack.catalogId.takeIf { it.isNotBlank() },
                        ).distinct()
                        viewModel.removeOfflineDownloads(ids)
                    } else {
                        viewModel.downloadTracks(listOf(menuTrack))
                    }
                },
                onGoToAlbum = if (viewModel.canNavigateToAlbum(menuTrack)) {
                    {
                        viewModel.setPlayerExpanded(false)
                        viewModel.navigateToAlbum(menuTrack)
                    }
                } else {
                    null
                },
                onGoToArtist = if (viewModel.canNavigateToArtist(menuTrack)) {
                    {
                        viewModel.setPlayerExpanded(false)
                        viewModel.navigateToArtist(menuTrack)
                    }
                } else {
                    null
                },
                onViewCredits = menuTrack.id.takeIf { it.isNotBlank() }?.let { trackId ->
                    {
                        viewModel.setPlayerExpanded(false)
                        viewModel.navigateTo("/credits/$trackId")
                    }
                },
                onCreateStation = { viewModel.createStation(menuTrack.id, menuTrack.kind) },
                onSuggestLess = { viewModel.suggestLess(menuTrack.kind, menuTrack.id) },
            )
        } else {
            TrackActionSheet(
                track = menuTrack,
                isDownloaded = isDownloaded,
                onDismiss = viewModel::dismissTrackMenu,
                onPlayNext = { viewModel.playNext(menuTrack) },
                onPlayLater = { viewModel.playLater(menuTrack) },
                onCreateStation = { viewModel.createStation(menuTrack.id, menuTrack.kind) },
                onAddToPlaylist = {
                    if (state.isAuthenticated) {
                        viewModel.openPlaylistPicker(menuTrack)
                    } else {
                        viewModel.setSignInSheetVisible(true)
                    }
                },
                onDownload = { viewModel.downloadTracks(listOf(menuTrack)) },
                onRemoveDownload = {
                    val ids = listOfNotNull(
                        menuTrack.id.takeIf { it.isNotBlank() },
                        menuTrack.catalogId.takeIf { it.isNotBlank() },
                    ).distinct()
                    viewModel.removeOfflineDownloads(ids)
                },
                onRemoveFromPlaylist = menuPlaylistId?.let { pid ->
                    { viewModel.removeFromPlaylist(pid, listOf(menuTrack.id)) }
                },
                onToggleFavorite = {
                    viewModel.toggleFavorite(menuTrack.kind, menuTrack.id, menuTrack.isFavorited)
                },
                onSuggestLess = {
                    viewModel.suggestLess(menuTrack.kind, menuTrack.id)
                },
                onAddToLibrary = { viewModel.addToLibrary(menuTrack.kind, menuTrack.id) },
                onRemoveFromLibrary = { viewModel.removeFromLibrary(menuTrack.kind, menuTrack.id) },
                onGoToAlbum = if (viewModel.canNavigateToAlbum(menuTrack)) {
                    { viewModel.navigateToAlbum(menuTrack) }
                } else {
                    null
                },
                onGoToArtist = if (viewModel.canNavigateToArtist(menuTrack)) {
                    { viewModel.navigateToArtist(menuTrack) }
                } else {
                    null
                },
                onViewCredits = menuTrack.id.takeIf { it.isNotBlank() }?.let { trackId ->
                    {
                        viewModel.setPlayerExpanded(false)
                        viewModel.navigateTo("/credits/$trackId")
                    }
                },
                onEditSongInfo = if (state.isAuthenticated && menuTrack.id.isNotBlank()) {
                    { viewModel.openEditSongInfo(menuTrack) }
                } else {
                    null
                },
                onShare = menuTrack.shareUrl.takeIf { it.isNotBlank() }?.let { url ->
                    { shareUrl(context, menuTrack.title, url) }
                },
            )
        }
    }

    if (state.showCastSheet) {
        if (isTv) {
            TvCastDialog(
                cast = state.cast,
                onScan = viewModel::scanCastDevices,
                onConnect = viewModel::connectCastDevice,
                onDisconnect = viewModel::disconnectCast,
                onSetVolume = viewModel::setCastVolume,
                onDismiss = { viewModel.setCastSheetVisible(false) },
            )
        } else {
            CastPickerSheet(
                cast = state.cast,
                castTvVisuals = state.settings.castTvVisuals,
                castTvPreset = state.settings.castTvPreset,
                castTvBitrateKbps = state.settings.castTvBitrateKbps,
                onUpdateCastTvSettings = { visuals, preset, bitrate ->
                    viewModel.updateSettings(
                        castTvVisuals = visuals,
                        castTvPreset = preset,
                        castTvBitrateKbps = bitrate,
                    )
                },
                onDismiss = { viewModel.setCastSheetVisible(false) },
                onScan = viewModel::scanCastDevices,
                onConnectDevice = viewModel::connectCastDevice,
                onConnectManual = viewModel::connectCastManual,
                onDisconnect = viewModel::disconnectCast,
                onSetVolume = viewModel::setCastVolume,
            )
        }
    }

    if (state.showEditSongDialog) {
        EditSongInfoDialog(
            tags = state.editSongTags,
            loading = state.editSongTagsLoading,
            saving = state.editSongTagsSaving,
            error = state.editSongTagsError,
            customLyrics = state.editSongCustomLyrics,
            customLyricsLoading = state.editSongCustomLyricsLoading,
            customLyricsSaving = state.editSongCustomLyricsSaving,
            artworkUploading = state.editSongArtworkUploading,
            onLoadCustomLyrics = { viewModel.loadSongCustomLyrics() },
            onSaveCustomLyrics = viewModel::saveSongCustomLyrics,
            onUploadArtwork = viewModel::uploadSongArtwork,
            onDismiss = viewModel::dismissEditSongInfo,
            onSave = viewModel::saveSongTags,
        )
    }

    if (state.songUploadErrors.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSongUploadErrors,
            title = { Text(amuseicString(R.string.amuseic_songupload_error)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    state.songUploadErrors.forEach { error ->
                        Text("${error.file}: ${amuseicString(songUploadErrorText(error.key))}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissSongUploadErrors) {
                    Text(amuseicString(R.string.ase_web_music_ok))
                }
            },
        )
    }

    if (state.showLyricsSnippetDialog && nowPlaying != null) {
        LyricsSnippetDialog(
            nowPlaying = nowPlaying,
            snippet = state.lyricsSnippet,
            onFetchSnippet = viewModel::fetchLyricsSnippet,
            onDismiss = viewModel::dismissLyricsSnippet,
        )
    }

    if (state.showPlaylistAddSearchSheet && state.playlistAddSearchPlaylistId.isNotBlank()) {
        PlaylistAddSearchSheet(
            playlistId = state.playlistAddSearchPlaylistId,
            playlistName = state.playlistAddSearchPlaylistName,
            query = state.playlistAddSearchQuery,
            loading = state.playlistAddSearchLoading,
            results = state.playlistAddSearchResults,
            onQueryChange = viewModel::searchPlaylistAddTracks,
            onAddTrack = viewModel::addToPlaylist,
            onDismiss = viewModel::dismissPlaylistAddSearch,
        )
    }

    if (state.showMoveToFolderDialog && state.moveToFolderPlaylistId.isNotBlank()) {
        val folderItems = remember(state.pages["/library/all-playlists"], state.pages["/library"]) {
            (
                state.pages["/library/all-playlists"]?.shelves.orEmpty() +
                    state.pages["/library"]?.shelves.orEmpty()
                )
                .flatMap { it.items }
                .filter { it.isFolder || it.kind.contains("folder", ignoreCase = true) }
                .distinctBy { it.id }
                .map { it.id to it.title }
        }
        MoveToFolderDialog(
            playlistId = state.moveToFolderPlaylistId,
            playlistName = state.moveToFolderPlaylistName,
            folders = folderItems,
            onMoveToFolder = { pid, fid ->
                viewModel.movePlaylistToFolder(pid, fid)
                viewModel.dismissMovePlaylistToFolder()
            },
            onDismiss = viewModel::dismissMovePlaylistToFolder,
        )
    }

    if (nowPlaying != null && (nowPlaying.videoUrl.isNotBlank() || (nowPlaying.isVideo && nowPlaying.isLoading))) {
        if (isTv) {
            TvMusicVideoPlayerOverlay(
                nowPlaying = nowPlaying,
                ccLanguage = state.settings.videoCcLanguage,
                onSelectCcLanguage = { lang -> viewModel.updateSettings(videoCcLanguage = lang) },
                onSyncProgress = viewModel::syncVideoProgress,
                onSyncPlaying = viewModel::syncVideoPlaying,
                onVideoEnded = viewModel::reportVideoEnded,
                onPrevious = viewModel::previousTrack,
                onNext = viewModel::nextTrack,
                onRetry = { viewModel.playTrack(nowPlaying.track, state.queue) },
                onClose = viewModel::closeVideo,
            )
        } else {
            MusicVideoPlayerOverlay(
                nowPlaying = nowPlaying,
                ccLanguage = state.settings.videoCcLanguage,
                onSelectCcLanguage = { lang -> viewModel.updateSettings(videoCcLanguage = lang) },
                onSyncProgress = viewModel::syncVideoProgress,
                onSyncPlaying = viewModel::syncVideoPlaying,
                onVideoEnded = viewModel::reportVideoEnded,
                onPrevious = viewModel::previousTrack,
                onNext = viewModel::nextTrack,
                onRetry = { viewModel.playTrack(nowPlaying.track, state.queue) },
                onClose = viewModel::closeVideo,
            )
        }
    }

    val pickerTrack = state.playlistPickerTrack
    if (pickerTrack != null) {
        val playlistsPage = state.pages["/library/all-playlists"]
        val playlists = playlistsPage?.shelves?.flatMap { it.items }.orEmpty()
        if (isTv) {
            TvPlaylistPickerDialog(
                playlists = playlists,
                loading = state.loadingRoutes.contains("/library/all-playlists"),
                onSelectPlaylist = { playlistId -> viewModel.addToPlaylist(playlistId, pickerTrack) },
                onDismiss = viewModel::dismissPlaylistPicker,
            )
        } else {
            PlaylistPickerSheet(
                playlists = playlists,
                loading = state.loadingRoutes.contains("/library/all-playlists"),
                onDismiss = viewModel::dismissPlaylistPicker,
                onNewPlaylistClick = { viewModel.setNewPlaylistDialogVisible(true) },
                onSelectPlaylist = { playlistId ->
                    viewModel.addToPlaylist(playlistId, pickerTrack)
                },
            )
        }
    }

    if (state.showNewPlaylistDialog) {
        NewPlaylistDialog(
            onDismiss = { viewModel.setNewPlaylistDialogVisible(false) },
            onCreate = viewModel::createPlaylist,
        )
    }

    if (state.showNewFolderDialog) {
        NewFolderDialog(
            onDismiss = { viewModel.setNewFolderDialogVisible(false) },
            onCreate = viewModel::createPlaylistFolder,
        )
    }

    if (state.showFindFriendsSheet) {
        if (isTv) {
            TvFindFriendsDialog(
                query = state.socialSearchQuery,
                results = state.socialSearchResults,
                loading = state.socialSearchLoading,
                onQueryChange = viewModel::searchSocialProfiles,
                onOpenProfile = { profile ->
                    viewModel.setFindFriendsSheetVisible(false)
                    viewModel.navigateTo("/profile/${profile.id}")
                },
                onToggleFollow = { profile ->
                    if (profile.isFollowing) viewModel.unfollowProfile(profile.id)
                    else viewModel.followProfile(profile.id)
                },
                onDismiss = { viewModel.setFindFriendsSheetVisible(false) },
            )
        } else {
            FindFriendsSheet(
                query = state.socialSearchQuery,
                results = state.socialSearchResults,
                loading = state.socialSearchLoading,
                onQueryChange = viewModel::searchSocialProfiles,
                onProfileClick = { profile ->
                    viewModel.setFindFriendsSheetVisible(false)
                    viewModel.navigateTo("/profile/${profile.id}")
                },
                onFollowToggle = { profile ->
                    if (profile.isFollowing) {
                        viewModel.unfollowProfile(profile.id)
                    } else {
                        viewModel.followProfile(profile.id)
                    }
                },
                onDismiss = { viewModel.setFindFriendsSheetVisible(false) },
            )
        }
    }

    val collabId = state.collabSheetPlaylistId
    if (collabId != null) {
        CollaborationSheet(
            playlistId = collabId,
            playlistName = state.collabSheetPlaylistName,
            inviteUrl = state.collabInviteUrl,
            busy = state.collabBusy,
            error = state.collabError,
            onStartCollaboration = { requireApproval ->
                viewModel.startPlaylistCollaboration(collabId, state.collabSheetPlaylistName, requireApproval)
            },
            onEndCollaboration = {
                viewModel.endPlaylistCollaboration(collabId, state.collabSheetPlaylistName)
            },
            onLeaveCollaboration = {
                viewModel.leavePlaylistCollaboration(collabId)
            },
            onJoinCollaboration = { inviteUrl ->
                viewModel.joinPlaylistCollaboration(collabId, inviteUrl)
            },
            onChangeInviteType = { requireApproval ->
                viewModel.changePlaylistInviteType(collabId, state.collabSheetPlaylistName, requireApproval)
            },
            onResetInviteLink = {
                viewModel.resetPlaylistInviteLink(collabId)
            },
            onDismiss = viewModel::closeCollaborationSheet,
        )
    }

    if (state.showMaxPinsDialog) {
        if (isTv) {
            TvMaxPinsDialog(onDismiss = viewModel::dismissMaxPinsDialog)
        } else {
            AlertDialog(
                onDismissRequest = viewModel::dismissMaxPinsDialog,
                title = { Text("Maximum Pins Reached") },
                text = { Text("You can pin up to 6 items in your library. Unpin an existing item before pinning a new one.") },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissMaxPinsDialog) {
                        Text("OK")
                    }
                },
            )
        }
    }

    val bioTitle = state.artistBioModalTitle
    val bioBody = state.artistBioModalBody
    if (bioTitle.isNotBlank() || bioBody.isNotBlank()) {
        if (isTv) {
            TvArtistBioDialog(
                title = bioTitle.ifBlank { "About" },
                body = bioBody,
                onDismiss = viewModel::dismissArtistBio,
            )
        } else {
            AlertDialog(
                onDismissRequest = viewModel::dismissArtistBio,
                title = { Text(bioTitle.ifBlank { "About" }) },
                text = { Text(bioBody) },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissArtistBio) {
                        Text("Close")
                    }
                },
            )
        }
    }
}

private fun songUploadErrorText(key: String): Int = when (key) {
    "Amuseic.SongUpload.Unsupported" -> R.string.amuseic_songupload_unsupported
    "Amuseic.SongUpload.TooLarge" -> R.string.amuseic_songupload_toolarge
    "Amuseic.SongUpload.Unreadable" -> R.string.amuseic_songupload_unreadable
    "Amuseic.SongUpload.CoverFailed" -> R.string.amuseic_songupload_coverfailed
    "Amuseic.SongUpload.Failed" -> R.string.amuseic_songupload_failed
    else -> error("unknown song upload error $key")
}
