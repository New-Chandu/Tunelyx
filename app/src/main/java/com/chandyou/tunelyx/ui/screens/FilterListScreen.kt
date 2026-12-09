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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.appleOverscroll
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterListScreen(
    viewModel: DiscoverViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val currentProvider by viewModel.musicProvider.collectAsState()

    val filterRemix by viewModel.filterRemix.collectAsState()
    val filterAcoustic by viewModel.filterAcoustic.collectAsState()
    val filterDiffVers by viewModel.filterDiffVers.collectAsState()
    val filterTrending by viewModel.filterTrending.collectAsState()
    val blockedKeywords by viewModel.blockedKeywords.collectAsState()
    val blockedArtists by viewModel.blockedArtists.collectAsState()

    var keywordInput by remember { mutableStateOf("") }
    var artistInput by remember { mutableStateOf("") }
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
                text = "Filter List",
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
                .padding(horizontal = 20.dp)
                .appleOverscroll()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.Start
        ) {
            Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "AUDIO FILTERS",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.accentGreen,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        FilterSwitchRow(
            label = "Filter Remixes",
            checked = filterRemix,
            onCheckedChange = { viewModel.setFilterRemix(it) }
        )

        if (currentProvider != MusicProvider.ITUNES) {
            FilterSwitchRow(
                label = "Filter Acoustic Versions",
                checked = filterAcoustic,
                onCheckedChange = { viewModel.setFilterAcoustic(it) }
            )
        }

        FilterSwitchRow(
            label = "Filter Covers & Live Recordings",
            checked = filterDiffVers,
            onCheckedChange = { viewModel.setFilterDiffVers(it) }
        )

        FilterSwitchRow(
            label = "Block Trending Versions",
            checked = filterTrending,
            onCheckedChange = { viewModel.setFilterTrending(it) }
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "KEYWORD BLACKLIST",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.accentGreen,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        FilterAddInputRow(
            value = keywordInput,
            onValueChange = { keywordInput = it },
            placeholder = "e.g. lofi, remake",
            onSubmit = {
                val trimmed = keywordInput.trim()
                if (trimmed.isNotBlank()) {
                    viewModel.addBlockedKeyword(trimmed)
                    keywordInput = ""
                }
            }
        )

        if (blockedKeywords.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                blockedKeywords.forEach { keyword ->
                    RemovableFilterChip(
                        text = keyword,
                        removeContentDescription = "Remove keyword",
                        onRemove = { viewModel.removeBlockedKeyword(keyword) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "BLOCKED ARTISTS",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.accentGreen,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        FilterAddInputRow(
            value = artistInput,
            onValueChange = { artistInput = it },
            placeholder = "e.g. Artist Name",
            onSubmit = {
                val trimmed = artistInput.trim()
                if (trimmed.isNotBlank()) {
                    viewModel.blockArtist(trimmed)
                    artistInput = ""
                }
            }
        )

        if (blockedArtists.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                blockedArtists.forEach { artistName ->
                    RemovableFilterChip(
                        text = artistName,
                        removeContentDescription = "Unblock artist",
                        onRemove = { viewModel.unblockArtist(artistName) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun FilterAddInputRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val addInteraction = remember { MutableInteractionSource() }
    val isAddPressed by addInteraction.collectIsPressedAsState()
    val addScale by animateFloatAsState(
        targetValue = if (isAddPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "addFilterScale"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.bgSurfaceElevated)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textTertiary
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = colors.textPrimary,
                    fontSize = 14.sp
                ),
                cursorBrush = SolidColor(colors.accentGreen),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Button(
            onClick = onSubmit,
            interactionSource = addInteraction,
            colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .height(44.dp)
                .scale(addScale)
        ) {
            Text(
                text = "Add",
                color = colors.onAccent,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun RemovableFilterChip(
    text: String,
    removeContentDescription: String,
    onRemove: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val chipInteraction = remember { MutableInteractionSource() }
    val isChipPressed by chipInteraction.collectIsPressedAsState()
    val chipScale by animateFloatAsState(
        targetValue = if (isChipPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "chipScale"
    )
    Row(
        modifier = Modifier
            .scale(chipScale)
            .clip(CircleShape)
            .background(if (colors.isDark) androidx.compose.ui.graphics.Color(0x14FFFFFF) else colors.bgSurfaceElevated)
            .border(0.75.dp, colors.borderSubtle, CircleShape)
            .clickable(
                interactionSource = chipInteraction,
                indication = null,
                onClick = onRemove
            )
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontSize = 13.sp,
            color = colors.textPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(
                    if (colors.isDark) androidx.compose.ui.graphics.Color(0x1EFFFFFF)
                    else androidx.compose.ui.graphics.Color(0x10000000)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TunelyxIcons.Close,
                contentDescription = removeContentDescription,
                tint = colors.textSecondary,
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

@Composable
private fun FilterSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = TunelyxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "switchRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = interaction,
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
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
