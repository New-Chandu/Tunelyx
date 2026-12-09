package com.chandyou.tunelyx.ui.screens.discover

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.chandyou.tunelyx.data.ExternalPlayerHelper
import com.chandyou.tunelyx.data.InstalledMusicApp
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.theme.ArtworkAmbientHelper
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
fun TrackDetailsCardOverlay(
    track: Track,
    viewModel: DiscoverViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val colors = TunelyxTheme.colors
    val windowSpec = LocalTunelyxWindowSpec.current
    val separatedArtists = remember(track.id, track.artist, track.artists) { track.displayArtists() }
    val cachedAmbient = remember(track.artworkUrl) { ArtworkAmbientHelper.getCachedColor(track.artworkUrl) } ?: track.coverGradient.first()
    val isAutoAdvanceEnabled by viewModel.isAutoAdvanceEnabled.collectAsState()

    var isTitleExpanded by remember { mutableStateOf(false) }
    var isArtistExpanded by remember { mutableStateOf(false) }
    var isAlbumExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .shadow(
                elevation = 18.dp,
                shape = RoundedCornerShape(26.dp),
                ambientColor = cachedAmbient.copy(alpha = 0.35f),
                spotColor = if (colors.isDark) Color.Black else Color(0x33000000)
            )
            .clip(RoundedCornerShape(26.dp))
            .background(colors.bgSurfaceElevated)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        cachedAmbient.copy(alpha = if (colors.isDark) 0.14f else 0.08f),
                        Color.Transparent
                    )
                )
            )
            .border(1.dp, cachedAmbient.copy(alpha = if (colors.isDark) 0.28f else 0.18f), RoundedCornerShape(26.dp))
    ) {
        val closeButton: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (colors.isDark) Color(0x1EFFFFFF) else colors.bgSurface)
                    .border(0.6.dp, colors.borderSubtle, CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TunelyxIcons.Close,
                    contentDescription = "Close Details",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        val artworkBox: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { artSize ->
            Box(
                modifier = Modifier
                    .size(artSize)
                    .sharedKeyElement("art_${track.id}", true, sharedTransitionScope, animatedVisibilityScope)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(track.coverGradient))
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(20.dp))
            ) {
                if (!track.artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        val detailsBody: @Composable (Alignment.Horizontal) -> Unit = { align ->
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                textAlign = if (align == Alignment.CenterHorizontally) TextAlign.Center else TextAlign.Start,
                maxLines = if (isTitleExpanded) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .sharedKeyBounds("title_${track.id}", true, sharedTransitionScope, animatedVisibilityScope)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { isTitleExpanded = !isTitleExpanded }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = separatedArtists.joinToString(" • "),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary,
                textAlign = if (align == Alignment.CenterHorizontally) TextAlign.Center else TextAlign.Start,
                maxLines = if (isArtistExpanded) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .sharedKeyBounds("artist_${track.id}", true, sharedTransitionScope, animatedVisibilityScope)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { isArtistExpanded = !isArtistExpanded }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.bgGlass)
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = track.genre.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accentGreen
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.bgGlass)
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = track.provider.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                }
            }

            if (!track.album.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Album: ${track.album}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = if (isAlbumExpanded) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { isAlbumExpanded = !isAlbumExpanded }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            val chipArrangement = if (align == Alignment.CenterHorizontally) {
                Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
            } else {
                Arrangement.spacedBy(8.dp, Alignment.Start)
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = chipArrangement,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        viewModel.seedDiscoverFromTrack(track)
                        onDismiss()
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, colors.accentGreen),
                    modifier = Modifier.height(38.dp)
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Radio,
                        contentDescription = null,
                        tint = colors.accentGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Seed Radio",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.accentGreen
                    )
                }

                OutlinedButton(
                    onClick = { viewModel.setAutoAdvanceEnabled(!isAutoAdvanceEnabled) },
                    shape = CircleShape,
                    border = BorderStroke(
                        1.dp,
                        if (isAutoAdvanceEnabled) colors.accentGreen else colors.borderSubtle
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isAutoAdvanceEnabled) colors.accentGreen.copy(alpha = 0.14f) else Color.Transparent
                    ),
                    modifier = Modifier.height(38.dp)
                ) {
                    Icon(
                        imageVector = TunelyxIcons.ArrowUp,
                        contentDescription = null,
                        tint = if (isAutoAdvanceEnabled) colors.accentGreen else colors.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Auto Scroll",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isAutoAdvanceEnabled) colors.accentGreen else colors.textPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = chipArrangement,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                separatedArtists.forEach { individualArtist ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (colors.isDark) Color(0x18FFFFFF) else colors.bgSurface)
                            .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                            .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(colors.accentRed.copy(alpha = 0.16f))
                                .clickable {
                                    viewModel.blockArtist(individualArtist)
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = TunelyxIcons.Close,
                                contentDescription = "Block $individualArtist",
                                tint = colors.accentRed,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = individualArtist,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        if (windowSpec.useSideChrome && windowSpec.isCompactHeight) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    artworkBox(148.dp)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        closeButton()
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.Start
                    ) {
                        detailsBody(Alignment.Start)
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    closeButton()
                }
                Spacer(modifier = Modifier.height(6.dp))
                artworkBox(172.dp)
                Spacer(modifier = Modifier.height(16.dp))
                detailsBody(Alignment.CenterHorizontally)
            }
        }
    }
}

@Composable
fun SongSharePopupDialog(
    track: Track,
    onDismiss: () -> Unit,
    preferredExternalPlayerPackage: String? = null,
    onSetPreferredExternalPlayer: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val colors = TunelyxTheme.colors
    val shareUrl = remember(track.id) { track.platformShareUrl() }
    val installedMusicApps = remember(context) { ExternalPlayerHelper.detectInstalledMusicApps(context) }
    val validPreferredOption = remember(preferredExternalPlayerPackage) {
        ExternalPlayerHelper.findPlayerOption(preferredExternalPlayerPackage)
    }
    var showAppChooser by remember { mutableStateOf(false) }

    val handlePlayInApp = {
        when {
            validPreferredOption != null -> {
                ExternalPlayerHelper.launchTrackInApp(context, track, validPreferredOption.packageName)
                onDismiss()
            }
            installedMusicApps.size == 1 -> {
                ExternalPlayerHelper.launchTrackInApp(context, track, installedMusicApps.first().packageName)
                onDismiss()
            }
            installedMusicApps.isEmpty() -> {
                ExternalPlayerHelper.openGoogleSearchFallback(context, track)
                onDismiss()
            }
            else -> {
                showAppChooser = true
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurfaceElevated,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Share Song",
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Close,
                        contentDescription = "Close",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (colors.isDark) Color(0x18FFFFFF) else colors.bgSurface)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} • ${track.provider.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (colors.isDark) Color(0x12FFFFFF) else colors.bgSurface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = shareUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accentGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = handlePlayInApp,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.Play,
                            contentDescription = null,
                            tint = colors.accentGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (validPreferredOption != null) {
                                "Play in ${validPreferredOption.displayName}"
                            } else {
                                "Play in App"
                            },
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (validPreferredOption != null && installedMusicApps.size > 1) {
                        OutlinedButton(
                            onClick = {
                                onSetPreferredExternalPlayer(null)
                                showAppChooser = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.borderSubtle)
                        ) {
                            Text(
                                text = "Switch",
                                color = colors.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        action = Intent.ACTION_SEND
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "${track.title} - ${track.artist}")
                        putExtra(Intent.EXTRA_TEXT, "${track.title} by ${track.artist}\n$shareUrl")
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share Link"))
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = TunelyxIcons.Share,
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share Link", color = colors.onAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clip = ClipData.newPlainText("Song Link", shareUrl)
                    clipboard?.setPrimaryClip(clip)
                    onDismiss()
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                Text("Copy Link", color = colors.textPrimary, fontSize = 13.sp)
            }
        }
    )

    if (showAppChooser && installedMusicApps.isNotEmpty()) {
        ExternalMusicAppChooserDialog(
            track = track,
            apps = installedMusicApps,
            onDismiss = { showAppChooser = false },
            onJustOnce = { app ->
                showAppChooser = false
                ExternalPlayerHelper.launchTrackInApp(context, track, app.packageName)
                onDismiss()
            },
            onAlways = { app ->
                showAppChooser = false
                onSetPreferredExternalPlayer(app.packageName)
                ExternalPlayerHelper.launchTrackInApp(context, track, app.packageName)
                onDismiss()
            }
        )
    }
}

@Composable
internal fun ExternalMusicAppChooserDialog(
    track: Track,
    apps: List<InstalledMusicApp>,
    onDismiss: () -> Unit,
    onJustOnce: (InstalledMusicApp) -> Unit,
    onAlways: (InstalledMusicApp) -> Unit
) {
    val colors = TunelyxTheme.colors
    var selectedPkg by remember(apps, track.id) {
        val defaultPkg = apps.firstOrNull { app ->
            app.packageName.contains(
                when (track.provider) {
                    com.chandyou.tunelyx.model.MusicProvider.YOUTUBE_MUSIC -> "youtube.music"
                    com.chandyou.tunelyx.model.MusicProvider.JIOSAAVN -> "jiobeats"
                    com.chandyou.tunelyx.model.MusicProvider.ITUNES -> "apple"
                    com.chandyou.tunelyx.model.MusicProvider.AUTO -> "spotify"
                }
            )
        }?.packageName ?: apps.first().packageName
        mutableStateOf(defaultPkg)
    }
    val selectedApp = apps.firstOrNull { it.packageName == selectedPkg } ?: apps.first()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurfaceElevated,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Open with",
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Close,
                        contentDescription = "Close",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                apps.forEach { app ->
                    val isSelected = app.packageName == selectedApp.packageName
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) colors.accentGreen.copy(alpha = 0.14f)
                                else if (colors.isDark) Color(0x14FFFFFF) else colors.bgSurface
                            )
                            .border(
                                1.dp,
                                if (isSelected) colors.accentGreen else colors.borderSubtle,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedPkg = app.packageName }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (app.icon != null) {
                            AsyncImage(
                                model = app.icon,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(colors.accentGreen.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = TunelyxIcons.MusicNote,
                                    contentDescription = null,
                                    tint = colors.accentGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Text(
                            text = app.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        if (isSelected) {
                            Icon(
                                imageVector = TunelyxIcons.Check,
                                contentDescription = null,
                                tint = colors.accentGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAlways(selectedApp) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Always", color = colors.onAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = { onJustOnce(selectedApp) },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                Text("Just once", color = colors.textPrimary, fontSize = 13.sp)
            }
        }
    )
}
