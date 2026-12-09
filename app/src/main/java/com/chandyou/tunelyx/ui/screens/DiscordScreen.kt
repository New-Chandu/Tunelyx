package com.chandyou.tunelyx.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.chandyou.tunelyx.discord.DiscordConnectionState
import com.chandyou.tunelyx.discord.DiscordPresenceCoordinator
import com.chandyou.tunelyx.discord.DiscordRpcConfig
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.components.DiscordLoginWebViewDialog
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscordScreen(
    viewModel: DiscoverViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val connectionState by viewModel.discordConnectionState.collectAsState()
    val config by viewModel.discordConfig.collectAsState()
    val userName by viewModel.userName.collectAsState()
    val activeTrack by viewModel.audioEngine.currentTrack.collectAsState()
    val isPlaying by viewModel.audioEngine.isPlaying.collectAsState()
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()

    var showWebViewLogin by remember { mutableStateOf(false) }
    var showTokenFallback by remember { mutableStateOf(false) }
    var tokenInput by remember { mutableStateOf("") }
    var isAuthenticating by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var scrollingDraft by remember(config.scrollingText) { mutableStateOf(config.scrollingText) }
    var appIdDraft by remember(config.applicationId) { mutableStateOf(config.applicationId) }

    val dividerColor = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.08f else 0.10f)
    val activeFill = if (colors.isDark) Color(0xFFF0F1EB) else Color(0xFF0F172A)
    val activeInk = if (colors.isDark) Color(0xFF111312) else Color(0xFFF8FAFC)
    val isLoggedIn = connectionState !is DiscordConnectionState.LoggedOut

    fun submitCapturedToken(token: String) {
        val candidate = token.trim()
        if (candidate.isEmpty() || isAuthenticating) return
        isAuthenticating = true
        authError = null
        coroutineScope.launch {
            val res = viewModel.loginDiscordWithToken(candidate)
            isAuthenticating = false
            if (res.success) {
                tokenInput = ""
                showTokenFallback = false
            } else {
                authError = res.errorMessage ?: "Sign in failed."
            }
        }
    }

    if (showWebViewLogin) {
        DiscordLoginWebViewDialog(
            onDismiss = { showWebViewLogin = false },
            onTokenCaptured = { capturedToken ->
                showWebViewLogin = false
                submitCapturedToken(capturedToken)
            }
        )
    }

    val windowSpec = LocalTunelyxWindowSpec.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgBase)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Pinned header bar with right-aligned Login / Logout action
        Row(
            modifier = Modifier
                .widthIn(max = windowSpec.maxSettingsWidth)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = TunelyxIcons.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Discord",
                    style = MaterialTheme.typography.headlineMedium,
                    fontSize = 25.sp,
                    color = colors.textPrimary
                )
            }

            Button(
                onClick = {
                    if (isLoggedIn) {
                        authError = null
                        viewModel.logoutDiscord()
                    } else {
                        authError = null
                        showWebViewLogin = true
                    }
                },
                enabled = !isAuthenticating,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLoggedIn) colors.bgSurfaceElevated else colors.accentGreen,
                    contentColor = if (isLoggedIn) colors.accentRed else colors.onAccent,
                    disabledContainerColor = colors.bgSurfaceElevated,
                    disabledContentColor = colors.textTertiary
                ),
                modifier = Modifier.height(34.dp)
            ) {
                if (isAuthenticating) {
                    CircularProgressIndicator(
                        color = if (isLoggedIn) colors.accentRed else colors.onAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Text(
                        text = if (isLoggedIn) "Logout" else "Login",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = windowSpec.maxSettingsWidth)
                .fillMaxWidth()
                .appleOverscroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            if (authError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = authError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.accentRed
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            DiscordPresencePreviewCard(
                connectionState = connectionState,
                userName = userName,
                config = config.copy(
                    scrollingText = scrollingDraft.ifBlank { config.scrollingText },
                    applicationId = appIdDraft
                ),
                activeTrack = activeTrack,
                isPlaying = isPlaying,
                sessionStartEpochMs = viewModel.discordRpcManager.sessionStartEpochMs
            )

            Spacer(modifier = Modifier.height(22.dp))
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "PRESENCE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            DiscordToggleRow(
                title = "Rich Presence",
                checked = config.enabled,
                onCheckedChange = { viewModel.setDiscordRpcEnabled(it) }
            )
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

            DiscordToggleRow(
                title = "Show Playing Track",
                checked = config.showPlayingSong,
                onCheckedChange = { viewModel.setDiscordShowPlayingSong(it) }
            )
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

            DiscordToggleRow(
                title = "Show Cover",
                checked = config.showCover,
                onCheckedChange = { viewModel.setDiscordShowCover(it) }
            )
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

            DiscordToggleRow(
                title = "Show Scrolling Status",
                checked = config.showScrollingStatus,
                onCheckedChange = { viewModel.setDiscordShowScrollingStatus(it) }
            )
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "ACTIVITY TYPE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            val activityTypes = remember {
                listOf(
                    2 to "Listening to",
                    0 to "Playing",
                    3 to "Watching",
                    5 to "Competing in"
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activityTypes.forEach { (typeId, label) ->
                    DiscordOptionChip(
                        label = label,
                        isSelected = config.activityType == typeId,
                        activeFill = activeFill,
                        activeInk = activeInk,
                        onClick = { viewModel.setDiscordActivityType(typeId) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "SCROLLING STATUS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.cardBg)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = scrollingDraft,
                        onValueChange = { if (it.length <= 64) scrollingDraft = it.replace("\n", "") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(colors.accentGreen),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                viewModel.setDiscordScrollingText(scrollingDraft)
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (scrollingDraft.trim() != config.scrollingText && scrollingDraft.isNotBlank()) {
                    Button(
                        onClick = {
                            viewModel.setDiscordScrollingText(scrollingDraft)
                            focusManager.clearFocus()
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentGreen,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "STATUS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            val statuses = remember {
                listOf(
                    "online" to "Online",
                    "idle" to "Idle",
                    "dnd" to "Do Not Disturb"
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                statuses.forEach { (value, label) ->
                    DiscordOptionChip(
                        label = label,
                        isSelected = config.presenceStatus == value,
                        activeFill = activeFill,
                        activeInk = activeInk,
                        onClick = { viewModel.setDiscordPresenceStatus(value) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "APPLICATION ID",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.cardBg)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = appIdDraft,
                        onValueChange = { raw ->
                            appIdDraft = raw.filter(Char::isDigit).take(32)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(colors.accentGreen),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                viewModel.setDiscordApplicationId(appIdDraft)
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (appIdDraft.trim() != config.applicationId) {
                    Button(
                        onClick = {
                            viewModel.setDiscordApplicationId(appIdDraft)
                            focusManager.clearFocus()
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentGreen,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (!isLoggedIn) {
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showTokenFallback = !showTokenFallback }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (showTokenFallback) "Hide Login via Token" else "Login via Token",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary
                    )
                }

                AnimatedVisibility(
                    visible = showTokenFallback,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "TOKEN",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary,
                            letterSpacing = 0.6.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.cardBg)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 13.dp)
                        ) {
                            BasicTextField(
                                value = tokenInput,
                                onValueChange = {
                                    tokenInput = it.trim()
                                    if (authError != null) authError = null
                                },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(colors.accentGreen),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { focusManager.clearFocus() }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                submitCapturedToken(tokenInput)
                            },
                            enabled = tokenInput.isNotBlank() && !isAuthenticating,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.bgSurfaceElevated,
                                contentColor = colors.textPrimary,
                                disabledContainerColor = colors.bgSurfaceElevated,
                                disabledContentColor = colors.textTertiary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                        ) {
                            Text(
                                text = "Verify Token",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun DiscordPresencePreviewCard(
    connectionState: DiscordConnectionState,
    userName: String,
    config: DiscordRpcConfig,
    activeTrack: Track?,
    isPlaying: Boolean,
    sessionStartEpochMs: Long
) {
    val isDarkSurface = TunelyxTheme.colors.isDark
    val discordSurface = if (isDarkSurface) Color(0xFF1E1F22) else Color(0xFFF2F3F5)
    val discordCardInner = if (isDarkSurface) Color(0xFF2B2D31) else Color(0xFFFFFFFF)
    val discordBorder = if (isDarkSurface) Color(0xFF35373C) else Color(0xFFE3E5E8)
    val discordPrimaryInk = if (isDarkSurface) Color(0xFFF2F3F5) else Color(0xFF060607)
    val discordSecondaryInk = if (isDarkSurface) Color(0xFFB5BAC1) else Color(0xFF4E5058)
    val discordMutedInk = if (isDarkSurface) Color(0xFF949BA4) else Color(0xFF6D6F78)
    val discordBlurple = Color(0xFF5865F2)

    var nowEpochMs by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(sessionStartEpochMs) {
        while (true) {
            nowEpochMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(1_000L)
        }
    }
    val elapsedLabel = remember(nowEpochMs, sessionStartEpochMs) {
        val totalSec = ((nowEpochMs - sessionStartEpochMs) / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        if (hours > 0L) {
            String.format("%d:%02d:%02d elapsed", hours, mins, secs)
        } else {
            String.format("%02d:%02d elapsed", mins, secs)
        }
    }

    val accountHandle = when (connectionState) {
        is DiscordConnectionState.Connected -> connectionState.accountName
        is DiscordConnectionState.Connecting -> connectionState.accountName ?: userName.ifBlank { "Listener" }
        is DiscordConnectionState.Disconnected -> connectionState.accountName
        DiscordConnectionState.LoggedOut -> userName.ifBlank { "Listener" }
    }
    val statusDotColor = when (config.presenceStatus) {
        "idle" -> Color(0xFFF0B232)
        "dnd" -> Color(0xFFF23F43)
        else -> Color(0xFF23A55A)
    }

    val verbUpper = DiscordPresenceCoordinator.activityVerbLabel(config.activityType).uppercase()
    val showingTrack = activeTrack != null && config.enabled && config.showPlayingSong && (isPlaying || !config.showScrollingStatus)
    val showSampleTrack = config.enabled && config.showPlayingSong && activeTrack == null && !config.showScrollingStatus

    val displayTitle = when {
        !config.enabled -> accountHandle
        showingTrack -> activeTrack!!.title
        config.showScrollingStatus -> config.scrollingText.ifBlank { "Scrolling through tracks" }
        showSampleTrack -> "Kesariya"
        else -> "Discovering tracks"
    }
    val displayArtist = when {
        !config.enabled -> null
        showingTrack -> activeTrack!!.artist
        config.showScrollingStatus -> "Discovering music"
        showSampleTrack -> "Pritam, Arijit Singh"
        else -> null
    }
    val displayAlbum = when {
        showingTrack -> activeTrack!!.album?.takeIf { it.isNotBlank() }
        showSampleTrack -> "Brahmastra"
        else -> null
    }
    val artworkUrl = if (showingTrack) activeTrack!!.artworkUrl else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
            .clip(RoundedCornerShape(14.dp))
            .background(discordSurface)
            .border(1.dp, discordBorder, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        // Discord profile mini strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(modifier = Modifier.size(34.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(discordBlurple),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = TunelyxIcons.Discord,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(discordSurface)
                        .padding(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                }
            }
            Text(
                text = accountHandle,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = discordPrimaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (config.enabled) {
            val previewContext = LocalContext.current
            fun openExternalLink(rawUrl: String) {
                runCatching {
                    previewContext.startActivity(
                        android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(rawUrl)
                        )
                    )
                }
            }
            val songUrl = when {
                showingTrack -> activeTrack!!.platformShareUrl()
                showSampleTrack -> "https://music.apple.com/search?term=Kesariya%20Arijit%20Singh"
                else -> DiscordPresenceCoordinator.TUNELYX_REPO_URL
            }

            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(discordCardInner)
                    .padding(12.dp)
            ) {
                Text(
                    text = "$verbUpper TUNELYX",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    color = discordSecondaryInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { openExternalLink(DiscordPresenceCoordinator.TUNELYX_REPO_URL) }
                        .padding(vertical = 2.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                    ) {
                        androidx.compose.animation.Crossfade(
                            targetState = config.showCover && (showingTrack || showSampleTrack),
                            label = "discordPreviewArtwork"
                        ) { showCoverArt ->
                            if (showCoverArt) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(discordSurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!artworkUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = artworkUrl,
                                            contentDescription = displayTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = TunelyxIcons.Discord,
                                            contentDescription = null,
                                            tint = discordBlurple,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(discordBlurple.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = TunelyxIcons.Discord,
                                        contentDescription = null,
                                        tint = discordBlurple,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayTitle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = discordPrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(enabled = (showingTrack || showSampleTrack || config.showScrollingStatus)) {
                                    openExternalLink(songUrl)
                                }
                        )
                        if (displayArtist != null) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = displayArtist,
                                fontSize = 12.5.sp,
                                color = discordSecondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (displayAlbum != null) {
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = displayAlbum,
                                fontSize = 11.5.sp,
                                color = discordMutedInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (config.enabled) {
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = elapsedLabel,
                                fontSize = 11.sp,
                                color = discordMutedInk,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscordToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = TunelyxTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accentGreen,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.bgSurfaceElevated,
                uncheckedBorderColor = colors.borderSubtle
            )
        )
    }
}

@Composable
private fun DiscordOptionChip(
    label: String,
    isSelected: Boolean,
    activeFill: Color,
    activeInk: Color,
    onClick: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.93f
            isSelected -> 1.02f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "discordOptionScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) activeFill else colors.cardBg,
        animationSpec = tween(durationMillis = 180),
        label = "discordOptionBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) activeFill else colors.borderSubtle,
        animationSpec = tween(durationMillis = 180),
        label = "discordOptionBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) activeInk else colors.textSecondary,
        animationSpec = tween(durationMillis = 180),
        label = "discordOptionInk"
    )

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontSize = 12.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}
