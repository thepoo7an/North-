package ir.thepoo7an.north.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * North's palette: near-black chrome, warm off-white type, one amber accent (the same
 * colour as the launcher icon's rim so the app and the icon read as one thing).
 * Controls are deliberately low-contrast until selected — the photo is the subject.
 */
object NorthColors {
    val Black = Color(0xFF0A0A0B)
    val Chrome = Color(0xFF120E0A)
    val Surface = Color(0xFF17171A)
    val SurfaceHigh = Color(0xFF232327)
    val Cream = Color(0xFFE9E5DF)
    val Amber = Color(0xFFE0A66B)
    val Record = Color(0xFFFF4438)
    val TextDim = Color(0xB0FFFFFF)
    val TextFaint = Color(0x66FFFFFF)
    val Stroke = Color(0x2EFFFFFF)
    val Glass = Color(0x3D000000)
    val GlassHigh = Color(0x59000000)
}

private val NorthTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 0.1.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, letterSpacing = 0.1.sp),
    bodySmall = TextStyle(fontSize = 12.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.4.sp),
)

@Composable
fun NorthTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = NorthColors.Cream,
            onPrimary = NorthColors.Black,
            secondary = NorthColors.Amber,
            background = NorthColors.Black,
            onBackground = NorthColors.Cream,
            surface = NorthColors.Surface,
            onSurface = NorthColors.Cream,
            surfaceVariant = NorthColors.SurfaceHigh,
            onSurfaceVariant = NorthColors.TextDim,
            error = NorthColors.Record,
        ),
        typography = NorthTypography,
        content = content,
    )
}
