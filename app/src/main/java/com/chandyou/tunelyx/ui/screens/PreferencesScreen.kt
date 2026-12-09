package com.chandyou.tunelyx.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.data.UserPreferencesRepository
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.ui.animations.rememberReducedMotionEnabled
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreferencesScreen(
    initialSongLanguages: Set<String>,
    initialAppLanguage: String,
    initialGenres: Set<Genre>,
    initialMusicProvider: MusicProvider = MusicProvider.JIOSAAVN,
    initialUsername: String = "",
    onSaveUsername: (String) -> Unit = {},
    onComplete: (Set<String>, String, Set<Genre>, MusicProvider) -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val reducedMotion = rememberReducedMotionEnabled()

    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var selectedSongLanguages by remember(initialSongLanguages) {
        val allowed = UserPreferencesRepository.AVAILABLE_SONG_LANGUAGES.toSet()
        val initial = initialSongLanguages.filter { it in allowed }.toSet().ifEmpty { setOf("Hindi", "English") }
        mutableStateOf(initial)
    }
    val selectedAppLanguage by remember(initialAppLanguage) { mutableStateOf(initialAppLanguage) }
    var selectedMusicProvider by remember(initialMusicProvider) { mutableStateOf(initialMusicProvider) }
    var selectedGenres by remember(initialGenres) { mutableStateOf(initialGenres) }

    val availableGenres = remember(selectedSongLanguages, selectedMusicProvider) {
        selectedMusicProvider.supportedGenres(selectedSongLanguages)
    }

    val activeFill = if (colors.isDark) Color(0xFFF0F1EB) else Color(0xFF0F172A)
    val activeInk = if (colors.isDark) Color(0xFF111312) else Color(0xFFF8FAFC)
    val dividerColor = colors.borderSubtle.copy(alpha = if (colors.isDark) 0.08f else 0.10f)

    val saveInteractionSource = remember { MutableInteractionSource() }
    val isSavePressed by saveInteractionSource.collectIsPressedAsState()
    val saveScale by animateFloatAsState(
        targetValue = if (isSavePressed && !reducedMotion) 0.97f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "saveScale"
    )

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
            if (onBack != null) {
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
            }
            Text(
                text = "Preferences",
                style = MaterialTheme.typography.headlineMedium,
                fontSize = if (onBack != null) 25.sp else 30.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = windowSpec.maxSettingsWidth)
                .fillMaxWidth()
                .imePadding()
                .appleOverscroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "USERNAME",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.cardBg)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 13.dp)
            ) {
                BasicTextField(
                    value = username,
                    onValueChange = { if (it.length <= 32) username = it.replace("\n", "") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(colors.accentGreen),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "SERVICE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.cardBg)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MusicProvider.entries.chunked(2).forEach { rowProviders ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        rowProviders.forEach { provider ->
                            ProviderSegment(
                                label = provider.displayName,
                                isSelected = provider == selectedMusicProvider,
                                activeFill = activeFill,
                                activeInk = activeInk,
                                reducedMotion = reducedMotion,
                                onClick = { selectedMusicProvider = provider },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "LANGUAGES",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UserPreferencesRepository.AVAILABLE_SONG_LANGUAGES.forEach { lang ->
                    val isSelected = selectedSongLanguages.contains(lang)
                    MonochromeSelectableChip(
                        text = lang,
                        isSelected = isSelected,
                        activeFill = activeFill,
                        activeInk = activeInk,
                        reducedMotion = reducedMotion,
                        onClick = {
                            selectedSongLanguages = if (isSelected) {
                                if (selectedSongLanguages.size > 1) selectedSongLanguages - lang else selectedSongLanguages
                            } else {
                                selectedSongLanguages + lang
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "GENRES",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.textSecondary,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (reducedMotion) Modifier else Modifier.animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableGenres.forEach { genre ->
                    val isSelected = selectedGenres.contains(genre)
                    MonochromeSelectableChip(
                        text = genre.displayName,
                        isSelected = isSelected,
                        activeFill = activeFill,
                        activeInk = activeInk,
                        reducedMotion = reducedMotion,
                        onClick = {
                            val validCurrent = selectedGenres.filter { it in availableGenres }.toSet()
                            selectedGenres = if (isSelected) {
                                if (validCurrent.size > 1) validCurrent - genre else validCurrent
                            } else {
                                validCurrent + genre
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = {
                    onSaveUsername(username)
                    val validGenres = selectedGenres.filter { it in availableGenres }.toSet()
                    val effectiveGenres = validGenres.ifEmpty {
                        availableGenres.take(2).toSet().ifEmpty { setOf(Genre.BOLLYWOOD) }
                    }
                    onComplete(selectedSongLanguages, selectedAppLanguage, effectiveGenres, selectedMusicProvider)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .graphicsLayer {
                        scaleX = saveScale
                        scaleY = saveScale
                    },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentGreen,
                    contentColor = colors.onAccent
                ),
                interactionSource = saveInteractionSource
            ) {
                Text(
                    text = "Save Preferences",
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onAccent
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun ProviderSegment(
    label: String,
    isSelected: Boolean,
    activeFill: Color,
    activeInk: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            reducedMotion -> 1f
            isPressed -> 0.95f
            isSelected -> 1.015f
            else -> 1f
        },
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "providerSegmentScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) activeFill else Color.Transparent,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 190),
        label = "providerBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) activeInk else colors.textSecondary,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 190),
        label = "providerInk"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun MonochromeSelectableChip(
    text: String,
    isSelected: Boolean,
    activeFill: Color,
    activeInk: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            reducedMotion -> 1f
            isPressed -> 0.92f
            isSelected -> 1.03f
            else -> 1f
        },
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "chipScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) activeFill else colors.cardBg,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 180),
        label = "chipBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) activeFill else colors.borderSubtle,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 180),
        label = "chipBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) activeInk else colors.textSecondary,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 180),
        label = "chipInk"
    )

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(bgColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontSize = 12.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}
