package com.chandyou.tunelyx.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight bundled Material-style rounded vector icons replacing material-icons-extended
 * to keep APK size minimal and ensure consistent stroke aesthetics across all screens.
 */
object TunelyxIcons {

    private fun filledIcon(name: String, autoMirror: Boolean = false, block: androidx.compose.ui.graphics.vector.ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror
        ).apply(block).build()
    }

    val ArrowBack: ImageVector by lazy {
        filledIcon("Tunelyx.ArrowBack", autoMirror = true) {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 12f)
                horizontalLineTo(5f)
                moveTo(11f, 6f)
                lineTo(5f, 12f)
                lineTo(11f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        filledIcon("Tunelyx.ChevronRight", autoMirror = true) {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 6f)
                lineTo(15f, 12f)
                lineTo(9f, 18f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        filledIcon("Tunelyx.ChevronDown") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 9f)
                lineTo(12f, 15f)
                lineTo(18f, 9f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        filledIcon("Tunelyx.ArrowUp") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19f)
                verticalLineTo(5f)
                moveTo(6f, 11f)
                lineTo(12f, 5f)
                lineTo(18f, 11f)
            }
        }
    }

    val Close: ImageVector by lazy {
        filledIcon("Tunelyx.Close") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val Check: ImageVector by lazy {
        filledIcon("Tunelyx.Check") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 13f)
                lineTo(9.5f, 17.5f)
                lineTo(19f, 7f)
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        filledIcon("Tunelyx.CheckCircle") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 12f)
                arcToRelative(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, -18f, 0f)
                arcToRelative(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 18f, 0f)
                moveTo(8.5f, 12.5f)
                lineTo(11f, 15f)
                lineTo(16f, 9.5f)
            }
        }
    }

    val Search: ImageVector by lazy {
        filledIcon("Tunelyx.Search") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(16.5f, 16.5f)
                lineTo(20.5f, 20.5f)
                moveTo(18f, 11f)
                arcToRelative(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = true, -14f, 0f)
                arcToRelative(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = true, 14f, 0f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        filledIcon("Tunelyx.Refresh") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20f, 11f)
                arcToRelative(8f, 8f, 0f, isMoreThanHalf = false, isPositiveArc = false, -14.8f, -3f)
                moveTo(4f, 5f)
                verticalLineTo(9.5f)
                horizontalLineTo(8.5f)
                moveTo(4f, 13f)
                arcToRelative(8f, 8f, 0f, isMoreThanHalf = false, isPositiveArc = false, 14.8f, 3f)
                moveTo(20f, 19f)
                verticalLineTo(14.5f)
                horizontalLineTo(15.5f)
            }
        }
    }

    val Play: ImageVector by lazy {
        filledIcon("Tunelyx.Play") {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.NonZero) {
                moveTo(7.5f, 5.2f)
                curveTo(7.5f, 4.4f, 8.4f, 3.9f, 9.1f, 4.35f)
                lineTo(19.1f, 11.15f)
                curveTo(19.75f, 11.55f, 19.75f, 12.45f, 19.1f, 12.85f)
                lineTo(9.1f, 19.65f)
                curveTo(8.4f, 20.1f, 7.5f, 19.6f, 7.5f, 18.8f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        filledIcon("Tunelyx.Pause") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.8f, 5f)
                horizontalLineTo(10f)
                arcToRelative(0.8f, 0.8f, 0f, false, true, 0.8f, 0.8f)
                verticalLineTo(18.2f)
                arcToRelative(0.8f, 0.8f, 0f, false, true, -0.8f, 0.8f)
                horizontalLineTo(6.8f)
                arcToRelative(0.8f, 0.8f, 0f, false, true, -0.8f, -0.8f)
                verticalLineTo(5.8f)
                arcToRelative(0.8f, 0.8f, 0f, false, true, 0.8f, -0.8f)
                close()
                moveTo(14f, 5f)
                horizontalLineTo(17.2f)
                arcToRelative(0.8f, 0.8f, 0f, false, true, 0.8f, 0.8f)
                verticalLineTo(18.2f)
                arcToRelative(0.8f, 0.8f, 0f, false, true, -0.8f, 0.8f)
                horizontalLineTo(14f)
                arcToRelative(0.8f, 0.8f, 0f, false, true, -0.8f, -0.8f)
                verticalLineTo(5.8f)
                arcToRelative(0.8f, 0.8f, 0f, false, true, 0.8f, -0.8f)
                close()
            }
        }
    }

    val Share: ImageVector by lazy {
        filledIcon("Tunelyx.Share") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 11f)
                lineTo(15.5f, 7f)
                moveTo(8.5f, 13f)
                lineTo(15.5f, 17f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 12f)
                arcToRelative(2.6f, 2.6f, 0f, true, true, -5.2f, 0f)
                arcToRelative(2.6f, 2.6f, 0f, true, true, 5.2f, 0f)
                moveTo(20.2f, 6f)
                arcToRelative(2.6f, 2.6f, 0f, true, true, -5.2f, 0f)
                arcToRelative(2.6f, 2.6f, 0f, true, true, 5.2f, 0f)
                moveTo(20.2f, 18f)
                arcToRelative(2.6f, 2.6f, 0f, true, true, -5.2f, 0f)
                arcToRelative(2.6f, 2.6f, 0f, true, true, 5.2f, 0f)
            }
        }
    }

    val Info: ImageVector by lazy {
        filledIcon("Tunelyx.Info") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(21f, 12f)
                arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
                arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
                moveTo(12f, 11f)
                verticalLineTo(16.2f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(13.15f, 7.9f)
                arcToRelative(1.15f, 1.15f, 0f, true, true, -2.3f, 0f)
                arcToRelative(1.15f, 1.15f, 0f, true, true, 2.3f, 0f)
            }
        }
    }

    val Warning: ImageVector by lazy {
        filledIcon("Tunelyx.Warning") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10.6f, 4.6f)
                curveTo(11.2f, 3.5f, 12.8f, 3.5f, 13.4f, 4.6f)
                lineTo(20.7f, 17.6f)
                curveTo(21.3f, 18.7f, 20.5f, 20f, 19.2f, 20f)
                horizontalLineTo(4.8f)
                curveTo(3.5f, 20f, 2.7f, 18.7f, 3.3f, 17.6f)
                close()
                moveTo(12f, 9.6f)
                verticalLineTo(13.8f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(13.1f, 16.9f)
                arcToRelative(1.1f, 1.1f, 0f, true, true, -2.2f, 0f)
                arcToRelative(1.1f, 1.1f, 0f, true, true, 2.2f, 0f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        filledIcon("Tunelyx.Delete") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(20f)
                moveTo(9f, 7f)
                verticalLineTo(4.8f)
                curveTo(9f, 4.35f, 9.35f, 4f, 9.8f, 4f)
                horizontalLineTo(14.2f)
                curveTo(14.65f, 4f, 15f, 4.35f, 15f, 4.8f)
                verticalLineTo(7f)
                moveTo(6.2f, 7f)
                lineTo(7.1f, 18.6f)
                curveTo(7.18f, 19.4f, 7.85f, 20f, 8.65f, 20f)
                horizontalLineTo(15.35f)
                curveTo(16.15f, 20f, 16.82f, 19.4f, 16.9f, 18.6f)
                lineTo(17.8f, 7f)
            }
        }
    }

    val FilterList: ImageVector by lazy {
        filledIcon("Tunelyx.FilterList") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(20f)
                moveTo(7f, 12f)
                horizontalLineTo(17f)
                moveTo(10f, 17f)
                horizontalLineTo(14f)
            }
        }
    }

    val Storage: ImageVector by lazy {
        filledIcon("Tunelyx.Storage") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 5.5f)
                curveTo(4f, 4.7f, 4.7f, 4f, 5.5f, 4f)
                horizontalLineTo(18.5f)
                curveTo(19.3f, 4f, 20f, 4.7f, 20f, 5.5f)
                verticalLineTo(8.5f)
                curveTo(20f, 9.3f, 19.3f, 10f, 18.5f, 10f)
                horizontalLineTo(5.5f)
                curveTo(4.7f, 10f, 4f, 9.3f, 4f, 8.5f)
                close()
                moveTo(4f, 15.5f)
                curveTo(4f, 14.7f, 4.7f, 14f, 5.5f, 14f)
                horizontalLineTo(18.5f)
                curveTo(19.3f, 14f, 20f, 14.7f, 20f, 15.5f)
                verticalLineTo(18.5f)
                curveTo(20f, 19.3f, 19.3f, 20f, 18.5f, 20f)
                horizontalLineTo(5.5f)
                curveTo(4.7f, 20f, 4f, 19.3f, 4f, 18.5f)
                close()
                moveTo(7.5f, 7f)
                horizontalLineTo(8.5f)
                moveTo(7.5f, 17f)
                horizontalLineTo(8.5f)
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        filledIcon("Tunelyx.OpenInNew", autoMirror = true) {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 4f)
                horizontalLineTo(20f)
                verticalLineTo(10f)
                moveTo(11f, 13f)
                lineTo(20f, 4f)
                moveTo(18f, 13.5f)
                verticalLineTo(18.5f)
                curveTo(18f, 19.3f, 17.3f, 20f, 16.5f, 20f)
                horizontalLineTo(5.5f)
                curveTo(4.7f, 20f, 4f, 19.3f, 4f, 18.5f)
                verticalLineTo(7.5f)
                curveTo(4f, 6.7f, 4.7f, 6f, 5.5f, 6f)
                horizontalLineTo(10.5f)
            }
        }
    }

    val Export: ImageVector by lazy {
        filledIcon("Tunelyx.Export") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 15f)
                verticalLineTo(4f)
                moveTo(7.5f, 8.5f)
                lineTo(12f, 4f)
                lineTo(16.5f, 8.5f)
                moveTo(4f, 15.5f)
                verticalLineTo(18.5f)
                curveTo(4f, 19.3f, 4.7f, 20f, 5.5f, 20f)
                horizontalLineTo(18.5f)
                curveTo(19.3f, 20f, 20f, 19.3f, 20f, 18.5f)
                verticalLineTo(15.5f)
            }
        }
    }

    val Import: ImageVector by lazy {
        filledIcon("Tunelyx.Import") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f)
                verticalLineTo(15f)
                moveTo(7.5f, 10.5f)
                lineTo(12f, 15f)
                lineTo(16.5f, 10.5f)
                moveTo(4f, 15.5f)
                verticalLineTo(18.5f)
                curveTo(4f, 19.3f, 4.7f, 20f, 5.5f, 20f)
                horizontalLineTo(18.5f)
                curveTo(19.3f, 20f, 20f, 19.3f, 20f, 18.5f)
                verticalLineTo(15.5f)
            }
        }
    }

    val Tune: ImageVector by lazy {
        filledIcon("Tunelyx.Tune") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(11f)
                moveTo(16f, 7f)
                horizontalLineTo(20f)
                moveTo(13.5f, 4.8f)
                verticalLineTo(9.2f)
                moveTo(4f, 17f)
                horizontalLineTo(7f)
                moveTo(12f, 17f)
                horizontalLineTo(20f)
                moveTo(9.5f, 14.8f)
                verticalLineTo(19.2f)
            }
        }
    }

    val Radio: ImageVector by lazy {
        filledIcon("Tunelyx.Radio") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(5.6f, 18.4f)
                arcToRelative(9f, 9f, 0f, false, true, 0f, -12.8f)
                moveTo(18.4f, 5.6f)
                arcToRelative(9f, 9f, 0f, false, true, 0f, 12.8f)
                moveTo(8.5f, 15.5f)
                arcToRelative(5f, 5f, 0f, false, true, 0f, -7f)
                moveTo(15.5f, 8.5f)
                arcToRelative(5f, 5f, 0f, false, true, 0f, 7f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(13.7f, 12f)
                arcToRelative(1.7f, 1.7f, 0f, true, true, -3.4f, 0f)
                arcToRelative(1.7f, 1.7f, 0f, true, true, 3.4f, 0f)
            }
        }
    }

    val WifiOff: ImageVector by lazy {
        filledIcon("Tunelyx.WifiOff") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 4f)
                lineTo(20f, 20f)
                moveTo(9.2f, 9.2f)
                arcToRelative(7.5f, 7.5f, 0f, false, false, -3.2f, 1.8f)
                moveTo(18.5f, 11.2f)
                arcToRelative(9.5f, 9.5f, 0f, false, false, -6.5f, -3.2f)
                moveTo(15.2f, 14.5f)
                arcToRelative(4.8f, 4.8f, 0f, false, false, -5.8f, -0.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(13.3f, 18f)
                arcToRelative(1.3f, 1.3f, 0f, true, true, -2.6f, 0f)
                arcToRelative(1.3f, 1.3f, 0f, true, true, 2.6f, 0f)
            }
        }
    }

    val Discord: ImageVector by lazy {
        filledIcon("Tunelyx.Discord") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 6.2f)
                curveToRelative(2.3f, -0.5f, 4.7f, -0.5f, 7.0f, 0f)
                curveToRelative(2.1f, 0.8f, 3.5f, 3.2f, 4.0f, 6.5f)
                curveToRelative(0.3f, 2.0f, -0.2f, 3.8f, -1.6f, 4.7f)
                lineTo(15.2f, 18.6f)
                lineTo(14.0f, 16.9f)
                curveToRelative(-1.3f, 0.3f, -2.7f, 0.3f, -4.0f, 0f)
                lineTo(8.8f, 18.6f)
                lineTo(6.1f, 17.4f)
                curveToRelative(-1.4f, -0.9f, -1.9f, -2.7f, -1.6f, -4.7f)
                curveToRelative(0.5f, -3.3f, 1.9f, -5.7f, 4.0f, -6.5f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(10.6f, 12.2f)
                arcToRelative(1.25f, 1.25f, 0f, true, true, -2.5f, 0f)
                arcToRelative(1.25f, 1.25f, 0f, true, true, 2.5f, 0f)
                moveTo(15.9f, 12.2f)
                arcToRelative(1.25f, 1.25f, 0f, true, true, -2.5f, 0f)
                arcToRelative(1.25f, 1.25f, 0f, true, true, 2.5f, 0f)
            }
        }
    }

    val MusicNote: ImageVector by lazy {
        filledIcon("Tunelyx.MusicNote") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10f, 17.5f)
                verticalLineTo(6.2f)
                lineTo(19f, 4.5f)
                verticalLineTo(15.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(10.3f, 17.5f)
                arcToRelative(2.8f, 2.3f, 0f, true, true, -5.6f, 0f)
                arcToRelative(2.8f, 2.3f, 0f, true, true, 5.6f, 0f)
                moveTo(19.3f, 15.5f)
                arcToRelative(2.8f, 2.3f, 0f, true, true, -5.6f, 0f)
                arcToRelative(2.8f, 2.3f, 0f, true, true, 5.6f, 0f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        filledIcon("Tunelyx.Edit") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15.2f, 5.2f)
                lineTo(18.8f, 8.8f)
                lineTo(8.5f, 19.1f)
                horizontalLineTo(4.9f)
                verticalLineTo(15.5f)
                close()
                moveTo(13.2f, 7.2f)
                lineTo(16.8f, 10.8f)
            }
        }
    }

    val Translate: ImageVector by lazy {
        filledIcon("Tunelyx.Translate") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 6.5f)
                horizontalLineTo(12.5f)
                moveTo(8.2f, 4f)
                verticalLineTo(6.5f)
                moveTo(10.8f, 6.5f)
                curveToRelative(-0.7f, 2.9f, -2.5f, 5.2f, -5.3f, 6.7f)
                moveTo(6.5f, 8.6f)
                curveToRelative(1.1f, 1.8f, 2.7f, 3.2f, 4.6f, 4.1f)
                moveTo(13.2f, 19.5f)
                lineTo(16.5f, 11.2f)
                lineTo(19.8f, 19.5f)
                moveTo(14.3f, 17f)
                horizontalLineTo(18.7f)
            }
        }
    }
}
