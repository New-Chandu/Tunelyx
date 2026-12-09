package com.chandyou.tunelyx.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.UpdateCheckState

@Composable
fun UpdatePromptDialogOverlay(
    visible: Boolean,
    updateInfo: UpdateCheckState.Available?,
    onUpdateClick: () -> Unit,
    onRemindLater: () -> Unit,
    onNeverShowAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val activeInfo = updateInfo

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible && activeInfo != null,
            enter = fadeIn(tween(220, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(160, easing = FastOutSlowInEasing))
        ) {
            val scrimColor = Color.Black.copy(alpha = 0.36f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .frostedGlass(
                        shape = RoundedCornerShape(0.dp),
                        tint = scrimColor,
                        fallbackTint = scrimColor,
                        radiusScale = 0.85f,
                        noiseFactor = 0f,
                        specularHighlight = false,
                        inputScaleFactor = 0.35f
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onRemindLater
                    )
            )
        }

        AnimatedVisibility(
            visible = visible && activeInfo != null,
            enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                slideInVertically(
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 340f),
                    initialOffsetY = { (it * 0.25f).toInt() }
                ) +
                scaleIn(
                    initialScale = 0.92f,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 340f)
                ),
            exit = fadeOut(tween(170, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(170)) { (it * 0.16f).toInt() } +
                scaleOut(targetScale = 0.94f, animationSpec = tween(170)),
            modifier = Modifier
                .align(Alignment.Center)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
        ) {
            if (activeInfo == null) return@AnimatedVisibility
            val cardShape = RoundedCornerShape(26.dp)

            Box(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .shadow(
                        elevation = 24.dp,
                        shape = cardShape,
                        ambientColor = colors.accentGreen.copy(alpha = 0.30f),
                        spotColor = if (colors.isDark) Color.Black else Color(0x40000000)
                    )
                    .frostedGlass(
                        shape = cardShape,
                        tint = colors.bgSurfaceElevated.copy(alpha = if (colors.isDark) 0.72f else 0.86f),
                        fallbackTint = colors.bgSurfaceElevated,
                        borderColor = colors.accentGreen.copy(alpha = if (colors.isDark) 0.34f else 0.24f),
                        borderWidth = 1.dp,
                        radiusScale = 1.0f,
                        noiseFactor = 0.05f,
                        inputScaleFactor = 0.5f
                    )
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.accentGreen.copy(alpha = if (colors.isDark) 0.14f else 0.07f),
                                Color.Transparent
                            )
                        )
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.accentGreenGlow)
                                .border(1.dp, colors.accentGreen.copy(alpha = 0.4f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = TunelyxIcons.Import,
                                contentDescription = null,
                                tint = colors.accentGreen,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Update Available",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "v${activeInfo.currentVersion} → v${activeInfo.latestVersion}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accentGreen,
                                maxLines = 1
                            )
                        }
                    }

                    Text(
                        text = activeInfo.releaseName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp, max = 220.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (colors.isDark) Color(0x66000000) else colors.bgSurface)
                            .border(0.7.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = activeInfo.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 19.sp,
                                color = colors.textSecondary
                            )
                        }
                    }

                    Button(
                        onClick = onUpdateClick,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentGreen,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(
                            text = "Update",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onNeverShowAgain) {
                            Text(
                                text = "Never show again",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textTertiary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(onClick = onRemindLater) {
                            Text(
                                text = "Remind me later",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
