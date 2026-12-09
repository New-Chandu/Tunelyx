package com.chandyou.tunelyx.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Adds iOS/Apple-style rubber-band vertical bounce when scrolling past top or bottom bounds
 * without allocating coroutines on scroll frames or bouncing past zero on rebound.
 */
fun Modifier.appleOverscroll(enabled: Boolean = true): Modifier = composed {
    if (!enabled) return@composed this

    val density = LocalDensity.current
    val maxStretchPx = with(density) { 52.dp.toPx() }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val connection = remember(maxStretchPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val current = offsetY
                if (current > 0f && available.y < 0f) {
                    val consumed = maxOf(available.y, -current)
                    offsetY = (current + consumed).coerceAtLeast(0f)
                    return Offset(0f, consumed)
                }
                if (current < 0f && available.y > 0f) {
                    val consumed = minOf(available.y, -current)
                    offsetY = (current + consumed).coerceAtMost(0f)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput || abs(available.y) < 0.5f) {
                    return Offset.Zero
                }
                val current = offsetY
                val resistance = (1f - (abs(current) / maxStretchPx).coerceIn(0f, 0.92f)) * 0.40f
                val delta = available.y * resistance
                offsetY = (current + delta).coerceIn(-maxStretchPx, maxStretchPx)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                // Consume remaining fling velocity while stretched so list rebound doesn't re-bounce past 0
                return if (abs(offsetY) > 0.5f) available else Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(offsetY) > 0.5f) {
                    animate(
                        initialValue = offsetY,
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) { value, _ ->
                        offsetY = value
                    }
                }
                offsetY = 0f
                return available
            }
        }
    }

    this
        .clipToBounds()
        .nestedScroll(connection)
        .graphicsLayer {
            translationY = offsetY
        }
}
