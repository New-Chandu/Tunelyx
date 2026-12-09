package com.chandyou.tunelyx.ui.screens.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chandyou.tunelyx.data.TrackSearchGroup
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverSearchUiState
import kotlinx.coroutines.delay

@Composable
fun DiscoverSearchPanel(
    state: DiscoverSearchUiState,
    playingTrackId: String?,
    isPlaying: Boolean,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onPreviewGroup: (TrackSearchGroup) -> Unit,
    onPlayOnDeck: (TrackSearchGroup) -> Unit,
    onSeedRadio: (TrackSearchGroup) -> Unit,
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(state.isOpen) {
        if (state.isOpen) {
            delay(90L)
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(colors.bgSurfaceElevated)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp))
            .padding(14.dp)
    ) {
        // Unified themed search bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.cardBg)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp),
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
                    if (state.query.isEmpty()) {
                        Text(
                            text = "Search",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = colors.textPrimary,
                            fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(colors.accentGreen),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (state.query.isNotEmpty()) {
                    Icon(
                        imageVector = TunelyxIcons.Close,
                        contentDescription = "Clear",
                        tint = colors.textSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onQueryChange("") }
                    )
                }
            }

            Button(
                onClick = onSearch,
                enabled = state.query.isNotBlank() && !state.isSearching,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentGreen,
                    contentColor = colors.onAccent
                ),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.height(42.dp)
            ) {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.cardBg)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TunelyxIcons.Close,
                    contentDescription = "Close Search",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when {
            state.isSearching -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = colors.accentGreen,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            state.errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
            state.results.isNotEmpty() -> {
                val windowSpec = LocalTunelyxWindowSpec.current
                if (windowSpec.searchGridColumns > 1) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(windowSpec.searchGridColumns),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .appleOverscroll()
                    ) {
                        items(state.results, key = { it.primaryTrack.id }) { group ->
                            val isGroupPlaying = playingTrackId != null &&
                                group.tracksByProvider.values.any { it.id == playingTrackId } &&
                                isPlaying

                            Column {
                                SearchResultRow(
                                    group = group,
                                    isPlaying = isGroupPlaying,
                                    onPreview = { onPreviewGroup(group) },
                                    onOpenInDeck = { onPlayOnDeck(group) },
                                    onSeedRadio = { onSeedRadio(group) }
                                )
                                HorizontalDivider(
                                    color = colors.borderSubtle.copy(alpha = 0.45f),
                                    thickness = 0.6.dp,
                                    modifier = Modifier.padding(start = 62.dp)
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .appleOverscroll()
                    ) {
                        items(state.results, key = { it.primaryTrack.id }) { group ->
                            val isGroupPlaying = playingTrackId != null &&
                                group.tracksByProvider.values.any { it.id == playingTrackId } &&
                                isPlaying

                            SearchResultRow(
                                group = group,
                                isPlaying = isGroupPlaying,
                                onPreview = { onPreviewGroup(group) },
                                onOpenInDeck = { onPlayOnDeck(group) },
                                onSeedRadio = { onSeedRadio(group) }
                            )
                            HorizontalDivider(
                                color = colors.borderSubtle.copy(alpha = 0.45f),
                                thickness = 0.6.dp,
                                modifier = Modifier.padding(start = 62.dp)
                            )
                        }
                    }
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Search across JioSaavn, iTunes, and YT Music.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    group: TrackSearchGroup,
    isPlaying: Boolean,
    onPreview: () -> Unit,
    onOpenInDeck: () -> Unit,
    onSeedRadio: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val track = group.primaryTrack
    val context = LocalContext.current
    val thumbReq = remember(track.id, track.artworkUrl, context) {
        track.artworkUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(140)
                .crossfade(false)
                .build()
        }
    }
    val providerSummary = remember(group.matchedProviders) {
        group.matchedProviders.joinToString(" · ") { it.displayName }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenInDeck() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(track.coverGradient))
                .clickable { onPreview() },
            contentAlignment = Alignment.Center
        ) {
            if (thumbReq != null) {
                AsyncImage(
                    model = thumbReq,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isPlaying) Color(0x66000000) else Color(0x28000000)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) TunelyxIcons.Pause else TunelyxIcons.Play,
                    contentDescription = if (isPlaying) "Pause" else "Preview",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isPlaying) colors.accentGreen else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.displayArtists().joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = providerSummary,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.cardBg)
                .border(1.dp, colors.borderSubtle, CircleShape)
                .clickable { onSeedRadio() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TunelyxIcons.Radio,
                contentDescription = "Seed Radio",
                tint = colors.accentGreen,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
