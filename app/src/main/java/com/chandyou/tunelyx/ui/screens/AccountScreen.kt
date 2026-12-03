package com.chandyou.tunelyx.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.chandyou.tunelyx.data.TasteProfileCalculator
import com.chandyou.tunelyx.model.ActivityBreakdown
import com.chandyou.tunelyx.model.GenreAffinityStat
import com.chandyou.tunelyx.model.GenreTrajectory
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YouScreen(
    viewModel: DiscoverViewModel,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val tasteProfile by viewModel.tasteProfile.collectAsState()
    val userName by viewModel.userName.collectAsState()
    val totalRuntimeSeconds by viewModel.totalRuntimeSeconds.collectAsState()
    val isShowGenresChart by viewModel.isGenreTrendsExpanded.collectAsState()
    val isImmersiveDockEnabled by viewModel.isImmersiveDockEnabled.collectAsState()
    val isHapticEnabled by viewModel.isHapticEnabled.collectAsState()
    val playingTrack by viewModel.audioEngine.currentTrack.collectAsState()
    val bottomPad = when {
        isImmersiveDockEnabled -> if (playingTrack != null || viewModel.currentTrack != null) 156.dp else 98.dp
        playingTrack != null -> 160.dp
        else -> 98.dp
    }

    var selectedProfileTab by remember { mutableIntStateOf(0) }

    val dividerColor = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.08f else 0.10f)
    val itemDividerColor = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.06f else 0.08f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .appleOverscroll()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 6.dp, bottom = bottomPad)
    ) {
        if (userName.isNotBlank()) {
            var isEditingUsername by remember { mutableStateOf(false) }
            var usernameDraft by remember(userName) { mutableStateOf(userName) }
            val focusRequester = remember { FocusRequester() }
            val focusManager = LocalFocusManager.current

            LaunchedEffect(isEditingUsername) {
                if (isEditingUsername) {
                    focusRequester.requestFocus()
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = TunelyxIcons.MusicNote,
                    contentDescription = null,
                    tint = colors.accentGreen,
                    modifier = Modifier.size(26.dp)
                )

                if (isEditingUsername) {
                    BasicTextField(
                        value = usernameDraft,
                        onValueChange = { if (it.length <= 32) usernameDraft = it.replace("\n", "") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        ),
                        cursorBrush = SolidColor(colors.accentGreen),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                viewModel.setUserName(usernameDraft)
                                isEditingUsername = false
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                    )
                    IconButton(
                        onClick = {
                            viewModel.setUserName(usernameDraft)
                            isEditingUsername = false
                            focusManager.clearFocus()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.Check,
                            contentDescription = "Save username",
                            tint = colors.accentGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    Text(
                        text = userName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            usernameDraft = userName
                            isEditingUsername = true
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.Edit,
                            contentDescription = "Edit username",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
        ) {
            Text(
                text = "TASTE PROFILE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (tasteProfile.totalSongsExplored < 3) {
                Text(
                    text = "Swipe 3 songs in Discover to view your stats.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TasteMetricPill(
                        value = "${tasteProfile.totalSongsExplored}",
                        label = "EXPLORED",
                        modifier = Modifier.weight(1f)
                    )
                    TasteMetricPill(
                        value = "${tasteProfile.totalSongsSaved}",
                        label = "SAVED",
                        modifier = Modifier.weight(1f)
                    )
                    val formattedRuntime = remember(totalRuntimeSeconds) {
                        TasteProfileCalculator.formatCompactRuntime(totalRuntimeSeconds)
                    }
                    TasteMetricPill(
                        value = formattedRuntime,
                        label = "TIME",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

        val hasGenreTrends = tasteProfile.totalSongsExplored >= 3 && tasteProfile.trajectories.isNotEmpty()
        if (tasteProfile.activityBreakdown.exploredCount > 0 || hasGenreTrends) {
            val sevenDayTotal = remember(tasteProfile.activityBreakdown.dailyActivity7Days) {
                tasteProfile.activityBreakdown.dailyActivity7Days.sumOf { it.discoveredCount }
            }
            val showGenres = isShowGenresChart && hasGenreTrends
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (!showGenres) colors.accentGreen.copy(alpha = 0.15f) else colors.bgSurfaceElevated
                            )
                            .border(
                                width = 1.dp,
                                color = if (!showGenres) colors.accentGreen.copy(alpha = 0.55f) else colors.borderSubtle,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { viewModel.setGenreTrendsExpanded(false) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Stats",
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 14.sp,
                            fontWeight = if (!showGenres) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (!showGenres) colors.accentGreen else colors.textSecondary
                        )
                        if (sevenDayTotal > 0) {
                            Text(
                                text = "$sevenDayTotal",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (!showGenres) colors.accentGreen.copy(alpha = 0.85f) else colors.textTertiary
                            )
                        }
                    }

                    if (hasGenreTrends) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (showGenres) colors.accentGreen.copy(alpha = 0.15f) else colors.bgSurfaceElevated
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (showGenres) colors.accentGreen.copy(alpha = 0.55f) else colors.borderSubtle,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { viewModel.setGenreTrendsExpanded(true) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Genres",
                                style = MaterialTheme.typography.titleMedium,
                                fontSize = 14.sp,
                                fontWeight = if (showGenres) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (showGenres) colors.accentGreen else colors.textSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                AnimatedContent(
                    targetState = showGenres,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { w ->
                            if (targetState) w / 4 else -w / 4
                        }) togetherWith (fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { w ->
                            if (targetState) -w / 4 else w / 4
                        })
                    },
                    label = "statsGenresChartSwitch"
                ) { genresTab ->
                    if (genresTab) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            TasteTrajectoryChart(
                                trajectories = tasteProfile.trajectories,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                tasteProfile.trajectories.forEach { traj ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(traj.genre.baseColor)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = traj.genre.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        AppActivityChart(
                            breakdown = tasteProfile.activityBreakdown,
                            isHapticEnabled = isHapticEnabled,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        }

        if (tasteProfile.totalSongsExplored >= 3 && (tasteProfile.topGenres.isNotEmpty() || tasteProfile.topArtists.isNotEmpty())) {
            val hasGenres = tasteProfile.topGenres.isNotEmpty()
            val hasArtists = tasteProfile.topArtists.isNotEmpty()
            val activeProfileTab = when {
                hasGenres && hasArtists -> selectedProfileTab.coerceIn(0, 1)
                hasGenres -> 0
                else -> 1
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 14.dp)
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val tabCount = if (hasGenres && hasArtists) 2 else 1
                    val tabWidth = maxWidth / tabCount
                    val indicatorOffset by animateDpAsState(
                        targetValue = if (tabCount == 2 && activeProfileTab == 1) tabWidth else 0.dp,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
                        label = "profileSwitcherIndicator"
                    )

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            if (hasGenres) {
                                val selected = activeProfileTab == 0
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { selectedProfileTab = 0 }
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Top Genres",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colors.textPrimary else colors.textTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (hasArtists) {
                                val selected = activeProfileTab == 1
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { selectedProfileTab = 1 }
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Top Artists",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colors.textPrimary else colors.textTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                color = dividerColor,
                                thickness = 0.6.dp,
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                            Box(
                                modifier = Modifier
                                    .offset(x = indicatorOffset)
                                    .width(tabWidth)
                                    .height(2.dp)
                                    .background(colors.accentGreen)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                AnimatedContent(
                    targetState = activeProfileTab,
                    transitionSpec = {
                        val movingRight = targetState > initialState
                        (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { w ->
                            if (movingRight) w / 3 else -w / 3
                        }) togetherWith (fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { w ->
                            if (movingRight) -w / 3 else w / 3
                        })
                    },
                    label = "profileBreakdownArtistsSwitch"
                ) { tab ->
                    if (tab == 0) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            tasteProfile.topGenres.forEachIndexed { idx, stat ->
                                GenreAffinityBar(
                                    stat = stat,
                                    rank = idx + 1
                                )
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            tasteProfile.topArtists.forEachIndexed { index, artistStat ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textTertiary,
                                        modifier = Modifier.width(24.dp)
                                    )
                                    Text(
                                        text = artistStat.artistName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${artistStat.likesCount} saved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
                                }
                                if (index < tasteProfile.topArtists.lastIndex) {
                                    HorizontalDivider(color = itemDividerColor, thickness = 0.6.dp)
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        }
    }
}

@Composable
fun TasteTrajectoryChart(
    trajectories: List<GenreTrajectory>,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val days = trajectories.firstOrNull()?.points?.map { it.dayLabel }
        ?: listOf("Start", "Mid", "Now")
    val numPoints = trajectories.firstOrNull()?.points?.size ?: 0

    val drawProgress = remember { Animatable(0f) }
    val trajectoryKey = remember(trajectories) {
        trajectories.joinToString("|") { traj ->
            "${traj.genre.name}:${traj.delta}:${traj.points.joinToString(",") { it.score.toString() }}"
        }
    }
    LaunchedEffect(trajectoryKey) {
        drawProgress.snapTo(0f)
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing)
        )
    }

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val chartWidth = size.width
                val chartHeight = size.height
                val edgeInset = 8.dp.toPx()
                val usableWidth = (chartWidth - edgeInset * 2f).coerceAtLeast(1f)

                val gridLevels = listOf(0.25f, 0.5f, 0.7f, 0.95f)
                val gridDashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                gridLevels.forEach { level ->
                    val y = chartHeight * (1f - level)
                    drawLine(
                        color = colors.borderSubtle.copy(alpha = 0.5f),
                        start = Offset(edgeInset, y),
                        end = Offset(edgeInset + usableWidth, y),
                        strokeWidth = 1f,
                        pathEffect = gridDashEffect
                    )
                }

                if (numPoints >= 2) {
                    val stepX = usableWidth / (numPoints - 1)
                    val clipRight = edgeInset + usableWidth * drawProgress.value + if (drawProgress.value >= 0.99f) edgeInset else 0f

                    clipRect(left = 0f, top = 0f, right = clipRight.coerceAtMost(chartWidth), bottom = chartHeight) {
                        trajectories.forEach { traj ->
                            if (traj.points.size >= numPoints) {
                                val strokePath = Path()
                                val fillPath = Path()

                                val coords = traj.points.mapIndexed { idx, pt ->
                                    val x = edgeInset + idx * stepX
                                    val normalized = (pt.score / 100f).coerceIn(0.05f, 0.95f)
                                    val y = chartHeight * (1f - normalized)
                                    Offset(x, y)
                                }

                                strokePath.moveTo(coords[0].x, coords[0].y)
                                fillPath.moveTo(coords[0].x, coords[0].y)

                                for (i in 0 until coords.size - 1) {
                                    val p0 = coords[i]
                                    val p1 = coords[i + 1]
                                    val midX = (p0.x + p1.x) / 2f

                                    strokePath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                                    fillPath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                                }

                                fillPath.lineTo(coords.last().x, chartHeight)
                                fillPath.lineTo(coords.first().x, chartHeight)
                                fillPath.close()

                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            traj.genre.baseColor.copy(alpha = 0.18f),
                                            Color.Transparent
                                        ),
                                        startY = 0f,
                                        endY = chartHeight
                                    )
                                )

                                drawPath(
                                    path = strokePath,
                                    color = traj.genre.baseColor,
                                    style = Stroke(
                                        width = 3.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                )
                            }
                        }
                    }

                    if (drawProgress.value > 0.85f) {
                        val dotScale = ((drawProgress.value - 0.85f) / 0.15f).coerceIn(0f, 1f)
                        val endX = edgeInset + usableWidth
                        trajectories.forEach { traj ->
                            if (traj.points.size >= numPoints) {
                                val lastNormalized = (traj.points.last().score / 100f).coerceIn(0.05f, 0.95f)
                                val lastPoint = Offset(endX, chartHeight * (1f - lastNormalized))

                                drawCircle(
                                    color = traj.genre.baseColor.copy(alpha = 0.35f * dotScale),
                                    radius = 7.dp.toPx() * dotScale,
                                    center = lastPoint
                                )
                                drawCircle(
                                    color = traj.genre.baseColor.copy(alpha = dotScale),
                                    radius = 4.dp.toPx() * dotScale,
                                    center = lastPoint
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = dotScale),
                                    radius = 2.dp.toPx() * dotScale,
                                    center = lastPoint
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (days.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                days.forEach { day ->
                    Text(
                        text = day,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun TasteMetricPill(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    Column(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textSecondary,
            letterSpacing = 0.6.sp
        )
    }
}

@Composable
private fun GenreAffinityBar(
    stat: GenreAffinityStat,
    rank: Int,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val percentageInt = stat.percentage.roundToInt().coerceIn(0, 100)
    val animatedFill by animateFloatAsState(
        targetValue = (stat.percentage / 100f).coerceIn(0.03f, 1f),
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "genreFill"
    )
    val rowBg = if (colors.isDark) {
        colors.bgSurfaceElevated.copy(alpha = 0.62f)
    } else {
        colors.bgSurfaceElevated.copy(alpha = 0.85f)
    }
    val rowBorder = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.14f else 0.18f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .border(0.6.dp, rowBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = String.format("%02d", rank),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textTertiary
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(stat.genre.baseColor)
                )
                Text(
                    text = stat.genre.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "$percentageInt%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(if (colors.isDark) Color(0x16FFFFFF) else Color(0x12000000))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFill)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                stat.genre.baseColor,
                                stat.genre.baseColor.copy(alpha = 0.72f)
                            )
                        )
                    )
            )
        }
    }
}

@Composable
fun AppActivityChart(
    breakdown: ActivityBreakdown,
    isHapticEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val days = breakdown.dailyActivity7Days
    if (days.isEmpty()) return

    val haptics = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    val series = remember(days) {
        listOf(
            Triple("Liked", Color(0xFF10B981), days.map { it.likedCount }),
            Triple("Skipped", Color(0xFF3B82F6), days.map { it.skippedCount }),
            Triple("Disliked", Color(0xFFEF4444), days.map { it.dislikedCount }),
            Triple("Saved", Color(0xFF8B5CF6), days.map { it.savedCount })
        )
    }

    var heldSeriesName by remember { mutableStateOf<String?>(null) }
    var scrubbedDayIndex by remember { mutableStateOf<Int?>(null) }

    val activeSeries = remember(series, heldSeriesName) {
        if (heldSeriesName == null) series else series.filter { it.first == heldSeriesName }
    }

    val totalsMap = remember(breakdown) {
        mapOf(
            "Liked" to breakdown.likedCount,
            "Skipped" to breakdown.skippedCount,
            "Disliked" to breakdown.dislikedCount,
            "Saved" to breakdown.bookmarkedCount
        )
    }

    val maxDayValue = remember(days, activeSeries) {
        val visibleMax = activeSeries.maxOfOrNull { (_, _, counts) -> counts.maxOrNull() ?: 0 } ?: 0
        visibleMax.coerceAtLeast(1)
    }

    val drawProgress = remember { Animatable(0f) }
    val chartKey = remember(breakdown) {
        days.joinToString("|") { "${it.dayLabel}:${it.likedCount},${it.skippedCount},${it.dislikedCount},${it.savedCount}" }
    }
    LaunchedEffect(chartKey) {
        drawProgress.snapTo(0f)
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing)
        )
    }

    val focusedDayIdx = scrubbedDayIndex ?: (days.lastIndex)

    Column(modifier = modifier.fillMaxWidth()) {
        if (scrubbedDayIndex != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = days[scrubbedDayIndex!!].dayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = "Total: ${days[scrubbedDayIndex!!].discoveredCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .pointerInput(days) {
                    val leftInsetPx = 10.dp.toPx()
                    val rightInsetPx = 28.dp.toPx()
                    val usableWidthPx = (size.width.toFloat() - leftInsetPx - rightInsetPx).coerceAtLeast(1f)
                    val stepXPx = if (days.size > 1) usableWidthPx / (days.size - 1) else 1f

                    fun xToIndex(x: Float): Int {
                        val clamped = (x - leftInsetPx).coerceIn(0f, usableWidthPx)
                        return (clamped / stepXPx).roundToInt().coerceIn(0, days.lastIndex)
                    }

                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset ->
                            val next = xToIndex(offset.x)
                            scrubbedDayIndex = next
                            if (isHapticEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDrag = { change, _ ->
                            val next = xToIndex(change.position.x)
                            if (next != scrubbedDayIndex) {
                                scrubbedDayIndex = next
                                if (isHapticEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        },
                        onDragEnd = { scrubbedDayIndex = null },
                        onDragCancel = { scrubbedDayIndex = null }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val chartWidth = size.width
                val chartHeight = size.height
                val leftInset = 10.dp.toPx()
                val rightInset = 28.dp.toPx()
                val usableWidth = (chartWidth - leftInset - rightInset).coerceAtLeast(1f)

                val gridLevels = listOf(0.25f, 0.5f, 0.7f, 0.95f)
                val gridDashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                gridLevels.forEach { level ->
                    val y = chartHeight * (1f - level)
                    drawLine(
                        color = colors.borderSubtle.copy(alpha = 0.5f),
                        start = Offset(leftInset, y),
                        end = Offset(leftInset + usableWidth, y),
                        strokeWidth = 1f,
                        pathEffect = gridDashEffect
                    )
                }

                val numPoints = days.size
                if (numPoints >= 2) {
                    val stepX = usableWidth / (numPoints - 1)
                    val clipRight = leftInset + usableWidth * drawProgress.value + if (drawProgress.value >= 0.99f) rightInset else 0f

                    clipRect(left = 0f, top = 0f, right = clipRight.coerceAtMost(chartWidth), bottom = chartHeight) {
                        activeSeries.forEach { (_, lineColor, counts) ->
                            val strokePath = Path()
                            val fillPath = Path()

                            val coords = counts.mapIndexed { idx, value ->
                                val x = leftInset + idx * stepX
                                val normalized = (0.06f + (value.toFloat() / maxDayValue.toFloat()) * 0.86f)
                                    .coerceIn(0.06f, 0.92f)
                                val y = chartHeight * (1f - normalized)
                                Offset(x, y)
                            }

                            strokePath.moveTo(coords[0].x, coords[0].y)
                            fillPath.moveTo(coords[0].x, coords[0].y)

                            for (i in 0 until coords.size - 1) {
                                val p0 = coords[i]
                                val p1 = coords[i + 1]
                                val midX = (p0.x + p1.x) / 2f

                                strokePath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                                fillPath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            }

                            fillPath.lineTo(coords.last().x, chartHeight)
                            fillPath.lineTo(coords.first().x, chartHeight)
                            fillPath.close()

                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        lineColor.copy(alpha = 0.16f),
                                        Color.Transparent
                                    ),
                                    startY = 0f,
                                    endY = chartHeight
                                )
                            )

                            drawPath(
                                path = strokePath,
                                color = lineColor,
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            )
                        }
                    }

                    // Scrub vertical crosshair line when holding & dragging along curve
                    scrubbedDayIndex?.let { sIdx ->
                        val scrubX = leftInset + sIdx * stepX
                        drawLine(
                            color = colors.textSecondary.copy(alpha = 0.45f),
                            start = Offset(scrubX, 4.dp.toPx()),
                            end = Offset(scrubX, chartHeight - 2.dp.toPx()),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                        )
                    }

                    if (drawProgress.value > 0.85f) {
                        val dotScale = ((drawProgress.value - 0.85f) / 0.15f).coerceIn(0f, 1f)
                        val nodeX = leftInset + focusedDayIdx * stepX

                        data class NodeLabel(
                            val name: String,
                            val value: Int,
                            val color: Color,
                            val y: Float
                        )

                        val nodeLabels = activeSeries.map { (name, lineColor, counts) ->
                            val value = counts.getOrElse(focusedDayIdx) { 0 }
                            val normalized = (0.06f + (value.toFloat() / maxDayValue.toFloat()) * 0.86f)
                                .coerceIn(0.06f, 0.92f)
                            val y = chartHeight * (1f - normalized)
                            val center = Offset(nodeX, y)

                            drawCircle(
                                color = lineColor.copy(alpha = 0.35f * dotScale),
                                radius = 7.dp.toPx() * dotScale,
                                center = center
                            )
                            drawCircle(
                                color = lineColor.copy(alpha = dotScale),
                                radius = 4.dp.toPx() * dotScale,
                                center = center
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = dotScale),
                                radius = 2.dp.toPx() * dotScale,
                                center = center
                            )

                            NodeLabel(name = name, value = value, color = lineColor, y = y)
                        }

                        // Adjust vertical label positions so equal/close day values never overlap
                        val minGap = 13.dp.toPx()
                        val sorted = nodeLabels.sortedBy { it.y }
                        val adjustedYs = FloatArray(sorted.size) { sorted[it].y }
                        for (i in 1 until sorted.size) {
                            if (adjustedYs[i] - adjustedYs[i - 1] < minGap) {
                                adjustedYs[i] = adjustedYs[i - 1] + minGap
                            }
                        }
                        val maxBottom = chartHeight - 8.dp.toPx()
                        if (adjustedYs.isNotEmpty() && adjustedYs.last() > maxBottom) {
                            val overflow = adjustedYs.last() - maxBottom
                            for (i in adjustedYs.indices) {
                                adjustedYs[i] = (adjustedYs[i] - overflow).coerceAtLeast(8.dp.toPx())
                            }
                            for (i in adjustedYs.size - 2 downTo 0) {
                                if (adjustedYs[i + 1] - adjustedYs[i] < minGap) {
                                    adjustedYs[i] = (adjustedYs[i + 1] - minGap).coerceAtLeast(6.dp.toPx())
                                }
                            }
                        }

                        val showNodeNumbers = heldSeriesName != null || scrubbedDayIndex != null
                        if (showNodeNumbers) {
                            val placeLeft = scrubbedDayIndex != null && focusedDayIdx >= days.lastIndex - 1
                            sorted.forEachIndexed { idx, item ->
                                val labelStr = "${item.value}"
                                val measured = textMeasurer.measure(
                                    text = labelStr,
                                    style = TextStyle(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = item.color.copy(alpha = dotScale)
                                    )
                                )
                                val textX = if (placeLeft) {
                                    (nodeX - 8.dp.toPx() - measured.size.width).coerceAtLeast(2f)
                                } else {
                                    (nodeX + 8.dp.toPx()).coerceAtMost(chartWidth - measured.size.width)
                                }
                                val textY = (adjustedYs[idx] - measured.size.height / 2f)
                                    .coerceIn(0f, chartHeight - measured.size.height)

                                drawText(
                                    textLayoutResult = measured,
                                    topLeft = Offset(textX, textY)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            days.forEachIndexed { idx, day ->
                val isFocused = idx == focusedDayIdx && scrubbedDayIndex != null
                Text(
                    text = day.dayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Normal,
                    color = if (isFocused) colors.textPrimary else colors.textSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            series.forEach { (label, lineColor, counts) ->
                val isHeld = heldSeriesName == label
                val displayCount = if (scrubbedDayIndex != null) {
                    counts.getOrElse(scrubbedDayIndex!!) { 0 }
                } else {
                    totalsMap[label] ?: 0
                }
                val chipScale by animateFloatAsState(
                    targetValue = if (isHeld) 1.06f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "statChipHoldScale"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = chipScale
                            scaleY = chipScale
                            alpha = if (heldSeriesName == null || isHeld) 1f else 0.45f
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isHeld) lineColor.copy(alpha = 0.16f) else Color.Transparent)
                        .border(
                            width = if (isHeld) 1.dp else 0.5.dp,
                            color = if (isHeld) lineColor else colors.borderSubtle.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .pointerInput(label) {
                            detectTapGestures(
                                onPress = {
                                    heldSeriesName = label
                                    if (isHapticEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    tryAwaitRelease()
                                    if (heldSeriesName == label) {
                                        heldSeriesName = null
                                    }
                                }
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(lineColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val showChipNumber = isHeld || scrubbedDayIndex != null
                    val sevenDaySum = counts.sum()
                    val chipCount = if (scrubbedDayIndex != null) displayCount else sevenDaySum
                    Text(
                        text = if (showChipNumber) "$label ($chipCount)" else label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isHeld) FontWeight.Bold else FontWeight.Medium,
                        color = if (isHeld) colors.textPrimary else colors.textSecondary
                    )
                }
            }
        }
    }
}
