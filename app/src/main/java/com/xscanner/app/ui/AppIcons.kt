package com.xscanner.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Small custom icons, so we don't need the big extended-icons library. */
object AppIcons {

    val Radar: ImageVector by lazy {
        ImageVector.Builder(
            name = "Radar",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(2f, 12f)
            arcTo(10f, 10f, 0f, false, true, 22f, 12f)
            arcTo(10f, 10f, 0f, false, true, 2f, 12f)
            moveTo(7f, 12f)
            arcTo(5f, 5f, 0f, false, true, 17f, 12f)
            arcTo(5f, 5f, 0f, false, true, 7f, 12f)
            moveTo(12f, 12f)
            lineTo(18.5f, 5.5f)
        }.build()
    }

    val Wifi: ImageVector by lazy {
        ImageVector.Builder(
            name = "Wifi",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(9.17f, 16.17f)
            arcTo(4f, 4f, 0f, false, true, 14.83f, 16.17f)
            moveTo(6.34f, 13.34f)
            arcTo(8f, 8f, 0f, false, true, 17.66f, 13.34f)
            moveTo(3.51f, 10.51f)
            arcTo(12f, 12f, 0f, false, true, 20.49f, 10.51f)
        }.path(fill = SolidColor(Color.Black)) {
            moveTo(10.5f, 19f)
            arcTo(1.5f, 1.5f, 0f, false, true, 13.5f, 19f)
            arcTo(1.5f, 1.5f, 0f, false, true, 10.5f, 19f)
            close()
        }.build()
    }
}
