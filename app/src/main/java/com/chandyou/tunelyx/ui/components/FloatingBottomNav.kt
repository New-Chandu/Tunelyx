package com.chandyou.tunelyx.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chandyou.tunelyx.ui.animations.DiscoverTabButton
import com.chandyou.tunelyx.ui.animations.LibraryTabButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.animations.YouTabButton
import com.chandyou.tunelyx.ui.animations.rememberReducedMotionEnabled
import com.chandyou.tunelyx.ui.theme.TunelyxTheme

enum class MainTab {
    DISCOVER,
    LIBRARY,
    YOU
}

@Composable
fun FloatingBottomNav(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    showLabels: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val reducedMotion = rememberReducedMotionEnabled()
    val navIconSize = if (showLabels) 23.dp else 25.dp
    val navTouchSize = if (showLabels) 25.dp else 30.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 330.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isHomeActive = currentTab == MainTab.DISCOVER
            val homeInteractionSource = remember { MutableInteractionSource() }
            val isHomePressed by homeInteractionSource.collectIsPressedAsState()
            val homePressScale by animateFloatAsState(
                targetValue = if (isHomePressed && !reducedMotion) 0.90f else 1.0f,
                animationSpec = if (reducedMotion) snap() else spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
                label = "homePressScale"
            )
            val homeScale by animateFloatAsState(
                targetValue = if (isHomeActive && !reducedMotion) 1.04f else 1.0f,
                animationSpec = if (reducedMotion) snap() else spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                label = "homeScale"
            )

            Box(
                modifier = Modifier
                    .scale(homeScale * homePressScale)
                    .height(50.dp)
                    .width(if (showLabels) 78.dp else 64.dp)
                    .shadow(
                        elevation = if (colors.isDark) 18.dp else 10.dp,
                        shape = CircleShape,
                        ambientColor = if (colors.isDark) Color(0xA0000000) else Color(0x22000000),
                        spotColor = if (colors.isDark) Color(0xFF000000) else Color(0x38000000)
                    )
                    .frostedGlass(
                        shape = CircleShape,
                        tint = if (isHomeActive) {
                            colors.accentGreenGlow.copy(alpha = (colors.accentGreenGlow.alpha * 0.95f).coerceIn(0.18f, 0.34f))
                        } else {
                            colors.bgGlass.copy(alpha = if (colors.isDark) 0.40f else 0.58f)
                        },
                        fallbackTint = if (isHomeActive) colors.accentGreenGlow else colors.bgGlass,
                        borderColor = if (isHomeActive) colors.accentGreen else colors.borderSubtle,
                        borderWidth = 1.dp,
                        radiusScale = 1.0f
                    )
                    .clickable(
                        interactionSource = homeInteractionSource,
                        indication = null
                    ) { onTabSelected(MainTab.DISCOVER) },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    DiscoverTabButton(
                        selected = isHomeActive,
                        onClick = { onTabSelected(MainTab.DISCOVER) },
                        touchSize = navTouchSize,
                        iconSize = navIconSize,
                        palette = MusicInteractionPalette(
                            active = colors.accentGreen,
                            inactive = colors.textSecondary,
                            ripple = colors.accentGreenGlow,
                            sparkle = colors.accentGreen
                        )
                    )
                    if (showLabels) {
                        Text(
                            text = "Discover",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = if (isHomeActive) FontWeight.Bold else FontWeight.Medium,
                            color = if (isHomeActive) colors.accentGreen else colors.textSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .height(50.dp)
                    .weight(1f)
                    .shadow(
                        elevation = if (colors.isDark) 18.dp else 10.dp,
                        shape = CircleShape,
                        ambientColor = if (colors.isDark) Color(0xA0000000) else Color(0x22000000),
                        spotColor = if (colors.isDark) Color(0xFF000000) else Color(0x38000000)
                    )
                    .frostedGlass(
                        shape = CircleShape,
                        tint = colors.bgGlass.copy(alpha = if (colors.isDark) 0.40f else 0.58f),
                        fallbackTint = colors.bgGlass,
                        borderColor = colors.borderSubtle,
                        borderWidth = 1.dp,
                        radiusScale = 1.0f
                    )
                    .padding(3.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val pillWidth = maxWidth / 2
                val targetOffsetFraction = when (currentTab) {
                    MainTab.LIBRARY -> 0f
                    MainTab.YOU -> 1f
                    MainTab.DISCOVER -> -1f
                }

                val animatedFraction by animateFloatAsState(
                    targetValue = targetOffsetFraction,
                    animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 320f),
                    label = "slidingPillOffset"
                )

                if (currentTab != MainTab.DISCOVER) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset((animatedFraction * pillWidth.toPx()).toInt(), 0)
                            }
                            .width(pillWidth)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(colors.accentGreenGlow)
                            .border(1.dp, colors.accentGreen, CircleShape)
                    )
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    NavGroupItem(
                        label = "Library",
                        tab = MainTab.LIBRARY,
                        isActive = currentTab == MainTab.LIBRARY,
                        showLabels = showLabels,
                        modifier = Modifier.weight(1f),
                        onClick = { onTabSelected(MainTab.LIBRARY) }
                    )
                    NavGroupItem(
                        label = "You",
                        tab = MainTab.YOU,
                        isActive = currentTab == MainTab.YOU,
                        showLabels = showLabels,
                        modifier = Modifier.weight(1f),
                        onClick = { onTabSelected(MainTab.YOU) }
                    )
                }
            }
        }
    }
}

@Composable
private fun NavGroupItem(
    label: String,
    tab: MainTab,
    isActive: Boolean,
    showLabels: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val reducedMotion = rememberReducedMotionEnabled()
    val navIconSize = if (showLabels) 23.dp else 25.dp
    val navTouchSize = if (showLabels) 25.dp else 30.dp

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when (tab) {
                MainTab.LIBRARY -> {
                    LibraryTabButton(
                        selected = isActive,
                        onClick = onClick,
                        touchSize = navTouchSize,
                        iconSize = navIconSize,
                        palette = MusicInteractionPalette(
                            active = colors.accentGreen,
                            inactive = colors.textSecondary,
                            ripple = colors.accentGreenGlow
                        )
                    )
                }
                MainTab.YOU -> {
                    YouTabButton(
                        selected = isActive,
                        onClick = onClick,
                        touchSize = navTouchSize,
                        iconSize = navIconSize,
                        palette = MusicInteractionPalette(
                            active = colors.accentGreen,
                            inactive = colors.textSecondary,
                            ripple = colors.accentGreenGlow,
                            sparkle = colors.accentGreen
                        )
                    )
                }
                else -> {}
            }
            if (showLabels) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    color = if (isActive) colors.accentGreen else colors.textSecondary
                )
            }
        }
    }
}
