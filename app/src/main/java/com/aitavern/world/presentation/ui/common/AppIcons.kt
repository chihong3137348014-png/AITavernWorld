package com.aitavern.world.presentation.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Original 24px line drawings. All navigation symbols share the same stroke and optical size. */
object AppIcons {
    private fun draw(name: String, lines: PathBuilder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .apply { path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = lines) }.build()

    val World = draw("World") {
        moveTo(3f, 20f); lineTo(3f, 5f); lineTo(9f, 3f); lineTo(15f, 5f); lineTo(21f, 3f); lineTo(21f, 18f)
        lineTo(15f, 20f); lineTo(9f, 18f); close(); moveTo(9f, 3f); lineTo(9f, 18f)
        moveTo(15f, 5f); lineTo(15f, 20f)
    }
    val Library = draw("Library") {
        moveTo(12f, 6f); curveTo(9f, 3f, 5f, 3f, 2.5f, 4.5f); lineTo(2.5f, 19f)
        curveTo(6f, 17.5f, 9f, 18f, 12f, 21f); curveTo(15f, 18f, 18f, 17.5f, 21.5f, 19f)
        lineTo(21.5f, 4.5f); curveTo(19f, 3f, 15f, 3f, 12f, 6f); lineTo(12f, 21f)
        moveTo(6f, 8f); lineTo(9f, 9f); moveTo(15f, 9f); lineTo(18f, 8f)
    }
    val Modules = draw("Modules") {
        moveTo(4f, 3f); lineTo(10f, 3f); lineTo(10f, 9f); lineTo(4f, 9f); close()
        moveTo(14f, 3f); lineTo(20f, 3f); lineTo(20f, 9f); lineTo(14f, 9f); close()
        moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close()
        moveTo(17f, 13f); lineTo(17f, 21f); moveTo(13f, 17f); lineTo(21f, 17f)
    }
    val Workshop = draw("Workshop") {
        moveTo(4f, 20f); lineTo(5f, 14f); lineTo(16f, 3f); curveTo(17f, 2f, 18f, 2f, 19f, 3f)
        lineTo(21f, 5f); curveTo(22f, 6f, 22f, 7f, 21f, 8f); lineTo(10f, 19f); close()
        moveTo(14f, 5f); lineTo(19f, 10f); moveTo(5f, 14f); lineTo(10f, 19f)
        moveTo(14f, 21f); lineTo(21f, 21f)
    }
    val Shop = draw("Shop") {
        moveTo(4f, 10f); lineTo(4f, 21f); lineTo(20f, 21f); lineTo(20f, 10f)
        moveTo(2f, 10f); lineTo(5f, 3f); lineTo(19f, 3f); lineTo(22f, 10f)
        curveTo(20f, 13f, 18f, 13f, 17f, 10f); curveTo(15f, 13f, 13f, 13f, 12f, 10f)
        curveTo(10f, 13f, 8f, 13f, 7f, 10f); curveTo(5f, 13f, 3f, 13f, 2f, 10f)
        moveTo(9f, 21f); lineTo(9f, 16f); lineTo(15f, 16f); lineTo(15f, 21f)
    }
    val Backpack = draw("Backpack") {
        moveTo(9f, 5f); lineTo(9f, 3f); lineTo(15f, 3f); lineTo(15f, 5f)
        moveTo(5f, 21f); lineTo(5f, 10f); curveTo(5f, 3f, 19f, 3f, 19f, 10f); lineTo(19f, 21f); close()
        moveTo(8f, 15f); lineTo(16f, 15f); lineTo(16f, 19f); lineTo(8f, 19f); close()
        moveTo(9f, 10f); lineTo(15f, 10f)
    }
    val Relationship = draw("Relationship") {
        moveTo(12f, 20f); lineTo(4f, 12f); curveTo(-2f, 6f, 7f, -1f, 12f, 6f)
        curveTo(17f, -1f, 26f, 6f, 20f, 12f); close()
    }
    val Dice = draw("Dice") {
        moveTo(6f, 3f); lineTo(18f, 3f); curveTo(20f, 3f, 21f, 4f, 21f, 6f)
        lineTo(21f, 18f); curveTo(21f, 20f, 20f, 21f, 18f, 21f)
        lineTo(6f, 21f); curveTo(4f, 21f, 3f, 20f, 3f, 18f)
        lineTo(3f, 6f); curveTo(3f, 4f, 4f, 3f, 6f, 3f); close()
        moveTo(7.5f, 7.5f); lineTo(7.5f, 8f)
        moveTo(12f, 11.75f); lineTo(12f, 12.25f)
        moveTo(16.5f, 16f); lineTo(16.5f, 16.5f)
    }
    val Preset = draw("Preset") {
        moveTo(5f, 5f); lineTo(19f, 5f); moveTo(5f, 12f); lineTo(19f, 12f); moveTo(5f, 19f); lineTo(19f, 19f)
        moveTo(9f, 3f); lineTo(9f, 7f); moveTo(15f, 10f); lineTo(15f, 14f); moveTo(8f, 17f); lineTo(8f, 21f)
    }
    val Settings = draw("Settings") {
        for (index in 0..31) {
            val angle = index * Math.PI / 16 - Math.PI / 2
            val radius = if (index % 4 in 1..2) 10f else 8f
            val x = 12f + kotlin.math.cos(angle).toFloat() * radius
            val y = 12f + kotlin.math.sin(angle).toFloat() * radius
            if (index == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
        moveTo(15.2f, 12f); curveTo(15.2f, 16.3f, 8.8f, 16.3f, 8.8f, 12f)
        curveTo(8.8f, 7.7f, 15.2f, 7.7f, 15.2f, 12f); close()
    }
    val Territory = draw("Territory") {
        moveTo(3f, 11f); lineTo(12f, 3f); lineTo(21f, 11f); moveTo(5f, 10f); lineTo(5f, 21f)
        lineTo(19f, 21f); lineTo(19f, 10f); moveTo(10f, 21f); lineTo(10f, 15f); lineTo(14f, 15f); lineTo(14f, 21f)
        moveTo(3f, 21f); lineTo(21f, 21f)
    }
    val Explore = draw("Explore") {
        moveTo(12f, 2f); curveTo(25f, 2f, 25f, 22f, 12f, 22f); curveTo(-1f, 22f, -1f, 2f, 12f, 2f); close()
        moveTo(16f, 8f); lineTo(14f, 14f); lineTo(8f, 16f); lineTo(10f, 10f); close()
    }
    val Back = draw("Back") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    val Add = draw("Add") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
    val Item = draw("Item") {
        moveTo(4f, 7f); lineTo(12f, 3f); lineTo(20f, 7f); lineTo(20f, 17f); lineTo(12f, 21f); lineTo(4f, 17f); close()
        moveTo(4f, 7f); lineTo(12f, 11f); lineTo(20f, 7f); moveTo(12f, 11f); lineTo(12f, 21f)
    }
}
