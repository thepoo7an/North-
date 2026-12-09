package ir.thepoo7an.north.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * North's own glyphs. The Material icon artifact only ships a handful of shapes and the
 * "extended" one adds ~6 MB for the six icons this app needs, so they are drawn here:
 * 24×24, single stroke, same optical weight as the rest of the chrome.
 */
object NorthIcons {
    private fun icon(name: String, build: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f).apply {
            path(fill = SolidColor(Color.White), stroke = null, strokeLineWidth = 0f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
                strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
                pathFillType = androidx.compose.ui.graphics.PathFillType.NonZero, pathBuilder = build)
        }.build()

    /** Three sliders — the "adjust effects" affordance. */
    val Tune: ImageVector = icon("Tune") {
        // three horizontal tracks with a knob on each
        moveTo(3f, 6f); lineTo(21f, 6f)
        moveTo(3f, 12f); lineTo(21f, 12f)
        moveTo(3f, 18f); lineTo(21f, 18f)
        moveTo(8f, 6f); arcToRelative(2f, 2f, 0f, true, true, 0.01f, 0f)
        moveTo(16f, 12f); arcToRelative(2f, 2f, 0f, true, true, 0.01f, 0f)
        moveTo(10f, 18f); arcToRelative(2f, 2f, 0f, true, true, 0.01f, 0f)
    }

    /** Torch: a bulb with rays. */
    val Torch: ImageVector = icon("Torch") {
        moveTo(9.5f, 3f); lineTo(14.5f, 3f); lineTo(14.5f, 8f); lineTo(13f, 10f); lineTo(13f, 15f)
        lineTo(11f, 15f); lineTo(11f, 10f); lineTo(9.5f, 8f); close()
        moveTo(11f, 15f); lineTo(11f, 21f); lineTo(13f, 21f); lineTo(13f, 15f)
        moveTo(6f, 5f); lineTo(3f, 4f)
        moveTo(6f, 9f); lineTo(3.5f, 10f)
        moveTo(18f, 5f); lineTo(21f, 4f)
        moveTo(18f, 9f); lineTo(20.5f, 10f)
    }

    /** Exposure compensation: a plus/minus in a circle. */
    val Exposure: ImageVector = icon("Exposure") {
        moveTo(12f, 3f); arcToRelative(9f, 9f, 0f, true, true, 0.01f, 0f)
        moveTo(7.5f, 9f); lineTo(12.5f, 9f)
        moveTo(10f, 6.5f); lineTo(10f, 11.5f)
        moveTo(14f, 15f); lineTo(19f, 15f)
    }

    /** Flash bolt. */
    val Flash: ImageVector = icon("Flash") {
        moveTo(13f, 2f); lineTo(5f, 13.5f); lineTo(11f, 13.5f); lineTo(10f, 22f)
        lineTo(19f, 10.5f); lineTo(13f, 10.5f); close()
    }

    /** Camera body with a lens ring. */
    val Camera: ImageVector = icon("Camera") {
        moveTo(3f, 8f)
        lineTo(6.5f, 8f); lineTo(8f, 5.5f); lineTo(16f, 5.5f); lineTo(17.5f, 8f); lineTo(21f, 8f)
        lineTo(21f, 19f); lineTo(3f, 19f); close()
        moveTo(12f, 10.5f); arcToRelative(3.4f, 3.4f, 0f, true, true, 0.01f, 0f)
    }

    /** Video camera body + lens cone. */
    val Video: ImageVector = icon("Video") {
        moveTo(3f, 7f); lineTo(15f, 7f); lineTo(15f, 17f); lineTo(3f, 17f); close()
        moveTo(15f, 10.5f); lineTo(21f, 7.5f); lineTo(21f, 16.5f); lineTo(15f, 13.5f); close()
    }

    /** Grid: 2×2 rule-of-thirds style frame. */
    val Grid: ImageVector = icon("Grid") {
        moveTo(3f, 3f); lineTo(21f, 3f); lineTo(21f, 21f); lineTo(3f, 21f); close()
        moveTo(9f, 3f); lineTo(9f, 21f)
        moveTo(15f, 3f); lineTo(15f, 21f)
        moveTo(3f, 9f); lineTo(21f, 9f)
        moveTo(3f, 15f); lineTo(21f, 15f)
    }

    /** Photo library: a stack of prints. */
    val Library: ImageVector = icon("Library") {
        moveTo(4f, 6f); lineTo(16f, 6f); lineTo(16f, 18f); lineTo(4f, 18f); close()
        moveTo(8f, 6f); lineTo(8f, 2.5f); lineTo(20f, 2.5f); lineTo(20f, 14.5f); lineTo(16f, 14.5f)
        // a small hill inside the front print
        moveTo(6f, 15f); lineTo(9.5f, 10.5f); lineTo(12f, 13f); lineTo(14f, 11f); lineTo(14f, 15f)
    }

    /** Plus, for "add layer"/"add photo". */
    val Plus: ImageVector = icon("Plus") {
        moveTo(12f, 4f); lineTo(12f, 20f)
        moveTo(4f, 12f); lineTo(20f, 12f)
    }

    /** Cross, for closing sheets. */
    val X: ImageVector = icon("X") {
        moveTo(5f, 5f); lineTo(19f, 19f)
        moveTo(19f, 5f); lineTo(5f, 19f)
    }

    /** Back chevron; drawn mirrored, so it is RTL-aware through the layout direction. */
    val Back: ImageVector = icon("Back") {
        moveTo(15f, 4f); lineTo(7f, 12f); lineTo(15f, 20f)
    }

    /** Check, for the export action. */
    val Check: ImageVector = icon("Check") {
        moveTo(4f, 12.5f); lineTo(9.5f, 18f); lineTo(20f, 6.5f)
    }

    /** Gear, for the permission screen's "open settings". */
    val Settings: ImageVector = icon("Settings") {
        moveTo(12f, 2.5f); lineTo(14f, 5.2f); lineTo(17.2f, 4.4f); lineTo(18f, 7.6f); lineTo(21f, 9f)
        lineTo(19.6f, 12f); lineTo(21f, 15f); lineTo(18f, 16.4f); lineTo(17.2f, 19.6f); lineTo(14f, 18.8f)
        lineTo(12f, 21.5f); lineTo(10f, 18.8f); lineTo(6.8f, 19.6f); lineTo(6f, 16.4f); lineTo(3f, 15f)
        lineTo(4.4f, 12f); lineTo(3f, 9f); lineTo(6f, 7.6f); lineTo(6.8f, 4.4f); lineTo(10f, 5.2f)
        close()
        moveTo(12f, 8.6f); arcToRelative(3.4f, 3.4f, 0f, true, true, 0.01f, 0f)
    }
}
