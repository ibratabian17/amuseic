package com.amuseic.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.RoutePageUi
import com.amuseic.app.bridge.ShelfUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.parseHexColor

private val PagePadding = PaddingValues(top = 62.dp, bottom = 160.dp)
private val HorizontalGutter = 16.dp

@Composable
fun CatalogTabScreen(
    fallbackTitle: String,
    page: RoutePageUi?,
    loading: Boolean,
    error: String?,
    showSignInCard: Boolean,
    onRetry: () -> Unit,
    onSignInClick: () -> Unit,
    onItemClick: (LockupUi) -> Unit,
    onTrackClick: (TrackUi, List<TrackUi>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val cardFill = if (isDark) Color(0xFF262629) else Color(0xFFF5F5F7)
    val borderColor = if (isDark) Color(0x26FFFFFF) else Color(0x1A000000)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PagePadding,
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item {
            Text(
                text = page?.title?.ifBlank { fallbackTitle } ?: fallbackTitle,
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = HorizontalGutter),
            )
        }

        if (showSignInCard) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardFill,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HorizontalGutter),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = page?.editorialNotes?.ifBlank { "Sign in to Apple Music" }
                                ?: "Sign in to Apple Music",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (!page?.subtitle.isNullOrBlank()) {
                            Text(
                                text = page.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = onSignInClick,
                            shape = CircleShape,
                        ) {
                            Text("Sign In")
                        }
                    }
                }
            }
        }

        if (loading && (page == null || (page.shelves.isEmpty() && page.tracks.isEmpty()))) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                }
            }
        } else if (error != null && page == null) {
            item {
                ErrorState(message = error, onRetry = onRetry)
            }
        }

        if (page != null) {
            items(page.shelves, key = { it.id }) { shelf ->
                ShelfSection(shelf = shelf, onItemClick = onItemClick)
            }

            if (page.tracks.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                    ) {
                        page.tracks.forEachIndexed { idx, track ->
                            TrackRow(
                                track = track,
                                onClick = { onTrackClick(track, page.tracks) },
                            )
                            if (idx < page.tracks.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 60.dp),
                                    thickness = 0.5.dp,
                                    color = borderColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class LibraryCategory(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val LibraryCategories = listOf(
    LibraryCategory("/library/all-playlists", "Playlists", Icons.AutoMirrored.Rounded.PlaylistPlay),
    LibraryCategory("/library/artist/all", "Artists", Icons.Outlined.Person),
    LibraryCategory("/library/albums", "Albums", Icons.Outlined.Album),
    LibraryCategory("/library/songs", "Songs", Icons.Outlined.MusicNote),
    LibraryCategory("/library/made-for-you", "Made for You", Icons.Outlined.AutoAwesome),
    LibraryCategory("/library/downloaded", "Downloaded", Icons.Outlined.Download),
    LibraryCategory("/library/music-videos", "Music Videos", Icons.Outlined.OndemandVideo),
    LibraryCategory("/library/tv-and-movies", "TV & Movies", Icons.Outlined.Tv),
)

// Mirrors `LibraryPage.qml` (`isLibraryHub`).
@Composable
fun LibraryScreen(
    page: RoutePageUi?,
    onCategoryClick: (String) -> Unit,
    onNewPlaylistClick: () -> Unit,
    onItemClick: (LockupUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val dividerColor = if (isDark) Color(0x26FFFFFF) else Color(0x1A000000)
    val btnFill = if (isDark) Color(0x1AFFFFFF) else Color(0x0D000000)
    val recentItems = page?.shelves?.firstOrNull()?.items.orEmpty()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PagePadding,
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HorizontalGutter, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Library",
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Surface(
                    onClick = onNewPlaylistClick,
                    shape = CircleShape,
                    color = btnFill,
                    border = BorderStroke(1.dp, dividerColor),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New Playlist",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        items(LibraryCategories, key = { it.route }) { cat ->
            Column(modifier = Modifier.padding(horizontal = HorizontalGutter)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onCategoryClick(cat.route) }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = cat.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = cat.label,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(start = 40.dp),
                    thickness = 0.5.dp,
                    color = dividerColor,
                )
            }
        }

        if (recentItems.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = "Recently Added",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = HorizontalGutter),
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            items(recentItems.chunked(2)) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HorizontalGutter, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    for (item in pair) {
                        SquareArtworkTile(
                            item = item,
                            onClick = { onItemClick(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// Mirrors `SearchPage.qml` portrait layout: title, 44dp pill input, scope toggle, 2-col categories.
@Composable
fun SearchScreen(
    query: String,
    scope: String,
    page: RoutePageUi?,
    loading: Boolean,
    error: String?,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onScopeChange: (String) -> Unit,
    onRetry: () -> Unit,
    onItemClick: (LockupUi) -> Unit,
    onTrackClick: (TrackUi, List<TrackUi>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val inputFill = if (isDark) Color(0x1AFFFFFF) else Color(0x0F000000)
    val borderColor = if (isDark) Color(0x2EFFFFFF) else Color(0x1F000000)

    val categoryShelf = page?.shelves?.firstOrNull { it.kind == "category_grid" }
    val resultShelves = page?.shelves?.filter { it.kind != "category_grid" }.orEmpty()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PagePadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "Search",
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = HorizontalGutter),
            )
        }

        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = inputFill,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HorizontalGutter)
                    .height(44.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search",
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                fontSize = 15.sp,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 15.sp,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Surface(
                            onClick = { onQueryChange("") },
                            shape = CircleShape,
                            color = if (isDark) Color(0x33FFFFFF) else Color(0x22000000),
                            modifier = Modifier.size(22.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear",
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.padding(horizontal = HorizontalGutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScopePill(
                    label = "Apple Music",
                    active = scope == "apple_music",
                    onClick = { onScopeChange("apple_music") },
                )
                ScopePill(
                    label = "Your Library",
                    active = scope == "library",
                    onClick = { onScopeChange("library") },
                )
            }
        }

        if (loading && page == null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                }
            }
        } else if (error != null && page == null) {
            item { ErrorState(message = error, onRetry = onRetry) }
        }

        if (categoryShelf != null && query.isBlank()) {
            if (categoryShelf.title.isNotBlank()) {
                item {
                    Text(
                        text = categoryShelf.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = HorizontalGutter, vertical = 4.dp),
                    )
                }
            }
            items(categoryShelf.items.chunked(2)) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HorizontalGutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (cat in pair) {
                        CategoryCard(
                            item = cat,
                            onClick = { onItemClick(cat) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        items(resultShelves, key = { it.id }) { shelf ->
            ShelfSection(shelf = shelf, onItemClick = onItemClick)
        }

        if (page != null && page.tracks.isNotEmpty() && query.isNotBlank()) {
            item {
                Column(modifier = Modifier.padding(horizontal = HorizontalGutter)) {
                    page.tracks.forEachIndexed { idx, track ->
                        TrackRow(
                            track = track,
                            onClick = { onTrackClick(track, page.tracks) },
                        )
                        if (idx < page.tracks.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 60.dp),
                                thickness = 0.5.dp,
                                color = borderColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopePill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) {
            MaterialTheme.colorScheme.primary
        } else if (isDark) {
            Color(0xFF262629)
        } else {
            Color(0xFFECECF0)
        },
        contentColor = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun ShelfSection(
    shelf: ShelfUi,
    onItemClick: (LockupUi) -> Unit,
) {
    val isHero = shelf.kind.contains("hero", ignoreCase = true)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (shelf.title.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HorizontalGutter),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = shelf.title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = HorizontalGutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shelf.items, key = { "${shelf.id}-${it.id}-${it.title}" }) { item ->
                if (isHero) {
                    HeroArtworkCard(item = item, onClick = { onItemClick(item) })
                } else {
                    SquareArtworkTile(
                        item = item,
                        onClick = { onItemClick(item) },
                        modifier = Modifier.width(152.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroArtworkCard(
    item: LockupUi,
    onClick: () -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val placeholder = if (isDark) Color(0xFF262629) else Color(0xFFE9E9EE)
    Column(
        modifier = Modifier
            .width(248.dp)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AsyncImage(
            model = item.artworkUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(12.dp))
                .background(parseHexColor(item.bgColor, placeholder)),
        )
        Text(
            text = item.title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SquareArtworkTile(
    item: LockupUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val placeholder = if (isDark) Color(0xFF262629) else Color(0xFFE9E9EE)
    Column(
        modifier = modifier.clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        AsyncImage(
            model = item.artworkUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(parseHexColor(item.bgColor, placeholder)),
        )
        Text(
            text = item.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CategoryCard(
    item: LockupUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = parseHexColor(item.bgColor, Color(0xFF2C2C32))
    Box(
        modifier = modifier
            .aspectRatio(1f / 0.62f)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick),
    ) {
        if (item.artworkUrl.isNotBlank()) {
            AsyncImage(
                model = item.artworkUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                    ),
                ),
        )
        Text(
            text = item.title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp),
        )
    }
}

@Composable
private fun TrackRow(
    track: TrackUi,
    onClick: () -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val placeholder = if (isDark) Color(0xFF262629) else Color(0xFFE9E9EE)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = track.artworkUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(parseHexColor(track.bgColor, placeholder)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.artist.isNotBlank()) {
                Text(
                    text = track.artist,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HorizontalGutter, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onRetry, shape = CircleShape) {
            Text("Retry")
        }
    }
}
