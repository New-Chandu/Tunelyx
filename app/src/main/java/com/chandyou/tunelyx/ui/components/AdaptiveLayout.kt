package com.chandyou.tunelyx.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class TunelyxWindowClass {
    COMPACT,
    MEDIUM,
    EXPANDED
}

/**
 * Responsive layout metrics computed from current window dimensions (dp).
 * Drives adaptive side chrome, multi-column grids, two-pane overlays, and compact-height scaling
 * across phones (portrait/landscape), foldables, tablets, and desktop/freeform multi-windows.
 */
@Immutable
data class TunelyxWindowSpec(
    val widthDp: Int,
    val heightDp: Int,
    val widthClass: TunelyxWindowClass,
    val isLandscape: Boolean,
    val isCompactHeight: Boolean,
    val isWideWindow: Boolean,
    val useSideChrome: Boolean,
    val useTwoPanePopup: Boolean,
    val libraryGridColumns: Int,
    val searchGridColumns: Int,
    val leftRailWidthDp: Int,
    val rightRailWidthDp: Int,
    val maxSettingsWidthDp: Int,
    val maxCardWidthDp: Int
) {
    val leftRailWidth: Dp get() = leftRailWidthDp.dp
    val rightRailWidth: Dp get() = rightRailWidthDp.dp
    val maxSettingsWidth: Dp get() = maxSettingsWidthDp.dp
    val maxCardWidth: Dp get() = maxCardWidthDp.dp
}

/**
 * Pure deterministic window layout specification so breakpoints are directly unit-testable.
 */
fun computeWindowSpec(widthDp: Int, heightDp: Int): TunelyxWindowSpec {
    val safeW = widthDp.coerceAtLeast(1)
    val safeH = heightDp.coerceAtLeast(1)

    val widthClass = when {
        safeW >= 840 -> TunelyxWindowClass.EXPANDED
        safeW >= 600 -> TunelyxWindowClass.MEDIUM
        else -> TunelyxWindowClass.COMPACT
    }

    val isLandscape = safeW > safeH && safeW >= 560
    val isCompactHeight = safeH < 500
    val isWideWindow = safeW >= 600
    // Move nav & action bar to right rail (and genres to left rail on Discover) in landscape or medium/expanded windows
    val useSideChrome = isLandscape || safeW >= 640
    val useTwoPanePopup = isLandscape || safeW >= 640

    // Account for left/right chrome width when calculating comfortable card column counts
    val effectiveContentWidth = if (useSideChrome) (safeW - 140).coerceAtLeast(320) else safeW
    val libraryGridColumns = when {
        effectiveContentWidth >= 960 -> 3
        effectiveContentWidth >= 560 -> 2
        else -> 1
    }
    val searchGridColumns = when {
        effectiveContentWidth >= 600 -> 2
        else -> 1
    }

    val leftRailWidthDp = when {
        !useSideChrome -> 0
        safeW >= 960 -> 176
        safeW >= 720 && !isCompactHeight -> 160
        else -> 136
    }

    val rightRailWidthDp = when {
        !useSideChrome -> 0
        isLandscape && isCompactHeight -> if (safeW >= 720) 152 else 144
        safeW >= 960 -> 174
        safeW >= 720 && !isCompactHeight -> 158
        else -> 136
    }

    val maxCardWidthDp = when {
        safeW >= 1000 && safeH >= 700 -> 440
        safeW >= 720 && safeH >= 560 -> 400
        else -> 360
    }

    return TunelyxWindowSpec(
        widthDp = safeW,
        heightDp = safeH,
        widthClass = widthClass,
        isLandscape = isLandscape,
        isCompactHeight = isCompactHeight,
        isWideWindow = isWideWindow,
        useSideChrome = useSideChrome,
        useTwoPanePopup = useTwoPanePopup,
        libraryGridColumns = libraryGridColumns,
        searchGridColumns = searchGridColumns,
        leftRailWidthDp = leftRailWidthDp,
        rightRailWidthDp = rightRailWidthDp,
        maxSettingsWidthDp = 720,
        maxCardWidthDp = maxCardWidthDp
    )
}

val LocalTunelyxWindowSpec = compositionLocalOf {
    computeWindowSpec(widthDp = 412, heightDp = 915)
}

@Composable
fun rememberTunelyxWindowSpec(): TunelyxWindowSpec {
    val config = LocalConfiguration.current
    val w = config.screenWidthDp
    val h = config.screenHeightDp
    return remember(w, h) { computeWindowSpec(w, h) }
}
