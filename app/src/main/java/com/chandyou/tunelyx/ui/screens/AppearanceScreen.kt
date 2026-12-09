package com.chandyou.tunelyx.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.ui.theme.AccentColorPreset
import com.chandyou.tunelyx.ui.components.BlurStrength
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle

@Composable
fun AppearanceScreen(
    viewModel: DiscoverViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val accentPreset by viewModel.accentPreset.collectAsState()
    val isImmersiveMode by viewModel.isImmersiveMode.collectAsState()
    val isImmersiveDockEnabled by viewModel.isImmersiveDockEnabled.collectAsState()
    val isDockShowLabelsEnabled by viewModel.isDockShowLabelsEnabled.collectAsState()
    val isBlurEnabled by viewModel.isBlurEnabled.collectAsState()
    val blurStrength by viewModel.blurStrength.collectAsState()
    val isPowerSaveEnabled by viewModel.isPowerSaveEnabled.collectAsState()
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
                text = "Appearance",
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

        // 1. Theme Mode (matching segmented style of Appearance controls)
        Text(
            text = "THEME",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.textSecondary,
            letterSpacing = 0.8.sp
        )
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
            AppearanceSegmentButton(
                text = "Dark",
                isSelected = isDarkTheme,
                onClick = {
                    if (!isDarkTheme) {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setDarkTheme(true)
                    }
                },
                modifier = Modifier.weight(1f)
            )
            AppearanceSegmentButton(
                text = "Light",
                isSelected = !isDarkTheme,
                onClick = {
                    if (isDarkTheme) {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.setDarkTheme(false)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(16.dp))

        // 2. Navigation Controls
        Text(
            text = "NAVIGATION CONTROLS",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.textSecondary,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, CircleShape)
                .padding(3.dp)
        ) {
            AppearanceSegmentButton(
                text = "Dock",
                isSelected = isImmersiveDockEnabled,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setImmersiveDockEnabled(true)
                },
                modifier = Modifier.weight(1f)
            )
            AppearanceSegmentButton(
                text = "Bar",
                isSelected = !isImmersiveDockEnabled,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setImmersiveDockEnabled(false)
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(16.dp))

        // 3. Card Style
        Text(
            text = "CARD STYLE",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.textSecondary,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.bgSurfaceElevated)
                .border(0.8.dp, colors.borderSubtle, CircleShape)
                .padding(3.dp)
        ) {
            AppearanceSegmentButton(
                text = "Immersive",
                isSelected = isImmersiveMode,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setCardMode(true)
                },
                modifier = Modifier.weight(1f)
            )
            AppearanceSegmentButton(
                text = "Minimalist",
                isSelected = !isImmersiveMode,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setCardMode(false)
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(16.dp))

        // 4. Accent Color Palette
        Text(
            text = "ACCENT PALETTE",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.textSecondary,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AccentColorPreset.entries.forEach { preset ->
                val isSelected = preset == accentPreset
                val interaction = remember { MutableInteractionSource() }
                val isPressed by interaction.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (isPressed) 0.88f else if (isSelected) 1.08f else 1.0f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "accentScale_${preset.name}"
                )

                val swatchColor = if (!isDarkTheme && preset == AccentColorPreset.WHITE) {
                    Color(0xFF18181B)
                } else {
                    preset.color
                }
                val swatchGlow = if (!isDarkTheme && preset == AccentColorPreset.WHITE) {
                    Color(0x2818181B)
                } else {
                    preset.glow
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .scale(scale)
                        .clip(CircleShape)
                        .background(if (isSelected) swatchGlow else Color.Transparent)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) swatchColor else colors.borderSubtle,
                            shape = CircleShape
                        )
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) {
                            viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                            viewModel.setAccentPreset(preset)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(swatchColor),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            val dotColor = if (!isDarkTheme && preset == AccentColorPreset.WHITE) {
                                Color.White
                            } else if (preset == AccentColorPreset.WHITE) {
                                Color.Black
                            } else {
                                Color.White
                            }
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(16.dp))

        // 5. Bottom Navigation Style
        Text(
            text = "BOTTOM NAV STYLE",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.textSecondary,
            letterSpacing = 0.8.sp
        )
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
            AppearanceSegmentButton(
                text = "Title & Icon",
                isSelected = isDockShowLabelsEnabled,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setDockShowLabelsEnabled(true)
                },
                modifier = Modifier.weight(1f)
            )
            AppearanceSegmentButton(
                text = "Icon Only",
                isSelected = !isDockShowLabelsEnabled,
                onClick = {
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setDockShowLabelsEnabled(false)
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(14.dp))

        // 6. Power Save (disables animations, blur & haptics; keeps preloading intact)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val next = !isPowerSaveEnabled
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setPowerSaveEnabled(next)
                }
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Power Save",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary
            )
            Switch(
                checked = isPowerSaveEnabled,
                onCheckedChange = { enabled ->
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setPowerSaveEnabled(enabled)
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

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Spacer(modifier = Modifier.height(10.dp))

        // 7. Frosted Blur
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val next = !isBlurEnabled
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setBlurEnabled(next)
                }
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Frosted Blur",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary
            )
            Switch(
                checked = isBlurEnabled,
                onCheckedChange = { enabled ->
                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                    viewModel.setBlurEnabled(enabled)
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

        AnimatedVisibility(
            visible = isBlurEnabled,
            enter = fadeIn(tween(180)) + expandVertically(tween(200)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "BLUR INTENSITY",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textSecondary,
                    letterSpacing = 0.8.sp
                )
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
                    BlurStrength.entries.forEach { preset ->
                        AppearanceSegmentButton(
                            text = preset.displayName,
                            isSelected = blurStrength == preset,
                            onClick = {
                                viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                viewModel.setBlurStrength(preset)
                            },
                            modifier = Modifier.weight(1f)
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
private fun AppearanceSegmentButton(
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
        label = "appearanceSegmentScale"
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
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) colors.onAccent else colors.textSecondary
        )
    }
}
