package com.amuseic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.ShelfUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.parseHexColor
import com.amuseic.app.bridge.resizedArtworkUrl
import com.amuseic.app.ui.screens.ExplicitBadge
import com.amuseic.app.ui.screens.HorizontalGutter
import com.amuseic.app.ui.screens.TrackRow
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalIsTv
import com.amuseic.app.ui.theme.adaptiveGridColumns
import com.amuseic.app.ui.theme.tvFocusHighlight

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShelfSection(
    shelf: ShelfUi,
    currentTrackId: String?,
    onItemClick: (LockupUi) -> Unit,
    onSeeAllClick: (String) -> Unit,
    onTrackClick: (TrackUi, List<TrackUi>) -> Unit,
    onTrackMoreClick: (TrackUi) -> Unit,
    ambientIsDark: Boolean? = null,
    onPlayStation: ((LockupUi) -> Unit)? = null,
    animatedArt: Boolean = true,
    reducedMotion: Boolean = false,
    hideHeader: Boolean = false,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val primaryText = when (ambientIsDark) {
        true -> Color(0xFFFFFFFF)
        false -> Color(0xFF000000)
        null -> colorScheme.onSurface
    }
    val secondaryText = when (ambientIsDark) {
        true -> Color(0xB8EBEBF5)
        false -> Color(0xA63C3C43)
        null -> colorScheme.onSurfaceVariant
    }
    val cardContainerColor = when (ambientIsDark) {
        true -> Color.White.copy(alpha = 0.10f)
        false -> Color.Black.copy(alpha = 0.06f)
        null -> colorScheme.surfaceContainer
    }
    val badgeContainerColor = when (ambientIsDark) {
        true -> Color.White.copy(alpha = 0.14f)
        false -> Color.Black.copy(alpha = 0.08f)
        null -> colorScheme.surfaceContainerHigh
    }
    val canSeeAll = shelf.seeAllRoute.isNotBlank() && !shelf.hideChevron

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!hideHeader && (shelf.title.isNotBlank() || shelf.headerEyebrow.isNotBlank())) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HorizontalGutter)
                    .let { mod ->
                        if (canSeeAll) {
                            mod
                                .tvFocusHighlight(MaterialTheme.shapes.medium, focusedScale = 1.015f)
                                .heightIn(min = 48.dp)
                                .clickable { onSeeAllClick(shelf.seeAllRoute) }
                        } else {
                            mod
                        }
                    },
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                if (shelf.headerEyebrow.isNotBlank()) {
                    Text(
                        text = shelf.headerEyebrow.uppercase(),
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = if (ambientIsDark == null) colorScheme.primary else secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (shelf.title.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = shelf.title,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (canSeeAll) {
                            Surface(
                                shape = CircleShape,
                                color = badgeContainerColor,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = AmuseicIcons.ChevronRight,
                                        contentDescription = "See all",
                                        tint = primaryText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val k = shelf.kind.lowercase()
        when {
            k == "latest_release" -> LatestReleaseShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                cardContainerColor = cardContainerColor,
                badgeContainerColor = badgeContainerColor,
                onItemClick = onItemClick,
            )
            k == "credit_category" -> CreditCategoryShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                cardContainerColor = cardContainerColor,
                onItemClick = onItemClick,
            )
            k == "concert_poster" -> ConcertPosterShelf(
                items = shelf.items,
                onItemClick = onItemClick,
            )
            k == "concert_list" -> ConcertListShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                cardContainerColor = cardContainerColor,
                onItemClick = onItemClick,
            )
            k == "concert_setlist" || k == "suggested_songs" -> StackedTrackShelf(
                tracks = shelf.tracks,
                currentTrackId = currentTrackId,
                onTrackClick = { t -> onTrackClick(t, shelf.tracks) },
                onTrackMoreClick = onTrackMoreClick,
                ambientIsDark = ambientIsDark,
            )
            k == "song_grid" || (shelf.tracks.isNotEmpty() && shelf.items.isEmpty()) -> {
                SongGridShelf(
                    tracks = shelf.tracks,
                    currentTrackId = currentTrackId,
                    onTrackClick = { t -> onTrackClick(t, shelf.tracks) },
                    onTrackMoreClick = onTrackMoreClick,
                    ambientIsDark = ambientIsDark,
                )
            }
            k == "hero" -> HeroShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                onItemClick = onItemClick,
                animatedArt = animatedArt,
                reducedMotion = reducedMotion,
            )
            k == "powerswoosh" -> PowerSwooshShelf(
                items = shelf.items,
                onItemClick = onItemClick,
                animatedArt = animatedArt,
                reducedMotion = reducedMotion,
            )
            k == "circle_lockup" -> CircleLockupShelf(
                items = shelf.items,
                primaryText = primaryText,
                onItemClick = onItemClick,
            )
            k == "brick" -> BrickShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                onItemClick = onItemClick,
                onPlayStation = onPlayStation,
            )
            k == "two_row_lockup" -> TwoRowLockupShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                onItemClick = onItemClick,
                onPlayStation = onPlayStation,
            )
            k == "top_search_lockup" -> TopSearchLockupShelf(
                items = shelf.items,
                onItemClick = onItemClick,
            )
            k == "link_list" -> MoreToExploreShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                cardContainerColor = cardContainerColor,
                onItemClick = onItemClick,
            )
            k == "grid" -> VerticalGridShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                onItemClick = onItemClick,
                onPlayStation = onPlayStation,
            )
            else -> DefaultLockupShelf(
                items = shelf.items,
                primaryText = primaryText,
                secondaryText = secondaryText,
                onItemClick = onItemClick,
                onPlayStation = onPlayStation,
            )
        }
    }
}

private fun isCircularLockupKind(kind: String): Boolean =
    kind == "artists" || kind == "library-artists" || kind == "social-profiles"

private fun invokeLockupClick(
    item: LockupUi,
    onItemClick: (LockupUi) -> Unit,
    onPlayStation: ((LockupUi) -> Unit)?,
) {
    if (item.kind == "stations" && onPlayStation != null && item.id.isNotBlank()) {
        onPlayStation(item)
    } else {
        onItemClick(item)
    }
}

@Composable
private fun LatestReleaseShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    cardContainerColor: Color,
    badgeContainerColor: Color,
    onItemClick: (LockupUi) -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val item = items.firstOrNull() ?: return
    Surface(
        onClick = { onItemClick(item) },
        shape = MaterialTheme.shapes.largeIncreased,
        color = cardContainerColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HorizontalGutter)
            .tvFocusHighlight(MaterialTheme.shapes.largeIncreased, focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AsyncImage(
                model = resizedArtworkUrl(item.artworkUrl, 320),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(104.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (item.eyebrow.isNotBlank()) {
                    Text(
                        text = item.eyebrow.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isExplicit) ExplicitBadge()
                }
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Surface(
                shape = CircleShape,
                color = badgeContainerColor,
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AmuseicIcons.ChevronRight,
                        contentDescription = null,
                        tint = primaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CreditCategoryShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    cardContainerColor: Color,
    onItemClick: (LockupUi) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HorizontalGutter),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items.forEachIndexed { idx, item ->
            val clickable = item.routePath.isNotBlank()
            ExpressiveSegmentedCard(
                index = idx,
                count = items.size,
                onClick = if (clickable) ({ onItemClick(item) }) else null,
                containerColor = cardContainerColor,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = secondaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (clickable) {
                        Icon(
                            imageVector = AmuseicIcons.ChevronRight,
                            contentDescription = null,
                            tint = secondaryText,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConcertPosterShelf(
    items: List<LockupUi>,
    onItemClick: (LockupUi) -> Unit,
) {
    val colors = LocalAmuseicColors.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = HorizontalGutter),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(items, key = { idx, it -> "${it.id}-${it.title}-$idx" }, contentType = { _, _ -> "concert_card" }) { _, item ->
            val bg = parseHexColor(item.bgColor, Color(0xFF1C1C1E))
            val imageUrl = item.heroArtworkUrl.ifBlank { item.artworkUrl }
            val (month, day) = parseConcertMonthDay(item)
            val dateLine = formatConcertDateLine(item.concertStartIso)
            val shape = RoundedCornerShape(24.dp)

            Box(
                modifier = Modifier
                    .width(234.dp)
                    .height(314.dp)
                    .tvFocusHighlight(shape)
                    .clip(shape)
                    .background(bg)
                    .clickable { onItemClick(item) },
            ) {
                if (imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.56f)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.45f to bg.copy(alpha = 0.85f),
                                1.0f to bg.copy(alpha = 0.96f),
                            ),
                        ),
                )
                if (month.isNotEmpty() || day.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.96f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp)
                            .width(42.dp)
                            .height(44.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            if (month.isNotEmpty()) {
                                Text(
                                    text = month,
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = colors.accent,
                                )
                            }
                            if (day.isNotEmpty()) {
                                Text(
                                    text = day,
                                    fontSize = 17.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF1C1C1E),
                                )
                            }
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (dateLine.isNotEmpty()) {
                        Text(
                            text = dateLine,
                            color = Color.White.copy(alpha = 0.74f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConcertListShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    cardContainerColor: Color,
    onItemClick: (LockupUi) -> Unit,
) {
    val colors = LocalAmuseicColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HorizontalGutter),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items.forEachIndexed { idx, item ->
            val (month, day) = parseConcertMonthDay(item)
            val dateLine = formatConcertDateLine(item.concertStartIso)
            ExpressiveSegmentedCard(
                index = idx,
                count = items.size,
                onClick = { onItemClick(item) },
                containerColor = cardContainerColor,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(modifier = Modifier.size(54.dp)) {
                        AsyncImage(
                            model = resizedArtworkUrl(item.artworkUrl, 192),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
                        )
                        if (month.isNotEmpty() || day.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = Color.White.copy(alpha = 0.96f),
                                shadowElevation = 1.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(24.dp),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    if (month.isNotEmpty()) {
                                        Text(
                                            text = month,
                                            fontSize = 6.sp,
                                            lineHeight = 7.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = colors.accent,
                                        )
                                    }
                                    if (day.isNotEmpty()) {
                                        Text(
                                            text = day,
                                            fontSize = 10.sp,
                                            lineHeight = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF1C1C1E),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (dateLine.isNotEmpty()) {
                            Text(
                                text = dateLine,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = AmuseicIcons.ChevronRight,
                        contentDescription = null,
                        tint = secondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

private fun parseConcertMonthDay(item: LockupUi): Pair<String, String> {
    if (item.eyebrow.contains("|")) {
        val parts = item.eyebrow.split("|", limit = 2)
        val m = parts.getOrNull(0)?.trim().orEmpty()
        val d = parts.getOrNull(1)?.trim().orEmpty()
        if (m.isNotEmpty() || d.isNotEmpty()) return m to d
    }
    val iso = item.concertStartIso
    if (iso.length >= 10) {
        val monthIdx = iso.substring(5, 7).toIntOrNull()
        val day = iso.substring(8, 10).trimStart('0')
        val months = arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
        if (monthIdx != null && monthIdx in 1..12) {
            return months[monthIdx - 1] to day
        }
    }
    return "" to ""
}

private fun formatConcertDateLine(iso: String): String {
    if (iso.length < 10) return ""
    val year = iso.substring(0, 4)
    val monthIdx = iso.substring(5, 7).toIntOrNull() ?: return ""
    val day = iso.substring(8, 10).trimStart('0')
    val months = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val m = months.getOrNull(monthIdx - 1) ?: return ""
    return "$m $day, $year"
}

@Composable
private fun StackedTrackShelf(
    tracks: List<TrackUi>,
    currentTrackId: String?,
    onTrackClick: (TrackUi) -> Unit,
    onTrackMoreClick: (TrackUi) -> Unit,
    ambientIsDark: Boolean?,
) {
    Column(
        modifier = Modifier.padding(horizontal = HorizontalGutter),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tracks.forEach { track ->
            TrackRow(
                track = track,
                isCurrent = track.id == currentTrackId,
                showDuration = true,
                ambientIsDark = ambientIsDark,
                onClick = { onTrackClick(track) },
                onMoreClick = { onTrackMoreClick(track) },
            )
        }
    }
}

@Composable
private fun HeroShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    onItemClick: (LockupUi) -> Unit,
    animatedArt: Boolean = true,
    reducedMotion: Boolean = false,
) {
    val isTv = LocalIsTv.current
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val heroShape = MaterialTheme.shapes.extraLarge

    @Composable
    fun HeroCardBody(item: LockupUi, cardModifier: Modifier, artClipModifier: Modifier) {
        val aspect = if (item.aspectRatio == "super_hero_wide") 22f / 9f else 68f / 39f
        val imageUrl = item.heroArtworkUrl.ifBlank { item.artworkUrl }
        val hasOverlayGradient = item.showLegibilityGradient || item.description.isNotBlank()
        val showThumb = item.artworkUrl.isNotBlank() && item.heroArtworkUrl.isNotBlank()
        Column(
            modifier = cardModifier
                .tvFocusHighlight(heroShape, focusedScale = 1.03f)
                .clickable { onItemClick(item) },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (item.eyebrow.isNotBlank()) {
                Text(
                    text = item.eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .then(artClipModifier)
                    .background(parseHexColor(item.bgColor, colorScheme.surfaceContainerHigh)),
            ) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    val heroVideoUrl = item.videoUrl.ifBlank { item.videoUrlMobile }
                    if (animatedArt && !reducedMotion && heroVideoUrl.isNotBlank()) {
                        AnimatedArtworkVideo(
                            videoUrl = heroVideoUrl,
                            isPlaying = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (hasOverlayGradient) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(96.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color(0xC8000000)),
                                    ),
                                ),
                        )
                    }
                    if (item.description.isNotBlank() || showThumb) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (item.description.isNotBlank()) {
                                Text(
                                    text = item.description,
                                    color = Color.White.copy(alpha = 0.94f),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            if (showThumb) {
                                AsyncImage(
                                    model = resizedArtworkUrl(item.artworkUrl, 192),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
                                )
                            }
                        }
                    }
                }
            }
        }

    if (isTv) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = HorizontalGutter),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { "${it.id}-${it.title}" }, contentType = { "hero_card" }) { item ->
                HeroCardBody(
                    item = item,
                    cardModifier = Modifier.width(340.dp),
                    artClipModifier = Modifier.clip(heroShape),
                )
            }
        }
    } else {
        val carouselState = rememberCarouselState { items.size }
        @OptIn(ExperimentalMaterial3Api::class)
        HorizontalUncontainedCarousel(
            state = carouselState,
            itemWidth = 316.dp,
            modifier = Modifier.fillMaxWidth(),
            itemSpacing = 12.dp,
            contentPadding = PaddingValues(horizontal = HorizontalGutter),
        ) { index ->
            HeroCardBody(
                item = items[index],
                cardModifier = Modifier.fillMaxWidth(),
                artClipModifier = Modifier.maskClip(heroShape),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PowerSwooshShelf(
    items: List<LockupUi>,
    onItemClick: (LockupUi) -> Unit,
    animatedArt: Boolean = true,
    reducedMotion: Boolean = false,
) {
    val isTv = LocalIsTv.current
    val colors = LocalAmuseicColors.current
    val cardH = 320.dp
    val swooshShape = MaterialTheme.shapes.extraLarge

    @Composable
    fun PowerSwooshCard(item: LockupUi, boxModifier: Modifier) {
        val isTall = item.aspectRatio == "tall" && (item.heroArtworkUrl.isNotBlank() || item.videoUrl.isNotBlank())
        val chinBg = powerSwooshChinColor(item.bgColor)
        Box(
            modifier = boxModifier
                .tvFocusHighlight(swooshShape)
                .background(chinBg)
                .clickable { onItemClick(item) },
        ) {
                if (isTall) {
                    val fgColor = parseHexColor(item.textColor, Color.White)
                    AsyncImage(
                        model = item.heroArtworkUrl.ifBlank { item.artworkUrl },
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    val tallVideoUrl = item.videoUrl.ifBlank { item.videoUrlMobile }
                    if (animatedArt && !reducedMotion && tallVideoUrl.isNotBlank()) {
                        AnimatedArtworkVideo(
                            videoUrl = tallVideoUrl,
                            isPlaying = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (item.eyebrow.isNotBlank()) {
                            Text(
                                text = item.eyebrow.uppercase(),
                                color = fgColor.copy(alpha = 0.80f),
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!item.hideTitle) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = item.title,
                                    color = fgColor,
                                    fontSize = 16.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (item.isExplicit) ExplicitBadge(onDark = true)
                            }
                        }
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                color = fgColor.copy(alpha = 0.86f),
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
                        ) {
                            AsyncImage(
                                model = item.artworkUrl.ifBlank { item.heroArtworkUrl },
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            val squareVideoUrl = item.videoUrl.ifBlank { item.videoUrlMobile }
                            if (animatedArt && !reducedMotion && squareVideoUrl.isNotBlank()) {
                                AnimatedArtworkVideo(
                                    videoUrl = squareVideoUrl,
                                    isPlaying = true,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(chinBg)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0x14FFFFFF), Color(0x38000000)),
                                    ),
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (item.eyebrow.isNotBlank()) {
                                    Text(
                                        text = item.eyebrow.uppercase(),
                                        color = Color(0xD9FFFFFF),
                                        fontSize = 10.sp,
                                        lineHeight = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!item.hideTitle) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = item.title,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            lineHeight = 19.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (item.isExplicit) ExplicitBadge(onDark = true)
                                    }
                                }
                                if (item.subtitle.isNotBlank()) {
                                    Text(
                                        text = item.subtitle,
                                        color = Color(0xD8FFFFFF),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

    if (isTv) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = HorizontalGutter),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { "${it.id}-${it.title}" }, contentType = { "swoosh_card" }) { item ->
                PowerSwooshCard(
                    item = item,
                    boxModifier = Modifier
                        .width(240.dp)
                        .height(cardH)
                        .clip(swooshShape),
                )
            }
        }
    } else {
        val carouselState = rememberCarouselState { items.size }
        HorizontalUncontainedCarousel(
            state = carouselState,
            itemWidth = 240.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(cardH),
            itemSpacing = 12.dp,
            contentPadding = PaddingValues(horizontal = HorizontalGutter),
        ) { index ->
            PowerSwooshCard(
                item = items[index],
                boxModifier = Modifier
                    .fillMaxSize()
                    .maskClip(swooshShape),
            )
        }
    }
}

private fun powerSwooshChinColor(bgHex: String): Color {
    if (bgHex.isBlank()) return Color(0xFF2C2C2E)
    val c = parseHexColor(bgHex, Color(0xFF2C2C2E))
    val lum = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    val factor = when {
        lum > 0.42f -> 1f / 2.2f
        lum > 0.25f -> 1f / 1.55f
        else -> 1f / 1.15f
    }
    return Color(
        red = (c.red * factor).coerceIn(0f, 1f),
        green = (c.green * factor).coerceIn(0f, 1f),
        blue = (c.blue * factor).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

@Composable
private fun CircleLockupShelf(
    items: List<LockupUi>,
    primaryText: Color,
    onItemClick: (LockupUi) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = HorizontalGutter),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        itemsIndexed(items, key = { idx, it -> "${it.id}-${it.title}-$idx" }, contentType = { _, _ -> "artist_circle" }) { _, item ->
            ArtistCircleTile(item = item, primaryText = primaryText, onClick = { onItemClick(item) })
        }
    }
}

@Composable
private fun BrickShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    onItemClick: (LockupUi) -> Unit,
    onPlayStation: ((LockupUi) -> Unit)? = null,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = HorizontalGutter),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(items, key = { idx, it -> "${it.id}-${it.title}-$idx" }, contentType = { _, _ -> "brick_tile" }) { _, item ->
            SquareArtworkTile(
                item = item,
                onClick = { invokeLockupClick(item, onItemClick, onPlayStation) },
                primaryText = primaryText,
                secondaryText = secondaryText,
                forceWide = true,
                modifier = Modifier.width(244.dp),
            )
        }
    }
}

@Composable
private fun TwoRowLockupShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    onItemClick: (LockupUi) -> Unit,
    onPlayStation: ((LockupUi) -> Unit)? = null,
) {
    val columns = remember(items) { items.chunked(2) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = HorizontalGutter),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(
            items = columns,
            key = { idx, pair -> "two_row_${pair.first().id}_$idx" },
            contentType = { _, _ -> "two_row_col" },
        ) { _, pair ->
            val colWidth = if (pair.any { it.aspectRatio == "wide" }) 244.dp else 164.dp
            Column(
                modifier = Modifier.width(colWidth),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                for (item in pair) {
                    SquareArtworkTile(
                        item = item,
                        onClick = { invokeLockupClick(item, onItemClick, onPlayStation) },
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TopSearchLockupShelf(
    items: List<LockupUi>,
    onItemClick: (LockupUi) -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    LazyRow(
        contentPadding = PaddingValues(horizontal = HorizontalGutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items, key = { idx, it -> "${it.id}-${it.title}-$idx" }, contentType = { _, it -> if (isCircularLockupKind(it.kind)) "top_artist" else "top_lockup" }) { _, item ->
            val isArtist = isCircularLockupKind(item.kind)
            val kindLabel = when (item.kind) {
                "songs", "library-songs" -> "Song"
                "albums", "library-albums" -> "Album"
                "artists", "library-artists" -> "Artist"
                "playlists", "library-playlists" -> "Playlist"
                "music-videos" -> "Music Video"
                "stations" -> "Station"
                else -> ""
            }
            val meta = listOf(kindLabel, item.subtitle)
                .filter { it.isNotBlank() }
                .joinToString(" · ")

            Surface(
                onClick = { onItemClick(item) },
                shape = MaterialTheme.shapes.largeIncreased,
                color = colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .width(276.dp)
                    .tvFocusHighlight(MaterialTheme.shapes.largeIncreased, focusedScale = 1.03f),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(
                        model = resizedArtworkUrl(item.artworkUrl, 192),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(if (isArtist) CircleShape else MaterialTheme.shapes.medium)
                            .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = colors.systemPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (item.isExplicit) ExplicitBadge()
                        }
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.systemSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongGridShelf(
    tracks: List<TrackUi>,
    currentTrackId: String?,
    onTrackClick: (TrackUi) -> Unit,
    onTrackMoreClick: (TrackUi) -> Unit,
    ambientIsDark: Boolean?,
) {
    val columns = remember(tracks) { tracks.chunked(4) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = HorizontalGutter),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(
            items = columns,
            key = { idx, col -> "track_col_${col.first().id}_$idx" },
            contentType = { _, _ -> "track_col" },
        ) { _, columnTracks ->
            Column(
                modifier = Modifier.width(312.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                columnTracks.forEach { track ->
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        ambientIsDark = ambientIsDark,
                        onClick = { onTrackClick(track) },
                        onMoreClick = { onTrackMoreClick(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreToExploreShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    cardContainerColor: Color,
    onItemClick: (LockupUi) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.padding(horizontal = HorizontalGutter),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items.forEachIndexed { idx, item ->
            ExpressiveSegmentedCard(
                index = idx,
                count = items.size,
                onClick = { onItemClick(item) },
                containerColor = cardContainerColor,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primaryContainer,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AmuseicIcons.ChevronRight,
                                contentDescription = null,
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalGridShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    onItemClick: (LockupUi) -> Unit,
    onPlayStation: ((LockupUi) -> Unit)? = null,
) {
    val cols = adaptiveGridColumns(mobileColumns = 2, tvColumns = 5)
    val rows = remember(items, cols) { items.chunked(cols) }
    Column(
        modifier = Modifier.padding(horizontal = HorizontalGutter),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                for (item in rowItems) {
                    if (isCircularLockupKind(item.kind)) {
                        ArtistCircleTile(
                            item = item,
                            primaryText = primaryText,
                            onClick = { onItemClick(item) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        SquareArtworkTile(
                            item = item,
                            onClick = { invokeLockupClick(item, onItemClick, onPlayStation) },
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                repeat(cols - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DefaultLockupShelf(
    items: List<LockupUi>,
    primaryText: Color,
    secondaryText: Color,
    onItemClick: (LockupUi) -> Unit,
    onPlayStation: ((LockupUi) -> Unit)? = null,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = HorizontalGutter),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(items, key = { idx, it -> "${it.id}-${it.title}-$idx" }, contentType = { _, it -> if (isCircularLockupKind(it.kind)) "artist_circle" else if (it.aspectRatio == "wide") "wide_tile" else "square_tile" }) { _, item ->
            if (isCircularLockupKind(item.kind)) {
                ArtistCircleTile(item = item, primaryText = primaryText, onClick = { onItemClick(item) })
            } else {
                val isWide = item.aspectRatio == "wide"
                SquareArtworkTile(
                    item = item,
                    onClick = { invokeLockupClick(item, onItemClick, onPlayStation) },
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    modifier = Modifier.width(if (isWide) 244.dp else 166.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ArtistCircleTile(
    item: LockupUi,
    primaryText: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(136.dp),
) {
    val colors = LocalAmuseicColors.current
    Column(
        modifier = modifier
            .tvFocusHighlight(MaterialTheme.shapes.large, focusedScale = 1.04f)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AsyncImage(
            model = item.artworkUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
        )
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = primaryText,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SquareArtworkTile(
    item: LockupUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primaryText: Color? = null,
    secondaryText: Color? = null,
    forceWide: Boolean = false,
) {
    val colors = LocalAmuseicColors.current
    val fg = primaryText ?: colors.systemPrimary
    val subFg = secondaryText ?: colors.systemSecondary
    val isWide = forceWide || item.aspectRatio == "wide"
    val shape = MaterialTheme.shapes.largeIncreased
    val imageUrl = if (isWide) item.heroArtworkUrl.ifBlank { item.artworkUrl } else item.artworkUrl
    Column(
        modifier = modifier
            .tvFocusHighlight(shape, focusedScale = 1.04f)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (isWide) 16f / 9f else 1f)
                .clip(shape)
                .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (item.isExplicit) {
                ExplicitBadge()
            }
        }
        if (item.subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subFg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
