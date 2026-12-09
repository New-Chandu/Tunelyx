package com.chandyou.tunelyx.ui.screens.discover

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.ui.animations.rememberReducedMotionEnabled
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

private data class ChipBounds(val left: Float, val right: Float)

@Composable
fun DiscoverGenreSelectorRow(
    genres: List<Genre>,
    selectedGenre: Genre?,
    isSearchOpen: Boolean,
    isPlaying: Boolean = true,
    isHapticEnabled: Boolean = true,
    onGenreSelected: (Genre?) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val chipOptions: List<Pair<Genre?, String>> = remember(genres) {
        listOf(null to "All") + genres.map { it to it.displayName }
    }
    val genreLabels = remember(chipOptions) { chipOptions.map { it.second } }
    val selectedIndex = remember(chipOptions, selectedGenre) {
        val idx = chipOptions.indexOfFirst { it.first == selectedGenre }
        if (idx >= 0) idx else 0
    }

    val chipScrollState = rememberScrollState()
    val stickyPullPx = remember { Animatable(0f) }
    val triggerThresholdPx = remember(density) { with(density) { 54.dp.toPx() } }
    val maxPullPx = remember(density) { with(density) { 88.dp.toPx() } }
    var hasTriggeredHaptic by remember { mutableStateOf(false) }

    val nestedScrollConnection = remember(chipScrollState, isSearchOpen, triggerThresholdPx, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && stickyPullPx.value > 0f && available.x < 0f) {
                    val consumedX = available.x.coerceAtLeast(-stickyPullPx.value)
                    val next = (stickyPullPx.value + consumedX).coerceAtLeast(0f)
                    if (next < triggerThresholdPx) hasTriggeredHaptic = false
                    scope.launch { stickyPullPx.snapTo(next) }
                    return Offset(consumedX, 0f)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput &&
                    !isSearchOpen &&
                    available.x > 0f &&
                    chipScrollState.value == 0
                ) {
                    val progress = (stickyPullPx.value / maxPullPx).coerceIn(0f, 0.85f)
                    val resistance = 0.50f * (1f - progress)
                    val next = (stickyPullPx.value + available.x * resistance).coerceIn(0f, maxPullPx)
                    if (next >= triggerThresholdPx && !hasTriggeredHaptic) {
                        hasTriggeredHaptic = true
                        if (isHapticEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    scope.launch { stickyPullPx.snapTo(next) }
                    return Offset(available.x, 0f)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (stickyPullPx.value > 0f) {
                    val shouldOpen = !isSearchOpen && stickyPullPx.value >= triggerThresholdPx
                    hasTriggeredHaptic = false
                    if (shouldOpen) onOpenSearch()
                    stickyPullPx.animateTo(
                        0f,
                        spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
                    )
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (stickyPullPx.value > 0f) {
                    val shouldOpen = !isSearchOpen && stickyPullPx.value >= triggerThresholdPx
                    hasTriggeredHaptic = false
                    if (shouldOpen) onOpenSearch()
                    stickyPullPx.animateTo(
                        0f,
                        spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
                    )
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .nestedScroll(nestedScrollConnection),
        contentAlignment = Alignment.CenterStart
    ) {
        val pullProgress = (stickyPullPx.value / triggerThresholdPx).coerceIn(0f, 1f)
        if (pullProgress > 0.02f) {
            val isReady = stickyPullPx.value >= triggerThresholdPx
            Box(
                modifier = Modifier
                    .padding(start = 18.dp)
                    .size(32.dp)
                    .graphicsLayer {
                        val s = 0.55f + 0.45f * pullProgress
                        scaleX = s
                        scaleY = s
                        alpha = (pullProgress * 1.35f).coerceIn(0f, 1f)
                    }
                    .clip(CircleShape)
                    .background(if (isReady) colors.accentGreen else colors.bgSurfaceElevated)
                    .border(
                        width = 1.dp,
                        color = if (isReady) colors.accentGreen else colors.borderSubtle,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TunelyxIcons.Search,
                    contentDescription = "Open Search",
                    tint = if (isReady) colors.onAccent else colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        GenreFilterChips(
            genres = genreLabels,
            selectedIndex = selectedIndex,
            onSelect = { idx ->
                val targetGenre = chipOptions.getOrNull(idx)?.first
                onGenreSelected(targetGenre)
            },
            scrollState = chipScrollState,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = stickyPullPx.value
                },
            showEqualizerMotif = true,
            isPlaying = isPlaying
        )
    }
}

@Composable
fun GenreFilterChips(
    genres: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showEqualizerMotif: Boolean = true,
    isPlaying: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState()
) {
    val colors = TunelyxTheme.colors
    // Contrast-aware theme tokens across Dark & Light modes
    val pillColor = if (colors.isDark) Color(0xFFF0F1EB) else Color(0xFF0F172A)
    val activeInk = if (colors.isDark) Color(0xFF111312) else Color(0xFFF8FAFC)
    val mutedInk = if (colors.isDark) Color(0xFF8F9591) else colors.textSecondary

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotionEnabled()

    val chipBounds = remember { mutableStateMapOf<Int, ChipBounds>() }

    LaunchedEffect(genres) {
        chipBounds.keys.filter { it >= genres.size }.forEach { chipBounds.remove(it) }
    }

    val pillLeft = remember { Animatable(0f) }
    val pillRight = remember { Animatable(0f) }
    val rippleProgress = remember { Animatable(1f) }
    var hasInitialized by remember { mutableStateOf(false) }
    var prevIndex by remember { mutableIntStateOf(selectedIndex) }

    val targetBounds = chipBounds[selectedIndex]
    LaunchedEffect(selectedIndex, targetBounds) {
        val target = targetBounds ?: return@LaunchedEffect
        if (!hasInitialized) {
            pillLeft.snapTo(target.left)
            pillRight.snapTo(target.right)
            hasInitialized = true
            prevIndex = selectedIndex
            return@LaunchedEffect
        }

        val movingRight = selectedIndex >= prevIndex
        prevIndex = selectedIndex

        val leadSpec = spring<Float>(dampingRatio = 0.68f, stiffness = 560f)
        val trailSpec = spring<Float>(dampingRatio = 0.72f, stiffness = 290f)

        launch { pillLeft.animateTo(target.left, if (movingRight) trailSpec else leadSpec) }
        launch { pillRight.animateTo(target.right, if (movingRight) leadSpec else trailSpec) }
        launch {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }

        val padPx = with(density) { 42.dp.toPx() }
        val viewportW = scrollState.viewportSize.toFloat()
        if (viewportW > 0f) {
            if (target.left - padPx < scrollState.value) {
                scrollState.animateScrollTo((target.left - padPx).coerceAtLeast(0f).toInt())
            } else if (target.right + padPx > scrollState.value + viewportW) {
                scrollState.animateScrollTo((target.right + padPx - viewportW).toInt())
            }
        }
    }

    Box(
        modifier = modifier
            .horizontalScroll(scrollState)
            .padding(contentPadding)
    ) {
        Box(
            modifier = Modifier
                .height(36.dp)
                .drawBehind {
                    if (!hasInitialized) return@drawBehind
                    val left = min(pillLeft.value, pillRight.value - 16.dp.toPx())
                    val right = maxOf(pillRight.value, left + 16.dp.toPx())
                    val speed = (abs(pillLeft.velocity) + abs(pillRight.velocity)) * 0.5f
                    val squash = (speed * 0.0016f).coerceIn(0f, 3.5.dp.toPx())
                    val radius = CornerRadius(size.height / 2f)

                    drawRoundRect(
                        color = pillColor.copy(alpha = 0.10f),
                        topLeft = Offset(left - 2.dp.toPx(), squash - 1.dp.toPx()),
                        size = Size((right - left) + 4.dp.toPx(), size.height - squash * 2f + 2.dp.toPx()),
                        cornerRadius = radius
                    )

                    drawRoundRect(
                        color = pillColor,
                        topLeft = Offset(left, squash),
                        size = Size(right - left, size.height - squash * 2f),
                        cornerRadius = radius
                    )

                    val rp = rippleProgress.value
                    if (rp < 1f) {
                        val expand = rp * 8.dp.toPx()
                        drawRoundRect(
                            color = pillColor.copy(alpha = (1f - rp) * 0.42f),
                            topLeft = Offset(left - expand, -expand * 0.45f),
                            size = Size((right - left) + expand * 2f, size.height + expand * 0.9f),
                            cornerRadius = radius,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                }
        ) {
            ChipRowLayer(
                genres = genres,
                selectedIndex = selectedIndex,
                textColor = mutedInk,
                showEqualizerMotif = showEqualizerMotif,
                showEqualizerGraphics = false,
                isPlaying = isPlaying,
                reducedMotion = reducedMotion,
                onChipBounds = { idx, bounds -> chipBounds[idx] = bounds },
                onChipClick = { idx -> scope.launch { onSelect(idx) } }
            )

            ChipRowLayer(
                genres = genres,
                selectedIndex = selectedIndex,
                textColor = activeInk,
                showEqualizerMotif = showEqualizerMotif,
                showEqualizerGraphics = true,
                isPlaying = isPlaying,
                reducedMotion = reducedMotion,
                modifier = Modifier.drawWithContent {
                    if (!hasInitialized) return@drawWithContent
                    val left = min(pillLeft.value, pillRight.value - 16.dp.toPx())
                    val right = maxOf(pillRight.value, left + 16.dp.toPx())
                    val speed = (abs(pillLeft.velocity) + abs(pillRight.velocity)) * 0.5f
                    val squash = (speed * 0.0016f).coerceIn(0f, 3.5.dp.toPx())
                    val clip = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = left,
                                top = squash,
                                right = right,
                                bottom = size.height - squash,
                                cornerRadius = CornerRadius(size.height / 2f)
                            )
                        )
                    }
                    clipPath(clip) {
                        this@drawWithContent.drawContent()
                    }
                }
            )
        }
    }
}

@Composable
private fun ChipRowLayer(
    genres: List<String>,
    selectedIndex: Int,
    textColor: Color,
    showEqualizerMotif: Boolean,
    showEqualizerGraphics: Boolean,
    isPlaying: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onChipBounds: ((Int, ChipBounds) -> Unit)? = null,
    onChipClick: ((Int) -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(36.dp)
    ) {
        genres.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val isPressed by interaction.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                targetValue = if (isPressed && !reducedMotion) 0.92f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
                label = "chipPress_$index"
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .scale(pressScale)
                    .height(36.dp)
                    .onPlaced { coords ->
                        val left = coords.positionInParent().x
                        onChipBounds?.invoke(index, ChipBounds(left, left + coords.size.width))
                    }
                    .then(
                        if (onChipClick != null) {
                            Modifier.clickable(
                                interactionSource = interaction,
                                indication = null
                            ) { onChipClick(index) }
                        } else Modifier
                    )
                    .padding(horizontal = 15.dp)
            ) {
                if (showEqualizerMotif) {
                    AnimatedVisibility(
                        visible = isSelected,
                        enter = expandHorizontally(spring(dampingRatio = 0.65f, stiffness = 480f)) + fadeIn(),
                        exit = shrinkHorizontally(tween(180)) + fadeOut()
                    ) {
                        Row {
                            if (showEqualizerGraphics) {
                                MiniEqualizerBars(color = textColor, isPlaying = isPlaying)
                            } else {
                                Spacer(Modifier.width(11.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                }

                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = textColor,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            if (index < genres.lastIndex) {
                Spacer(modifier = Modifier.width(6.dp))
            }
        }
    }
}

@Composable
private fun MiniEqualizerBars(color: Color, isPlaying: Boolean) {
    val h1: Float
    val h2: Float
    val h3: Float
    if (isPlaying) {
        val inf = rememberInfiniteTransition(label = "eq")
        h1 = inf.animateFloat(0.35f, 0.95f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "b1").value
        h2 = inf.animateFloat(0.95f, 0.40f, infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "b2").value
        h3 = inf.animateFloat(0.45f, 0.90f, infiniteRepeatable(tween(470), RepeatMode.Reverse), label = "b3").value
    } else {
        h1 = 0.24f
        h2 = 0.24f
        h3 = 0.24f
    }
    val smooth1 by animateFloatAsState(h1, tween(if (isPlaying) 60 else 220), label = "eqFlat1")
    val smooth2 by animateFloatAsState(h2, tween(if (isPlaying) 60 else 220), label = "eqFlat2")
    val smooth3 by animateFloatAsState(h3, tween(if (isPlaying) 60 else 220), label = "eqFlat3")

    Canvas(modifier = Modifier.size(width = 11.dp, height = 11.dp)) {
        val barW = 2.dp.toPx()
        val gap = (size.width - barW * 3f) / 2f
        listOf(smooth1, smooth2, smooth3).forEachIndexed { i, frac ->
            val bh = (size.height * frac).coerceAtLeast(barW)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barW + gap), (size.height - bh) / 2f),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f)
            )
        }
    }
}

/**
 * Vertical left-rail genre selector used in landscape, tablet, and wide windows on Discover.
 * Combines direct Search trigger, active artist Radio badge (when active), and scrollable genres.
 */
@Composable
fun DiscoverGenreSelectorColumn(
    genres: List<Genre>,
    selectedGenre: Genre?,
    activeArtistSeed: String?,
    isSearchOpen: Boolean,
    isPlaying: Boolean = true,
    isHapticEnabled: Boolean = true,
    onGenreSelected: (Genre?) -> Unit,
    onOpenSearch: () -> Unit,
    onClearRadioSeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val haptic = LocalHapticFeedback.current
    val pillColor = if (colors.isDark) Color(0xFFF0F1EB) else Color(0xFF0F172A)
    val activeInk = if (colors.isDark) Color(0xFF111312) else Color(0xFFF8FAFC)
    val mutedInk = if (colors.isDark) Color(0xFF9EA4A0) else colors.textSecondary

    val chipOptions: List<Pair<Genre?, String>> = remember(genres) {
        listOf(null to "All") + genres.map { it to it.displayName }
    }
    val selectedIndex = remember(chipOptions, selectedGenre) {
        val idx = chipOptions.indexOfFirst { it.first == selectedGenre }
        if (idx >= 0) idx else 0
    }
    val listState = rememberLazyListState()

    LaunchedEffect(selectedIndex) {
        if (selectedIndex in chipOptions.indices) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .padding(start = 12.dp, top = 6.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (isSearchOpen) colors.accentGreen else colors.cardBg)
                .border(
                    width = 1.dp,
                    color = if (isSearchOpen) colors.accentGreen else colors.borderSubtle,
                    shape = RoundedCornerShape(18.dp)
                )
                .clickable {
                    if (isHapticEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onOpenSearch()
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = TunelyxIcons.Search,
                contentDescription = "Search",
                tint = if (isSearchOpen) colors.onAccent else colors.textPrimary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "Search",
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isSearchOpen) colors.onAccent else colors.textPrimary,
                maxLines = 1
            )
        }

        if (activeArtistSeed != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.accentGreenGlow)
                    .border(0.8.dp, colors.accentGreen.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onClearRadioSeed)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = TunelyxIcons.Radio,
                    contentDescription = "Radio Seed",
                    tint = colors.accentGreen,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = activeArtistSeed,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accentGreen,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = TunelyxIcons.Close,
                    contentDescription = "Clear Radio Seed",
                    tint = colors.accentGreen,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            itemsIndexed(chipOptions, key = { idx, item -> item.first?.name ?: "ALL_$idx" }) { index, (genre, label) ->
                val isSelected = index == selectedIndex && !isSearchOpen
                val reducedMotion = rememberReducedMotionEnabled()
                val itemInteraction = remember { MutableInteractionSource() }
                val isItemPressed by itemInteraction.collectIsPressedAsState()
                val itemScale by animateFloatAsState(
                    targetValue = if (isItemPressed && !reducedMotion) 0.94f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
                    label = "leftGenreScale"
                )
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) pillColor else Color.Transparent,
                    animationSpec = tween(180),
                    label = "leftGenreBg"
                )
                val inkColor by animateColorAsState(
                    targetValue = if (isSelected) activeInk else mutedInk,
                    animationSpec = tween(180),
                    label = "leftGenreInk"
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .scale(itemScale)
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(bgColor)
                        .clickable(
                            interactionSource = itemInteraction,
                            indication = null
                        ) {
                            if (isHapticEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onGenreSelected(genre)
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isSelected) {
                        MiniEqualizerBars(color = inkColor, isPlaying = isPlaying)
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = inkColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
