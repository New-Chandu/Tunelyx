package com.chandyou.tunelyx.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.screens.discover.GenreFilterChips
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle
import kotlinx.coroutines.Job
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
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val windowSpec = LocalTunelyxWindowSpec.current
    var selectedTab by rememberSaveable { mutableStateOf(LibraryTab.LIKED) }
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

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val gridState = rememberLazyGridState()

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

    val isSearchPinnedExpanded = searchQuery.isNotEmpty() || selectedPlatformFilter != null || showPlatformMenu
    var searchRowHeightPx by remember { mutableFloatStateOf(0f) }
    val searchCollapseAnim = remember { Animatable(0f) }
    var collapseSettleJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(isSearchPinnedExpanded, selectedTab, activeTabTracks.size) {
        if (isSearchPinnedExpanded || activeTabTracks.size <= 3) {
            collapseSettleJob?.cancel()
            searchCollapseAnim.animateTo(
                0f,
                spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
            )
        }
    }

    val searchCollapseNestedScroll = remember(gridState, activeTabTracks.size) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val maxCollapse = searchRowHeightPx
                if (isSearchPinnedExpanded || maxCollapse <= 1f || activeTabTracks.size <= 3) {
                    return Offset.Zero
                }
                val dy = available.y
                if (dy < 0f && gridState.canScrollForward) {
                    collapseSettleJob?.cancel()
                    val next = (searchCollapseAnim.value - dy).coerceIn(0f, maxCollapse)
                    coroutineScope.launch { searchCollapseAnim.snapTo(next) }
                } else if (dy > 0f && searchCollapseAnim.value > 0f) {
                    collapseSettleJob?.cancel()
                    val next = (searchCollapseAnim.value - dy).coerceIn(0f, maxCollapse)
                    coroutineScope.launch { searchCollapseAnim.snapTo(next) }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val maxCollapse = searchRowHeightPx
                if (!isSearchPinnedExpanded && maxCollapse > 1f) {
                    val atTop = gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
                    val target = if (atTop || searchCollapseAnim.value < maxCollapse * 0.45f) 0f else maxCollapse
                    collapseSettleJob?.cancel()
                    collapseSettleJob = coroutineScope.launch {
                        searchCollapseAnim.animateTo(
                            targetValue = target,
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                        )
                    }
                }
                return Velocity.Zero
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val listBottomPadding = when {
            windowSpec.isLandscape -> 78.dp
            windowSpec.useSideChrome -> 18.dp
            isImmersiveDockEnabled -> if (playingTrack != null || viewModel.currentTrack != null) 156.dp else 98.dp
            playingTrack != null -> 164.dp
            else -> 98.dp
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(searchCollapseNestedScroll)
                .padding(
                    start = 16.dp,
                    end = if (windowSpec.useSideChrome) windowSpec.rightRailWidth + 8.dp else 16.dp,
                    top = if (windowSpec.isCompactHeight) 4.dp else 10.dp
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val fullH = placeable.height
                        if (fullH > 0) {
                            searchRowHeightPx = fullH.toFloat()
                        }
                        val collapsed = searchCollapseAnim.value.coerceIn(0f, fullH.toFloat())
                        val visibleH = (fullH - collapsed).roundToInt().coerceIn(0, fullH)
                        layout(placeable.width, visibleH) {
                            placeable.placeRelative(0, -collapsed.roundToInt())
                        }
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val maxH = searchRowHeightPx.coerceAtLeast(1f)
                            val openFrac = (1f - (searchCollapseAnim.value / maxH)).coerceIn(0f, 1f)
                            alpha = openFrac
                        }
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(colors.bgSurfaceElevated)
                            .border(0.8.dp, colors.borderSubtle.copy(alpha = if (colors.isDark) 0.14f else 0.16f), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.Search,
                            contentDescription = "Search",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(17.dp)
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
                        val isPlatformActive = selectedPlatformFilter != null
                        val platformInteraction = remember { MutableInteractionSource() }
                        val platformPressed by platformInteraction.collectIsPressedAsState()
                        val platformScale by animateFloatAsState(
                            targetValue = if (platformPressed) 0.94f else 1f,
                            animationSpec = spring(dampingRatio = 0.65f, stiffness = 600f),
                            label = "platformPillPress"
                        )
                        Row(
                            modifier = Modifier
                                .scale(platformScale)
                                .clip(CircleShape)
                                .background(
                                    if (isPlatformActive) colors.accentGreen else colors.bgSurfaceElevated
                                )
                                .border(
                                    width = if (isPlatformActive) 1.dp else 0.8.dp,
                                    color = if (isPlatformActive) colors.accentGreen else colors.borderSubtle.copy(alpha = if (colors.isDark) 0.18f else 0.22f),
                                    shape = CircleShape
                                )
                                .clickable(
                                    interactionSource = platformInteraction,
                                    indication = null
                                ) {
                                    viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                    showPlatformMenu = !showPlatformMenu
                                }
                                .padding(horizontal = 13.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = TunelyxIcons.FilterList,
                                contentDescription = "Filter Platform",
                                tint = if (isPlatformActive) colors.onAccent else colors.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = selectedPlatformFilter?.displayName ?: "All Platforms",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isPlatformActive) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isPlatformActive) colors.onAccent else colors.textPrimary
                            )
                        }

                        if (showPlatformMenu) {
                            Popup(
                                alignment = Alignment.TopEnd,
                                offset = with(LocalDensity.current) { IntOffset(0, 44.dp.roundToPx()) },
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
                                            shape = RoundedCornerShape(16.dp),
                                            spotColor = Color(0x30000000)
                                        )
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(colors.bgSurfaceElevated)
                                        .border(
                                            width = 0.8.dp,
                                            color = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.14f else 0.18f),
                                            shape = RoundedCornerShape(16.dp)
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
            }

            val tabTitles = remember { LibraryTab.entries.map { it.title } }
            val selectedTabIndex = remember(selectedTab) { LibraryTab.entries.indexOf(selectedTab).coerceAtLeast(0) }
            GenreFilterChips(
                genres = tabTitles,
                selectedIndex = selectedTabIndex,
                onSelect = { idx ->
                    if (LibraryTab.entries[idx] != selectedTab) {
                        viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                        selectedTab = LibraryTab.entries[idx]
                    }
                },
                showEqualizerMotif = false,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )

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
                val dividerColor = remember(colors.isDark, colors.borderSubtle) {
                    colors.borderSubtle.copy(alpha = if (colors.isDark) 0.10f else 0.14f)
                }
                val isMultiCol = windowSpec.libraryGridColumns > 1

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(windowSpec.libraryGridColumns),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isMultiCol) 10.dp else 0.dp),
                    contentPadding = PaddingValues(bottom = listBottomPadding),
                    modifier = Modifier
                        .fillMaxSize()
                        .appleOverscroll()
                ) {
                    itemsIndexed(
                        items = activeTabTracks,
                        key = { _, it -> "${selectedTab.name}_${it.id}" },
                        contentType = { _, _ -> "library_track_row" }
                    ) { index, track ->
                        val isCurrentPlaying = playingTrack?.id == track.id && isPlaying
                        var dragOffsetX by remember(track.id, selectedTab) { mutableFloatStateOf(0f) }
                        var settleJob by remember(track.id, selectedTab) { mutableStateOf<Job?>(null) }
                        var activeWidthPx by remember(track.id, selectedTab) { mutableFloatStateOf(300f) }
                        val showDeleteBg by remember(track.id, selectedTab) {
                            derivedStateOf { dragOffsetX < -2f }
                        }
                        val isPastDeleteThreshold by remember(track.id, selectedTab) {
                            derivedStateOf { dragOffsetX <= -activeWidthPx * 0.34f }
                        }

                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .let { mod ->
                                        if (isMultiCol) {
                                            mod
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(colors.cardBg.copy(alpha = if (colors.isDark) 0.55f else 0.72f))
                                                .border(0.7.dp, dividerColor, RoundedCornerShape(14.dp))
                                        } else mod
                                    }
                            ) {
                                if (showDeleteBg) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .clip(RoundedCornerShape(if (isMultiCol) 14.dp else 8.dp))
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
                                        .graphicsLayer {
                                            translationX = dragOffsetX
                                        }
                                        .pointerInput(track.id, selectedTab) {
                                            val velocityTracker = VelocityTracker()
                                            var crossedThresholdHaptic = false
                                            detectHorizontalDragGestures(
                                                onDragStart = {
                                                    settleJob?.cancel()
                                                    velocityTracker.resetTracking()
                                                    activeWidthPx = size.width.toFloat().coerceAtLeast(300f)
                                                    crossedThresholdHaptic = false
                                                },
                                                onDragCancel = {
                                                    crossedThresholdHaptic = false
                                                    settleJob?.cancel()
                                                    settleJob = coroutineScope.launch {
                                                        animate(
                                                            initialValue = dragOffsetX,
                                                            targetValue = 0f,
                                                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                                        ) { value, _ -> dragOffsetX = value }
                                                    }
                                                },
                                                onHorizontalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                    val width = size.width.toFloat().coerceAtLeast(300f)
                                                    activeWidthPx = width
                                                    val next = (dragOffsetX + dragAmount).coerceIn(-width, 0f)
                                                    dragOffsetX = next
                                                    val past = next <= -width * 0.34f
                                                    if (past && !crossedThresholdHaptic) {
                                                        crossedThresholdHaptic = true
                                                        viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                                    } else if (!past) {
                                                        crossedThresholdHaptic = false
                                                    }
                                                },
                                                onDragEnd = {
                                                    val velocityX = velocityTracker.calculateVelocity().x
                                                    val width = size.width.toFloat().coerceAtLeast(300f)
                                                    activeWidthPx = width
                                                    val shouldDelete = dragOffsetX <= -width * 0.34f ||
                                                        (velocityX <= -650f && dragOffsetX <= -width * 0.12f)
                                                    settleJob?.cancel()
                                                    settleJob = coroutineScope.launch {
                                                        if (shouldDelete) {
                                                            if (!crossedThresholdHaptic) {
                                                                viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                                            }
                                                            animate(
                                                                initialValue = dragOffsetX,
                                                                targetValue = -width,
                                                                animationSpec = tween(160)
                                                            ) { value, _ -> dragOffsetX = value }
                                                            viewModel.removeTrackFromLibrary(track)
                                                        } else {
                                                            animate(
                                                                initialValue = dragOffsetX,
                                                                targetValue = 0f,
                                                                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                                            ) { value, _ -> dragOffsetX = value }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                ) {
                                    TrackRowItem(
                                        track = track,
                                        isPlaying = isCurrentPlaying,
                                        onPlayToggle = {
                                            viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                            if (isCurrentPlaying) {
                                                viewModel.audioEngine.pause()
                                            } else {
                                                viewModel.audioEngine.playTrack(track)
                                            }
                                        }
                                    )
                                }
                            }

                            if (!isMultiCol && index < activeTabTracks.lastIndex) {
                                HorizontalDivider(
                                    color = dividerColor,
                                    thickness = 0.6.dp,
                                    modifier = Modifier.padding(start = 74.dp, end = 8.dp)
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
                .padding(
                    start = 20.dp,
                    end = if (windowSpec.useSideChrome) windowSpec.rightRailWidth + 20.dp else 20.dp,
                    bottom = listBottomPadding
                )
        ) {
            val dismissOffsetX = remember { Animatable(0f) }
            val undoScope = rememberCoroutineScope()

            Row(
                modifier = Modifier
                    .offset { IntOffset(dismissOffsetX.value.roundToInt(), 0) }
                    .widthIn(max = 460.dp)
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
    modifier: Modifier = Modifier,
    onPlayToggle: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val rowInteraction = remember { MutableInteractionSource() }
    val rowPressed by rowInteraction.collectIsPressedAsState()
    val rowPressScale by animateFloatAsState(
        targetValue = if (rowPressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 560f),
        label = "trackRowPressScale"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .scale(rowPressScale)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isPlaying) colors.accentGreen.copy(alpha = if (colors.isDark) 0.12f else 0.08f) else Color.Transparent)
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                onClick = onPlayToggle
            )
            .padding(horizontal = 6.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val thumbContext = LocalContext.current
        val coverGradientBrush = remember(track.coverGradient) { Brush.linearGradient(track.coverGradient) }
        val artistsDisplay = remember(track.id, track.artists, track.artist, track.title) {
            track.displayArtists().joinToString(", ")
        }
        val thumbRequest = remember(track.id, track.artworkUrl, thumbContext) {
            track.artworkUrl?.let { url ->
                ImageRequest.Builder(thumbContext)
                    .data(url)
                    .size(160)
                    .crossfade(false)
                    .build()
            }
        }
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(coverGradientBrush),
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
                    text = artistsDisplay,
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
    }
}
