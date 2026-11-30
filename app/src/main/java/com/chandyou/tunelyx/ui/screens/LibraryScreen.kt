package com.chandyou.tunelyx.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class LibraryTab(val title: String) {
    LIKED("Liked"),
    BOOKMARKS("Bookmarks"),
    COOLDOWN("Skipped"),
    DISLIKED("Disliked")
}

@Composable
fun LibraryScreen(
    viewModel: DiscoverViewModel,
    onSeedRadio: (Track) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val coroutineScope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf(LibraryTab.LIKED) }
    var selectedPlatformFilter by remember { mutableStateOf<MusicProvider?>(null) }
    var showPlatformMenu by remember { mutableStateOf(false) }

    val likedTracks by viewModel.libraryLiked.collectAsState()
    val bookmarkedTracks by viewModel.libraryBookmarks.collectAsState()
    val cooldownTracks by viewModel.libraryCooldown.collectAsState()
    val dislikedTracks by viewModel.libraryDisliked.collectAsState()
    val playingTrack by viewModel.audioEngine.currentTrack.collectAsState()
    val isPlaying by viewModel.audioEngine.isPlaying.collectAsState()
    val canUndoRemoval by viewModel.canUndoLibraryRemoval.collectAsState()
    val isImmersiveDockEnabled by viewModel.isImmersiveDockEnabled.collectAsState()

    var searchQuery by remember { mutableStateOf("") }

    val activeTabTracks = remember(selectedTab, likedTracks, bookmarkedTracks, cooldownTracks, dislikedTracks, selectedPlatformFilter, searchQuery) {
        val baseList = when (selectedTab) {
            LibraryTab.LIKED -> likedTracks
            LibraryTab.BOOKMARKS -> bookmarkedTracks
            LibraryTab.COOLDOWN -> cooldownTracks
            LibraryTab.DISLIKED -> dislikedTracks
        }
        if (selectedPlatformFilter == null && searchQuery.isBlank()) {
            baseList
        } else {
            baseList.filter { track ->
                val matchesPlatform = selectedPlatformFilter == null || track.provider == selectedPlatformFilter
                val matchesSearch = searchQuery.isBlank() ||
                    track.title.contains(searchQuery, ignoreCase = true) ||
                    track.artist.contains(searchQuery, ignoreCase = true)
                matchesPlatform && matchesSearch
            }
        }
    }

    LaunchedEffect(canUndoRemoval) {
        if (canUndoRemoval) {
            delay(4500L)
            viewModel.dismissLibraryUndo()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val listBottomPadding = when {
            isImmersiveDockEnabled -> if (playingTrack != null || viewModel.currentTrack != null) 156.dp else 98.dp
            playingTrack != null -> 164.dp
            else -> 98.dp
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.bgSurfaceElevated)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Search,
                        contentDescription = "Search",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textTertiary
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(colors.accentGreen),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = TunelyxIcons.Close,
                            contentDescription = "Clear",
                            tint = colors.textSecondary,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selectedPlatformFilter != null) colors.accentGreen else colors.bgSurfaceElevated)
                            .border(1.dp, if (selectedPlatformFilter != null) colors.accentGreen else colors.borderSubtle, RoundedCornerShape(12.dp))
                            .clickable { showPlatformMenu = !showPlatformMenu }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.FilterList,
                            contentDescription = "Filter Platform",
                            tint = if (selectedPlatformFilter != null) colors.onAccent else colors.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = selectedPlatformFilter?.displayName ?: "All Platforms",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selectedPlatformFilter != null) FontWeight.Bold else FontWeight.Medium,
                            color = if (selectedPlatformFilter != null) colors.onAccent else colors.textPrimary
                        )
                    }

                    if (showPlatformMenu) {
                        Popup(
                            alignment = Alignment.TopEnd,
                            offset = with(LocalDensity.current) { IntOffset(0, 42.dp.roundToPx()) },
                            onDismissRequest = { showPlatformMenu = false },
                            properties = PopupProperties(focusable = true)
                        ) {
                            var isPopupVisible by remember { mutableStateOf(false) }
                            LaunchedEffect(Unit) { isPopupVisible = true }

                            val popupScale by animateFloatAsState(
                                targetValue = if (isPopupVisible) 1.0f else 0.85f,
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                                label = "popupScale"
                            )
                            val popupAlpha by animateFloatAsState(
                                targetValue = if (isPopupVisible) 1.0f else 0.0f,
                                animationSpec = tween(140),
                                label = "popupAlpha"
                            )

                            Column(
                                modifier = Modifier
                                    .width(176.dp)
                                    .graphicsLayer {
                                        scaleX = popupScale
                                        scaleY = popupScale
                                        alpha = popupAlpha
                                        transformOrigin = TransformOrigin(1f, 0f)
                                    }
                                    .shadow(
                                        elevation = if (colors.isDark) 14.dp else 8.dp,
                                        shape = RoundedCornerShape(14.dp),
                                        spotColor = Color(0x30000000)
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.bgSurfaceElevated)
                                    .border(
                                        width = 0.8.dp,
                                        color = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.14f else 0.18f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                            ) {
                                val options: List<MusicProvider?> = listOf(null) + MusicProvider.selectableSources
                                val dividerCol = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.08f else 0.10f)
                                options.forEachIndexed { idx, provider ->
                                    val isSelected = selectedPlatformFilter == provider
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedPlatformFilter = provider
                                                showPlatformMenu = false
                                            }
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = provider?.displayName ?: "All Platforms",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (isSelected) colors.accentGreen else colors.textPrimary
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = TunelyxIcons.Check,
                                                contentDescription = "Selected",
                                                tint = colors.accentGreen,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                    if (idx < options.lastIndex) {
                                        HorizontalDivider(color = dividerCol, thickness = 0.6.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LibraryTab.entries.forEachIndexed { index, tab ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .size(3.5.dp)
                                .clip(CircleShape)
                                .background(colors.textTertiary.copy(alpha = 0.40f))
                        )
                    }

                    val isSelected = tab == selectedTab
                    val tabInteractionSource = remember { MutableInteractionSource() }
                    val isTabPressed by tabInteractionSource.collectIsPressedAsState()

                    val tabScale by animateFloatAsState(
                        targetValue = if (isTabPressed) 0.94f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "tabScale"
                    )

                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .scale(tabScale)
                                .clip(CircleShape)
                                .background(if (colors.isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A))
                                .clickable(
                                    interactionSource = tabInteractionSource,
                                    indication = null
                                ) { selectedTab = tab }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (colors.isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .scale(tabScale)
                                .clickable(
                                    interactionSource = tabInteractionSource,
                                    indication = null
                                ) { selectedTab = tab }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = colors.textSecondary.copy(alpha = 0.70f)
                            )
                        }
                    }
                }
            }

            if (activeTabTracks.isEmpty()) {
                val hasActiveFilter = selectedPlatformFilter != null || searchQuery.isNotBlank()
                val emptyMessage = when (selectedTab) {
                    LibraryTab.LIKED -> if (!hasActiveFilter) "No liked songs." else "No liked songs match active filters."
                    LibraryTab.BOOKMARKS -> if (!hasActiveFilter) "No bookmarked songs." else "No bookmarks match active filters."
                    LibraryTab.COOLDOWN -> if (!hasActiveFilter) "No skipped songs." else "No skipped songs match active filters."
                    LibraryTab.DISLIKED -> if (!hasActiveFilter) "No disliked songs." else "No disliked songs match active filters."
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 64.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            } else {
                val listState = rememberLazyListState()

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = listBottomPadding),
                    modifier = Modifier
                        .fillMaxSize()
                        .appleOverscroll()
                ) {
                    itemsIndexed(activeTabTracks, key = { _, it -> "${selectedTab.name}_${it.id}" }) { index, track ->
                        val isCurrentPlaying = playingTrack?.id == track.id && isPlaying
                        val rowOffsetX = remember(track.id, selectedTab) { Animatable(0f) }
                        var rowWidthPx by remember { mutableIntStateOf(0) }
                        val deleteThresholdPx = if (rowWidthPx > 0) -rowWidthPx * 0.58f else Float.NEGATIVE_INFINITY
                        val isPastDeleteThreshold = rowWidthPx > 0 && rowOffsetX.value <= deleteThresholdPx

                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { rowWidthPx = it.width }
                            ) {
                                if (rowOffsetX.value < -2f) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                colors.accentRed.copy(
                                                    alpha = if (isPastDeleteThreshold) 0.90f else 0.45f
                                                )
                                            )
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        Icon(
                                            imageVector = TunelyxIcons.Delete,
                                            contentDescription = "Remove",
                                            tint = Color.White
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .offset { IntOffset(rowOffsetX.value.roundToInt(), 0) }
                                        .draggable(
                                            orientation = Orientation.Horizontal,
                                            enabled = !listState.isScrollInProgress,
                                            state = rememberDraggableState { delta ->
                                                coroutineScope.launch {
                                                    val maxLeftDrag = if (rowWidthPx > 0) -rowWidthPx.toFloat() else -1200f
                                                    val next = (rowOffsetX.value + delta).coerceIn(maxLeftDrag, 0f)
                                                    rowOffsetX.snapTo(next)
                                                }
                                            },
                                            onDragStopped = {
                                                // Deliberate distance-only threshold prevents accidental deletion
                                                // when scrolling vertically or making brief horizontal flicks.
                                                if (rowWidthPx > 0 && rowOffsetX.value <= -rowWidthPx * 0.58f) {
                                                    rowOffsetX.animateTo(-rowWidthPx.toFloat(), tween(160))
                                                    viewModel.removeTrackFromLibrary(track)
                                                } else {
                                                    rowOffsetX.animateTo(
                                                        0f,
                                                        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                                    )
                                                }
                                            }
                                        )
                                ) {
                                    TrackRowItem(
                                        track = track,
                                        isPlaying = isCurrentPlaying,
                                        tab = selectedTab,
                                        onPlayToggle = {
                                            if (isCurrentPlaying) {
                                                viewModel.audioEngine.pause()
                                            } else {
                                                viewModel.audioEngine.playTrack(track)
                                            }
                                        },
                                        onSeedRadio = { onSeedRadio(track) },
                                        onRediscover = { viewModel.rediscoverTrack(track.id) },
                                        onUnban = { viewModel.unbanTrack(track.id) }
                                    )
                                }
                            }

                            if (index < activeTabTracks.lastIndex) {
                                HorizontalDivider(
                                    color = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.10f else 0.14f),
                                    thickness = 0.6.dp,
                                    modifier = Modifier.padding(start = 66.dp, end = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = canUndoRemoval,
            enter = fadeIn(spring()) + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut(tween(140)) + slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp)
                .padding(bottom = listBottomPadding)
        ) {
            val dismissOffsetX = remember { Animatable(0f) }
            val undoScope = rememberCoroutineScope()

            Row(
                modifier = Modifier
                    .offset { IntOffset(dismissOffsetX.value.roundToInt(), 0) }
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.cardBg)
                    .border(1.dp, colors.accentGreen.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (abs(dismissOffsetX.value) > 120f) {
                                    undoScope.launch {
                                        val target = if (dismissOffsetX.value > 0) 650f else -650f
                                        dismissOffsetX.animateTo(target, tween(150))
                                        viewModel.dismissLibraryUndo()
                                        dismissOffsetX.snapTo(0f)
                                    }
                                } else {
                                    undoScope.launch {
                                        dismissOffsetX.animateTo(0f, spring())
                                    }
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                undoScope.launch {
                                    dismissOffsetX.snapTo(dismissOffsetX.value + dragAmount)
                                }
                            }
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Track removed from library",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.textPrimary
                )
                Text(
                    text = "UNDO",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.accentGreen,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { viewModel.undoRemoveFromLibrary() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun TrackRowItem(
    track: Track,
    isPlaying: Boolean,
    tab: LibraryTab,
    modifier: Modifier = Modifier,
    onPlayToggle: () -> Unit,
    onSeedRadio: () -> Unit = {},
    onRediscover: () -> Unit = {},
    onUnban: () -> Unit = {}
) {
    val colors = TunelyxTheme.colors

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isPlaying) colors.accentGreen.copy(alpha = if (colors.isDark) 0.12f else 0.08f) else Color.Transparent)
            .clickable { onPlayToggle() }
            .padding(horizontal = 6.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val thumbContext = LocalContext.current
        val thumbRequest = remember(track.id, track.artworkUrl, thumbContext) {
            track.artworkUrl?.let { url ->
                ImageRequest.Builder(thumbContext)
                    .data(url)
                    .size(140)
                    .crossfade(false)
                    .build()
            }
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Brush.linearGradient(track.coverGradient)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbRequest != null) {
                AsyncImage(
                    model = thumbRequest,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x66000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Pause,
                        contentDescription = "Pause",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isPlaying) colors.accentGreen else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = track.displayArtists().joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = "•",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary
                )
                Text(
                    text = track.genre.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary.copy(alpha = 0.8f),
                    maxLines = 1
                )
            }
        }

        when (tab) {
            LibraryTab.LIKED, LibraryTab.BOOKMARKS -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(colors.bgSurfaceElevated)
                            .border(1.dp, colors.borderSubtle, CircleShape)
                            .clickable { onSeedRadio() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.Radio,
                            contentDescription = "Seed Radio",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) colors.accentGreen else colors.bgSurfaceElevated)
                            .border(1.dp, if (isPlaying) colors.accentGreen else colors.borderSubtle, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) TunelyxIcons.Pause else TunelyxIcons.Play,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = if (isPlaying) colors.onAccent else colors.textPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
            LibraryTab.COOLDOWN -> {
                OutlinedButton(
                    onClick = onRediscover,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, colors.accentGreen)
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Refresh,
                        contentDescription = null,
                        tint = colors.accentGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Rediscover",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accentGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            LibraryTab.DISLIKED -> {
                Button(
                    onClick = onUnban,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentRed)
                ) {
                    Text(
                        text = "Unban",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
