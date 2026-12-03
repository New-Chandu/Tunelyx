package com.chandyou.tunelyx.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.data.ExternalPlayerHelper
import com.chandyou.tunelyx.data.LyricsTranslateTarget
import com.chandyou.tunelyx.model.HapticIntensity
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.PreloadMode
import com.chandyou.tunelyx.model.SleepTimerOption
import com.chandyou.tunelyx.model.StreamBufferPreset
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
    val preferredExternalPlayerPackage by viewModel.preferredExternalPlayerPackage.collectAsState()
    val view = LocalView.current

    val dividerColor = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.08f else 0.10f)
    val activeFill = if (colors.isDark) Color(0xFFF0F1EB) else Color(0xFF0F172A)
    val activeInk = if (colors.isDark) Color(0xFF111312) else Color(0xFFF8FAFC)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgBase)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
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
                fontSize = 22.sp,
                color = colors.textPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .appleOverscroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(10.dp))

        // 1. Default Music Provider
        SectionHeaderLabel("DEFAULT MUSIC PROVIDER")
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MusicProvider.entries.forEach { provider ->
                CompactChoiceChip(
                    label = provider.displayName,
                    isSelected = currentProvider == provider,
                    activeFill = activeFill,
                    activeInk = activeInk,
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
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SleepTimerOption.entries.forEach { option ->
                CompactChoiceChip(
                    label = option.displayName,
                    isSelected = sleepTimerOption == option,
                    activeFill = activeFill,
                    activeInk = activeInk,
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
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PreloadMode.entries.forEach { mode ->
                CompactChoiceChip(
                    label = mode.displayName,
                    isSelected = preloadMode == mode,
                    activeFill = activeFill,
                    activeInk = activeInk,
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
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StreamBufferPreset.entries.forEach { preset ->
                CompactChoiceChip(
                    label = preset.displayName,
                    isSelected = streamBufferPreset == preset,
                    activeFill = activeFill,
                    activeInk = activeInk,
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
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(60, 120, 250).forEach { limitMb ->
                CompactChoiceChip(
                    label = "$limitMb MB",
                    isSelected = diskCacheLimitMb == limitMb,
                    activeFill = activeFill,
                    activeInk = activeInk,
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
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LyricsTranslateTarget.entries.forEach { target ->
                CompactChoiceChip(
                    label = target.displayName,
                    isSelected = lyricsTranslateTarget == target,
                    activeFill = activeFill,
                    activeInk = activeInk,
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

        // 5. Play in App preferred player selector (no separate toggle)
        SectionHeaderLabel("PLAY IN APP")
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactChoiceChip(
                label = "Always Ask",
                isSelected = preferredExternalPlayerPackage == null,
                activeFill = activeFill,
                activeInk = activeInk,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setPreferredExternalPlayerPackage(null)
                }
            )
            ExternalPlayerHelper.ALL_PLAYER_OPTIONS.forEach { playerOption ->
                CompactChoiceChip(
                    label = playerOption.displayName,
                    isSelected = preferredExternalPlayerPackage == playerOption.packageName,
                    activeFill = activeFill,
                    activeInk = activeInk,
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
                .padding(vertical = 8.dp),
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
            Spacer(modifier = Modifier.height(8.dp))
            val targetThumbIndex = if (hapticIntensity == HapticIntensity.LITE) 0f else 1f
            val animatedThumbIndex by animateFloatAsState(
                targetValue = targetThumbIndex,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 340f),
                label = "hapticThumb"
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(colors.bgSurfaceElevated)
                    .border(0.8.dp, colors.borderSubtle, CircleShape)
                    .padding(3.dp)
            ) {
                val segmentWidth = maxWidth / 2
                Box(
                    modifier = Modifier
                        .offset { IntOffset((animatedThumbIndex * segmentWidth.toPx()).roundToInt(), 0) }
                        .width(segmentWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(activeFill)
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        HapticIntensity.LITE to "Lite",
                        HapticIntensity.NORMAL to "Normal"
                    ).forEach { (intensity, label) ->
                        val isSelected = hapticIntensity == intensity
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .clickable {
                                    viewModel.setHapticIntensity(intensity)
                                    viewModel.performHaptic(view, isStrong = (intensity == HapticIntensity.NORMAL))
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) activeInk else colors.textSecondary
                            )
                        }
                    }
                }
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
private fun CompactChoiceChip(
    label: String,
    isSelected: Boolean,
    activeFill: Color,
    activeInk: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) activeFill else colors.cardBg)
            .border(
                width = 0.8.dp,
                color = if (isSelected) activeFill else colors.borderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) activeInk else colors.textPrimary,
            maxLines = 1
        )
    }
}
