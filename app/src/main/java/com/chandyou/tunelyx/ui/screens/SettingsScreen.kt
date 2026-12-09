package com.chandyou.tunelyx.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.ui.animations.AboutSettingsButton
import com.chandyou.tunelyx.ui.animations.AppearanceSettingsButton
import com.chandyou.tunelyx.ui.animations.FilterListSettingsButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.animations.PlaybackSettingsButton
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.ActiveSubScreen
import com.chandyou.tunelyx.viewmodel.ImportMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PendingSettingsDataAction(
    val title: String,
    val description: String,
    val confirmLabel: String,
    val isDestructive: Boolean,
    val onConfirm: () -> Unit
)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigateToSubScreen: (ActiveSubScreen) -> Unit,
    onOpenPreferences: () -> Unit = {},
    audioCacheUsageBytes: Long = 0L,
    onClearCache: () -> Unit = {},
    onResetHistory: () -> Unit = {},
    onResetLiked: () -> Unit = {},
    onResetBookmarks: () -> Unit = {},
    onResetSkipped: () -> Unit = {},
    onResetDisliked: () -> Unit = {},
    onResetAllData: () -> Unit = {},
    onExportBackupToWriter: ((Writer) -> Unit)? = null,
    onImportFromText: (suspend (String, ImportMode) -> Result<String>)? = null,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors

    var pendingAction by remember { mutableStateOf<PendingSettingsDataAction?>(null) }
    var isDataExpanded by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var backupMessage by remember { mutableStateOf<String?>(null) }
    var pendingImportContent by remember { mutableStateOf<String?>(null) }
    var selectedImportMode by remember { mutableStateOf(ImportMode.MERGE) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val exporter = onExportBackupToWriter
        if (uri != null && exporter != null) {
            coroutineScope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try {
                        val opened = context.contentResolver.openOutputStream(uri)
                        if (opened == null) {
                            "Export failed: unable to open file stream."
                        } else {
                            opened.writer(Charsets.UTF_8).use { writer ->
                                exporter(writer)
                            }
                            "Data exported successfully."
                        }
                    } catch (e: Exception) {
                        "Export failed: ${e.localizedMessage ?: "disk error"}"
                    }
                }
                backupMessage = msg
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && onImportFromText != null) {
            coroutineScope.launch {
                val result = withContext(Dispatchers.IO) {
                    try {
                        val text = context.contentResolver.openInputStream(uri)?.use { input ->
                            input.bufferedReader().readText()
                        }
                        Result.success(text)
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                }
                result.onSuccess { text ->
                    if (!text.isNullOrBlank()) {
                        pendingImportContent = text
                    } else {
                        backupMessage = "Import failed: selected file was empty."
                    }
                }.onFailure { e ->
                    backupMessage = "Import failed: ${e.localizedMessage ?: "file read error"}"
                }
            }
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (isDataExpanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
        label = "dataChevron"
    )
    val dividerColor = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.08f else 0.10f)
    val subDividerColor = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.06f else 0.08f)
    val windowSpec = LocalTunelyxWindowSpec.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgBase)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = windowSpec.maxSettingsWidth)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = TunelyxIcons.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontSize = 25.sp,
                color = colors.textPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = windowSpec.maxSettingsWidth)
                .fillMaxWidth()
                .appleOverscroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .animateContentSize(
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
                )
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "PREFERENCES",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.textSecondary,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        SettingsListRow(
            title = "Discovery Preferences",
            onClick = onOpenPreferences,
            iconSlot = {
                Icon(
                    imageVector = TunelyxIcons.Tune,
                    contentDescription = null,
                    tint = colors.accentGreen,
                    modifier = Modifier.size(22.dp)
                )
            }
        )
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

        SettingsListRow(
            title = "Appearance",
            onClick = { onNavigateToSubScreen(ActiveSubScreen.APPEARANCE) },
            iconSlot = {
                AppearanceSettingsButton(
                    onClick = { onNavigateToSubScreen(ActiveSubScreen.APPEARANCE) },
                    touchSize = 36.dp,
                    iconSize = 24.dp,
                    palette = MusicInteractionPalette(
                        active = colors.accentGreen,
                        inactive = colors.accentGreen,
                        ripple = colors.accentGreenGlow
                    )
                )
            }
        )
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

        SettingsListRow(
            title = "Playback",
            onClick = { onNavigateToSubScreen(ActiveSubScreen.PLAYBACK) },
            iconSlot = {
                PlaybackSettingsButton(
                    onClick = { onNavigateToSubScreen(ActiveSubScreen.PLAYBACK) },
                    touchSize = 36.dp,
                    iconSize = 24.dp,
                    palette = MusicInteractionPalette(
                        active = colors.accentGreen,
                        inactive = colors.accentGreen,
                        ripple = colors.accentGreenGlow
                    )
                )
            }
        )
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

        SettingsListRow(
            title = "Filter List",
            onClick = { onNavigateToSubScreen(ActiveSubScreen.FILTER_LIST) },
            iconSlot = {
                FilterListSettingsButton(
                    onClick = { onNavigateToSubScreen(ActiveSubScreen.FILTER_LIST) },
                    touchSize = 36.dp,
                    iconSize = 24.dp,
                    palette = MusicInteractionPalette(
                        active = colors.accentGreen,
                        inactive = colors.accentGreen,
                        ripple = colors.accentGreenGlow
                    )
                )
            }
        )
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

        SettingsListRow(
            title = "Discord",
            onClick = { onNavigateToSubScreen(ActiveSubScreen.DISCORD) },
            iconSlot = {
                Box(
                    modifier = Modifier.size(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Discord,
                        contentDescription = "Discord",
                        tint = colors.accentGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        )
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

        SettingsListRow(
            title = "About",
            onClick = { onNavigateToSubScreen(ActiveSubScreen.ABOUT) },
            iconSlot = {
                AboutSettingsButton(
                    onClick = { onNavigateToSubScreen(ActiveSubScreen.ABOUT) },
                    touchSize = 36.dp,
                    iconSize = 24.dp,
                    palette = MusicInteractionPalette(
                        active = colors.accentGreen,
                        inactive = colors.accentGreen,
                        ripple = colors.accentGreenGlow
                    )
                )
            }
        )
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

        Spacer(modifier = Modifier.height(28.dp))

        if (onExportBackupToWriter != null || onImportFromText != null) {
            Text(
                text = "BACKUP",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            if (onExportBackupToWriter != null) {
                SettingsListRow(
                    title = "Export Data",
                    onClick = {
                        val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportLauncher.launch("tunelyx_backup_$timestamp.json")
                    },
                    iconSlot = {
                        Icon(
                            imageVector = TunelyxIcons.Export,
                            contentDescription = null,
                            tint = colors.accentGreen,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                )
                HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            }

            if (onImportFromText != null) {
                SettingsListRow(
                    title = "Import Data",
                    onClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    iconSlot = {
                        Icon(
                            imageVector = TunelyxIcons.Import,
                            contentDescription = null,
                            tint = colors.accentGreen,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                )
                HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            }

            if (!backupMessage.isNullOrBlank()) {
                Text(
                    text = backupMessage!!,
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 12.sp,
                    color = colors.accentGreen,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }

        Text(
            text = "DATA & STORAGE",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.textSecondary,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isDataExpanded = !isDataExpanded }
                .padding(vertical = 17.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier.size(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Storage,
                        contentDescription = null,
                        tint = colors.accentGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = "Manage Storage & Cache",
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    letterSpacing = (-0.2).sp
                )
            }
            Icon(
                imageVector = TunelyxIcons.ChevronDown,
                contentDescription = if (isDataExpanded) "Collapse" else "Expand",
                tint = colors.textSecondary.copy(alpha = 0.7f),
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation)
            )
        }
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

        AnimatedVisibility(
            visible = isDataExpanded,
            enter = fadeIn(tween(150)) + expandVertically(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)
            ),
            exit = fadeOut(tween(120)) + shrinkVertically(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)
            )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val cacheLabel = remember(audioCacheUsageBytes) {
                    val mb = audioCacheUsageBytes / (1024.0 * 1024.0)
                    when {
                        audioCacheUsageBytes <= 0L -> "0 MB"
                        mb < 1.0 -> "${(audioCacheUsageBytes / 1024L).coerceAtLeast(1L)} KB"
                        else -> String.format("%.1f MB", mb)
                    }
                }
                SettingsDataActionRow(
                    title = "Clear Cached Songs · $cacheLabel",
                    actionLabel = "Clear",
                    isDestructive = false,
                    onClick = {
                        pendingAction = PendingSettingsDataAction(
                            title = "Clear Cached Songs",
                            description = "Clears temporarily cached preview streams ($cacheLabel) and deck data. Your library remains intact.",
                            confirmLabel = "Clear Cache",
                            isDestructive = false,
                            onConfirm = onClearCache
                        )
                    }
                )
                HorizontalDivider(color = subDividerColor, thickness = 0.6.dp)

                SettingsDataActionRow(
                    title = "Reset Liked Songs",
                    actionLabel = "Reset",
                    isDestructive = true,
                    onClick = {
                        pendingAction = PendingSettingsDataAction(
                            title = "Reset Liked Songs",
                            description = "Removes all liked songs from history and library without touching bookmarks.",
                            confirmLabel = "Reset",
                            isDestructive = true,
                            onConfirm = onResetLiked
                        )
                    }
                )
                HorizontalDivider(color = subDividerColor, thickness = 0.6.dp)

                SettingsDataActionRow(
                    title = "Reset Bookmarks",
                    actionLabel = "Reset",
                    isDestructive = true,
                    onClick = {
                        pendingAction = PendingSettingsDataAction(
                            title = "Reset Bookmarks",
                            description = "Removes in-app bookmarked and imported songs while keeping liked songs.",
                            confirmLabel = "Reset",
                            isDestructive = true,
                            onConfirm = onResetBookmarks
                        )
                    }
                )
                HorizontalDivider(color = subDividerColor, thickness = 0.6.dp)

                SettingsDataActionRow(
                    title = "Clear Skipped Tracks",
                    actionLabel = "Clear",
                    isDestructive = false,
                    onClick = {
                        pendingAction = PendingSettingsDataAction(
                            title = "Clear Skipped Tracks",
                            description = "Removes cooldown history for skipped songs so they can return to discovery immediately.",
                            confirmLabel = "Clear Skipped",
                            isDestructive = false,
                            onConfirm = onResetSkipped
                        )
                    }
                )
                HorizontalDivider(color = subDividerColor, thickness = 0.6.dp)

                SettingsDataActionRow(
                    title = "Reset Disliked Songs",
                    actionLabel = "Reset",
                    isDestructive = false,
                    onClick = {
                        pendingAction = PendingSettingsDataAction(
                            title = "Reset Disliked Songs",
                            description = "Unbans previously disliked tracks so they can appear in discovery again.",
                            confirmLabel = "Unban All",
                            isDestructive = false,
                            onConfirm = onResetDisliked
                        )
                    }
                )
                HorizontalDivider(color = subDividerColor, thickness = 0.6.dp)

                SettingsDataActionRow(
                    title = "Reset Complete History",
                    actionLabel = "Reset",
                    isDestructive = true,
                    onClick = {
                        pendingAction = PendingSettingsDataAction(
                            title = "Reset Complete History",
                            description = "Clears swipe history and resets genre and artist affinity scores while preserving bookmarked library tracks.",
                            confirmLabel = "Reset History",
                            isDestructive = true,
                            onConfirm = onResetHistory
                        )
                    }
                )
                HorizontalDivider(color = subDividerColor, thickness = 0.6.dp)

                SettingsDataActionRow(
                    title = "Erase All App Data",
                    actionLabel = "Erase",
                    isDestructive = true,
                    onClick = {
                        pendingAction = PendingSettingsDataAction(
                            title = "Erase All App Data",
                            description = "Resets Tunelyx to a clean state, deleting all preferences, library tracks, and history.",
                            confirmLabel = "Erase All Data",
                            isDestructive = true,
                            onConfirm = onResetAllData
                        )
                    }
                )
                HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
        }
    }

    val importPayload = pendingImportContent
    val importHandler = onImportFromText
    if (importPayload != null && importHandler != null) {
        AlertDialog(
            onDismissRequest = { pendingImportContent = null },
            title = {
                Text(
                    text = "Import Songs & Data",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selectedImportMode == ImportMode.MERGE) colors.bgSurfaceElevated else Color.Transparent)
                            .border(
                                width = if (selectedImportMode == ImportMode.MERGE) 1.5.dp else 1.dp,
                                color = if (selectedImportMode == ImportMode.MERGE) colors.accentGreen else colors.borderSubtle,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedImportMode = ImportMode.MERGE }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Merge with existing library",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selectedImportMode == ImportMode.MERGE) FontWeight.Bold else FontWeight.Medium,
                            color = colors.textPrimary
                        )
                        if (selectedImportMode == ImportMode.MERGE) {
                            Icon(
                                imageVector = TunelyxIcons.Check,
                                contentDescription = "Selected",
                                tint = colors.accentGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selectedImportMode == ImportMode.REPLACE) colors.bgSurfaceElevated else Color.Transparent)
                            .border(
                                width = if (selectedImportMode == ImportMode.REPLACE) 1.5.dp else 1.dp,
                                color = if (selectedImportMode == ImportMode.REPLACE) colors.accentRed else colors.borderSubtle,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedImportMode = ImportMode.REPLACE }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Replace existing library",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selectedImportMode == ImportMode.REPLACE) FontWeight.Bold else FontWeight.Medium,
                            color = colors.accentRed.takeIf { selectedImportMode == ImportMode.REPLACE } ?: colors.textPrimary
                        )
                        if (selectedImportMode == ImportMode.REPLACE) {
                            Icon(
                                imageVector = TunelyxIcons.Check,
                                contentDescription = "Selected",
                                tint = colors.accentRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val mode = selectedImportMode
                        pendingImportContent = null
                        coroutineScope.launch {
                            val result = importHandler(importPayload, mode)
                            backupMessage = result.getOrElse { "Import error: ${it.localizedMessage}" }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentGreen,
                        contentColor = colors.onAccent
                    )
                ) {
                    Text("Import", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Button(
                    onClick = { pendingImportContent = null },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = colors.textSecondary
                    )
                ) {
                    Text("Cancel")
                }
            },
            containerColor = colors.bgSurfaceElevated,
            shape = RoundedCornerShape(18.dp)
        )
    }

    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            icon = {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (action.isDestructive) colors.dislikeRed.copy(alpha = 0.15f) else colors.accentGreenGlow),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (action.isDestructive) TunelyxIcons.Delete else TunelyxIcons.Storage,
                        contentDescription = null,
                        tint = if (action.isDestructive) colors.dislikeRed else colors.accentGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
            },
            title = {
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    fontSize = 17.sp
                )
            },
            text = {
                Text(
                    text = action.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val confirmAction = action.onConfirm
                        pendingAction = null
                        confirmAction()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (action.isDestructive) colors.dislikeRed else colors.accentGreen,
                        contentColor = if (action.isDestructive) Color.White else colors.onAccent
                    )
                ) {
                    Text(action.confirmLabel, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            },
            dismissButton = {
                Button(
                    onClick = { pendingAction = null },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.cardBg,
                        contentColor = colors.textPrimary
                    )
                ) {
                    Text("Cancel", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                }
            },
            containerColor = colors.bgSurfaceElevated,
            shape = RoundedCornerShape(20.dp)
        )
    }
}

@Composable
private fun SettingsListRow(
    title: String,
    onClick: () -> Unit,
    iconSlot: @Composable () -> Unit
) {
    val colors = TunelyxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "settingsListRowScale"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 17.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier.size(36.dp),
                contentAlignment = Alignment.Center
            ) {
                iconSlot()
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                letterSpacing = (-0.2).sp,
                modifier = Modifier.weight(1f)
            )
        }
        Icon(
            imageVector = TunelyxIcons.ChevronRight,
            contentDescription = null,
            tint = colors.textSecondary.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsDataActionRow(
    title: String,
    actionLabel: String,
    isDestructive: Boolean,
    onClick: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "dataActionRowScale"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Button(
            onClick = onClick,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isDestructive) colors.dislikeRed.copy(alpha = 0.15f) else colors.bgSurfaceElevated,
                contentColor = if (isDestructive) colors.dislikeRed else colors.textPrimary
            ),
            modifier = Modifier
                .scale(scale)
                .height(32.dp),
            interactionSource = interaction
        ) {
            Text(actionLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
