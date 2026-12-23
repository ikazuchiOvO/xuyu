package com.xuyu.chat.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Small set of hand-drawn vector icons so the app does not need the huge material-icons-extended artifact. */
private fun PathBuilder.knob(cx: Float, cy: Float, r: Float) {
    moveTo(cx + r, cy)
    arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
    arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
    close()
}

object AppIcons {
    val Copy: ImageVector by lazy {
        ImageVector.Builder(name = "Copy", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            path(
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9.5f, 8.5f)
                horizontalLineTo(18.5f)
                curveTo(19.6f, 8.5f, 20.5f, 9.4f, 20.5f, 10.5f)
                verticalLineTo(19.5f)
                curveTo(20.5f, 20.6f, 19.6f, 21.5f, 18.5f, 21.5f)
                horizontalLineTo(9.5f)
                curveTo(8.4f, 21.5f, 7.5f, 20.6f, 7.5f, 19.5f)
                verticalLineTo(10.5f)
                curveTo(7.5f, 9.4f, 8.4f, 8.5f, 9.5f, 8.5f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 15.5f)
                curveTo(3.7f, 15.2f, 3.0f, 14.4f, 3.0f, 13.4f)
                verticalLineTo(5.5f)
                curveTo(3.0f, 4.1f, 4.1f, 3.0f, 5.5f, 3.0f)
                horizontalLineTo(13.4f)
                curveTo(14.4f, 3.0f, 15.2f, 3.7f, 15.5f, 4.5f)
            }
        }.build()
    }

    val Stop: ImageVector by lazy {
        ImageVector.Builder(name = "Stop", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(8.0f, 6.5f)
                horizontalLineTo(16.0f)
                curveTo(16.9f, 6.5f, 17.5f, 7.1f, 17.5f, 8.0f)
                verticalLineTo(16.0f)
                curveTo(17.5f, 16.9f, 16.9f, 17.5f, 16.0f, 17.5f)
                horizontalLineTo(8.0f)
                curveTo(7.1f, 17.5f, 6.5f, 16.9f, 6.5f, 16.0f)
                verticalLineTo(8.0f)
                curveTo(6.5f, 7.1f, 7.1f, 6.5f, 8.0f, 6.5f)
                close()
            }
        }.build()
    }

    val Book: ImageVector by lazy {
        ImageVector.Builder(name = "Book", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            path(
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.0f, 5.2f)
                curveTo(5.0f, 4.5f, 5.5f, 4.0f, 6.2f, 4.0f)
                horizontalLineTo(17.8f)
                curveTo(18.5f, 4.0f, 19.0f, 4.5f, 19.0f, 5.2f)
                verticalLineTo(18.8f)
                curveTo(19.0f, 19.5f, 18.5f, 20.0f, 17.8f, 20.0f)
                horizontalLineTo(6.2f)
                curveTo(5.5f, 20.0f, 5.0f, 19.5f, 5.0f, 18.8f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 4.0f)
                verticalLineTo(20.0f)
                moveTo(11.8f, 8.5f)
                horizontalLineTo(15.8f)
                moveTo(11.8f, 12.2f)
                horizontalLineTo(15.8f)
            }
        }.build()
    }

    val Sparkle: ImageVector by lazy {
        ImageVector.Builder(name = "Sparkle", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(10.2f, 2.5f)
                curveTo(10.7f, 6.3f, 12.1f, 7.7f, 15.9f, 8.2f)
                curveTo(12.1f, 8.7f, 10.7f, 10.1f, 10.2f, 13.9f)
                curveTo(9.7f, 10.1f, 8.3f, 8.7f, 4.5f, 8.2f)
                curveTo(8.3f, 7.7f, 9.7f, 6.3f, 10.2f, 2.5f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(17.6f, 13.0f)
                curveTo(17.9f, 15.1f, 18.7f, 15.9f, 20.8f, 16.2f)
                curveTo(18.7f, 16.5f, 17.9f, 17.3f, 17.6f, 19.4f)
                curveTo(17.3f, 17.3f, 16.5f, 16.5f, 14.4f, 16.2f)
                curveTo(16.5f, 15.9f, 17.3f, 15.1f, 17.6f, 13.0f)
                close()
            }
        }.build()
    }

    val Tune: ImageVector by lazy {
        ImageVector.Builder(name = "Tune", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            path(
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.0f, 7.0f)
                horizontalLineTo(20.0f)
                moveTo(4.0f, 12.0f)
                horizontalLineTo(20.0f)
                moveTo(4.0f, 17.0f)
                horizontalLineTo(20.0f)
            }
            path(fill = SolidColor(Color.Black)) {
                knob(8.0f, 7.0f, 2.2f)
                knob(15.5f, 12.0f, 2.2f)
                knob(10.0f, 17.0f, 2.2f)
            }
        }.build()
    }
}