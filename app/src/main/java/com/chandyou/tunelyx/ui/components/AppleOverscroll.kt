package com.chandyou.tunelyx.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Adds iOS/Apple-style rubber-band vertical bounce when scrolling past top or bottom bounds.
 */
fun Modifier.appleOverscroll(enabled: Boolean = true): Modifier = composed {
    if (!enabled) return@composed this

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxStretchPx = with(density) { 52.dp.toPx() }
    val offsetY = remember { Animatable(0f) }

    val connection = remember(maxStretchPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val current = offsetY.value
                // Unwind active stretch first before handing scroll back to content
                if (current > 0f && available.y < 0f) {
                    val consumed = maxOf(available.y, -current)
                    scope.launch { offsetY.snapTo((current + consumed).coerceAtLeast(0f)) }
                    return Offset(0f, consumed)
                }
                if (current < 0f && available.y > 0f) {
                    val consumed = minOf(available.y, -current)
                    scope.launch { offsetY.snapTo((current + consumed).coerceAtMost(0f)) }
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
                val current = offsetY.value
                val resistance = (1f - (abs(current) / maxStretchPx).coerceIn(0f, 0.92f)) * 0.40f
                val delta = available.y * resistance
                val target = (current + delta).coerceIn(-maxStretchPx, maxStretchPx)
                scope.launch { offsetY.snapTo(target) }
                return Offset(0f, available.y)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(offsetY.value) > 0.5f) {
                    offsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                } else {
                    offsetY.snapTo(0f)
                }
                return super.onPostFling(consumed, available)
            }
        }
    }

    this
        .clipToBounds()
        .nestedScroll(connection)
        .graphicsLayer {
            translationY = offsetY.value
        }
}
