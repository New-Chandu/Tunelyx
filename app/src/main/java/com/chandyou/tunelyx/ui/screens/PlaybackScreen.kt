package com.chandyou.tunelyx.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.data.ExternalPlayerHelper
import com.chandyou.tunelyx.data.LyricsProvider
import com.chandyou.tunelyx.data.LyricsTranslateTarget
import com.chandyou.tunelyx.model.HapticIntensity
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.PreloadMode
import com.chandyou.tunelyx.model.SleepTimerOption
import com.chandyou.tunelyx.model.StreamBufferPreset
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaybackScreen(
    viewModel: DiscoverViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val isHapticEnabled by viewModel.isHapticEnabled.collectAsState()
    val hapticIntensity by viewModel.hapticIntensity.collectAsState()
    val currentProvider by viewModel.musicProvider.collectAsState()
    val preloadMode by viewModel.preloadMode.collectAsState()
    val streamBufferPreset by viewModel.streamBufferPreset.collectAsState()
    val diskCacheLimitMb by viewModel.diskCacheLimitMb.collectAsState()
    val sleepTimerOption by viewModel.sleepTimerOption.collectAsState()
    val sleepTimerRemainingSeconds by viewModel.sleepTimerRemainingSeconds.collectAsState()
    val lyricsTranslateTarget by viewModel.lyricsTranslateTarget.collectAsState()
    val lyricsOffsetMs by viewModel.lyricsOffsetMs.collectAsState()
    val lyricsProviderOrder by viewModel.lyricsProviderOrder.collectAsState()
    val enabledLyricsProviders by viewModel.enabledLyricsProviders.collectAsState()
    val preferredExternalPlayerPackage by viewModel.preferredExternalPlayerPackage.collectAsState()
    val view = LocalView.current

    val dividerColor = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.08f else 0.10f)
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
                text = "Playback",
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
        ) {
            Spacer(modifier = Modifier.height(10.dp))

        // 1. Default Music Provider
        SectionHeaderLabel("DEFAULT MUSIC PROVIDER")
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, CircleShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MusicProvider.entries.forEach { provider ->
                PlaybackSegmentButton(
                    text = provider.displayName,
                    isSelected = currentProvider == provider,
                    onClick = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setMusicProvider(provider)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(18.dp))

        // 2. Sleep Timer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeaderLabel("SLEEP TIMER")
            val remaining = sleepTimerRemainingSeconds
            val timerStatusText = when {
                sleepTimerOption == SleepTimerOption.END_OF_PREVIEW -> "After Preview"
                remaining != null && remaining > 0 -> String.format("%02d:%02d", remaining / 60, remaining % 60)
                else -> null
            }
            if (timerStatusText != null) {
                Text(
                    text = timerStatusText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.accentGreen
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SleepTimerOption.entries.forEach { option ->
                PlaybackPillChip(
                    label = option.displayName,
                    isSelected = sleepTimerOption == option,
                    onClick = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setSleepTimer(option)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(18.dp))

        // 3. Preload & Streaming Controls
        SectionHeaderLabel("PRELOAD PREVIEWS")
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, CircleShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PreloadMode.entries.forEach { mode ->
                PlaybackSegmentButton(
                    text = mode.displayName,
                    isSelected = preloadMode == mode,
                    onClick = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setPreloadMode(mode)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        SectionHeaderLabel("STREAM BUFFER SIZE")
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, CircleShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            StreamBufferPreset.entries.forEach { preset ->
                PlaybackSegmentButton(
                    text = preset.displayName,
                    isSelected = streamBufferPreset == preset,
                    onClick = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setStreamBufferPreset(preset)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        SectionHeaderLabel("CACHE LIMIT")
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, CircleShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(60, 120, 250).forEach { limitMb ->
                PlaybackSegmentButton(
                    text = "$limitMb MB",
                    isSelected = diskCacheLimitMb == limitMb,
                    onClick = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setDiskCacheLimitMb(limitMb)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(18.dp))

        // 4. Lyrics Translate
        SectionHeaderLabel("LYRICS TRANSLATE")
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, CircleShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LyricsTranslateTarget.entries.forEach { target ->
                PlaybackSegmentButton(
                    text = target.displayName,
                    isSelected = lyricsTranslateTarget == target,
                    onClick = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setLyricsTranslateTarget(target)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(18.dp))

        // 4B. Lyrics Sync Latency (ms)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeaderLabel("LYRICS SYNC LATENCY")
            Text(
                text = when {
                    lyricsOffsetMs == 0 -> "0 ms (Normal)"
                    lyricsOffsetMs > 0 -> "+$lyricsOffsetMs ms"
                    else -> "$lyricsOffsetMs ms"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (lyricsOffsetMs == 0) colors.textSecondary else colors.accentGreen
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Slider(
            value = lyricsOffsetMs.toFloat(),
            onValueChange = { raw ->
                val snapped = (raw / 50f).roundToInt() * 50
                viewModel.setLyricsOffsetMs(snapped)
            },
            valueRange = -2000f..2000f,
            steps = 79,
            colors = SliderDefaults.colors(
                thumbColor = colors.accentGreen,
                activeTrackColor = colors.accentGreen,
                inactiveTrackColor = colors.borderSubtle,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, CircleShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PlaybackSegmentButton(
                text = "-100 ms",
                isSelected = false,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                    viewModel.setLyricsOffsetMs((lyricsOffsetMs - 100).coerceIn(-2000, 2000))
                },
                modifier = Modifier.weight(1f)
            )
            PlaybackSegmentButton(
                text = "0 ms",
                isSelected = lyricsOffsetMs == 0,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setLyricsOffsetMs(0)
                },
                modifier = Modifier.weight(1f)
            )
            PlaybackSegmentButton(
                text = "+100 ms",
                isSelected = false,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                    viewModel.setLyricsOffsetMs((lyricsOffsetMs + 100).coerceIn(-2000, 2000))
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(18.dp))

        // 4C. Lyrics Providers Configuration
        val isCustomLyricsConfig = lyricsProviderOrder != LyricsProvider.entries ||
            enabledLyricsProviders != LyricsProvider.entries.toSet()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeaderLabel("LYRICS PROVIDERS")
            if (isCustomLyricsConfig) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accentGreen,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                            viewModel.resetLyricsProvidersDefault()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
        ) {
            lyricsProviderOrder.forEachIndexed { idx, lyricsProvider ->
                val isEnabled = lyricsProvider in enabledLyricsProviders
                val canMoveUp = idx > 0
                val canMoveDown = idx < lyricsProviderOrder.lastIndex

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                            viewModel.setLyricsProviderEnabled(lyricsProvider, !isEnabled)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = lyricsProvider.displayName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (isEnabled) colors.textPrimary else colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                viewModel.moveLyricsProviderUp(lyricsProvider)
                            },
                            enabled = canMoveUp,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = TunelyxIcons.ChevronDown,
                                contentDescription = "Move Up",
                                tint = if (canMoveUp) colors.textSecondary else colors.textTertiary.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(180f)
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                viewModel.moveLyricsProviderDown(lyricsProvider)
                            },
                            enabled = canMoveDown,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = TunelyxIcons.ChevronDown,
                                contentDescription = "Move Down",
                                tint = if (canMoveDown) colors.textSecondary else colors.textTertiary.copy(alpha = 0.35f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { checked ->
                                viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                viewModel.setLyricsProviderEnabled(lyricsProvider, checked)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.onAccent,
                                checkedTrackColor = colors.accentGreen,
                                checkedBorderColor = colors.accentGreen,
                                uncheckedThumbColor = colors.textSecondary,
                                uncheckedTrackColor = colors.bgBase,
                                uncheckedBorderColor = colors.borderFocus
                            )
                        )
                    }
                }
                if (idx < lyricsProviderOrder.lastIndex) {
                    HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(18.dp))

        // 5. Play in App preferred player selector
        SectionHeaderLabel("PLAY IN APP")
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PlaybackPillChip(
                label = "Always Ask",
                isSelected = preferredExternalPlayerPackage == null,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setPreferredExternalPlayerPackage(null)
                }
            )
            ExternalPlayerHelper.ALL_PLAYER_OPTIONS.forEach { playerOption ->
                PlaybackPillChip(
                    label = playerOption.displayName,
                    isSelected = preferredExternalPlayerPackage == playerOption.packageName,
                    onClick = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setPreferredExternalPlayerPackage(playerOption.packageName)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(14.dp))

        // 6. Haptics
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val newState = !isHapticEnabled
                    viewModel.setHapticEnabled(newState)
                    if (newState) viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                }
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Haptic Vibration",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary
            )
            Switch(
                checked = isHapticEnabled,
                onCheckedChange = { newState ->
                    viewModel.setHapticEnabled(newState)
                    if (newState) viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onAccent,
                    checkedTrackColor = colors.accentGreen,
                    checkedBorderColor = colors.accentGreen,
                    uncheckedThumbColor = colors.textSecondary,
                    uncheckedTrackColor = colors.bgBase,
                    uncheckedBorderColor = colors.borderFocus
                )
            )
        }

        if (isHapticEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(colors.bgSurfaceElevated)
                    .border(0.8.dp, colors.borderSubtle, CircleShape)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PlaybackSegmentButton(
                    text = "Lite",
                    isSelected = hapticIntensity == HapticIntensity.LITE,
                    onClick = {
                        viewModel.setHapticIntensity(HapticIntensity.LITE)
                        viewModel.performHaptic(view, isStrong = false)
                    },
                    modifier = Modifier.weight(1f)
                )
                PlaybackSegmentButton(
                    text = "Normal",
                    isSelected = hapticIntensity == HapticIntensity.NORMAL,
                    onClick = {
                        viewModel.setHapticIntensity(HapticIntensity.NORMAL)
                        viewModel.performHaptic(view, isStrong = true)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SectionHeaderLabel(text: String) {
    val colors = TunelyxTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = colors.textSecondary,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun PlaybackSegmentButton(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "playbackSegmentScale"
    )

    Box(
        modifier = modifier
            .scale(scale)
            .fillMaxSize()
            .clip(CircleShape)
            .background(if (isSelected) colors.accentGreen else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontSize = 13.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) colors.onAccent else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PlaybackPillChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "playbackChipScale"
    )

    Box(
        modifier = modifier
            .scale(scale)
            .clip(CircleShape)
            .background(if (isSelected) colors.accentGreen else colors.bgSurfaceElevated)
            .border(
                width = 0.8.dp,
                color = if (isSelected) colors.accentGreen else colors.borderSubtle,
                shape = CircleShape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontSize = 13.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) colors.onAccent else colors.textSecondary,
            maxLines = 1
        )
    }
}
