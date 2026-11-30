package app.rainerr.weather.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import android.os.Build
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.rainerr.weather.domain.Sky

private val scheme = darkColorScheme(
    primary = Color(0xFF8AB4FF),
    onPrimary = Color(0xFF00214F),
    secondary = Color(0xFFFFC94D),
    background = Color(0xFF0E1B2E),
    surface = Color(0xFF14243A),
    surfaceContainer = Color(0xFF1A2C45),
    surfaceContainerHigh = Color(0xFF213654),
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFC5D0DE),
    outline = Color(0x33FFFFFF),
)

private val base = Typography()
private val typography = base.copy(
    displayLarge = TextStyle(fontSize = 104.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-4).sp, lineHeight = 104.sp),
    // Headings sit a little tighter than Material's default, so they read as set rather than typed.
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp),
    titleMedium = base.titleMedium.copy(letterSpacing = (-0.1).sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium),
    displayMedium = base.displayMedium.copy(letterSpacing = (-0.9).sp),
)

/** [dynamicColor] applies the wallpaper-based Material You palette on Android 12 and newer. */
@Composable
fun RainerrTheme(dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    // Remembered: a new scheme object on every recomposition would redraw the whole app each time.
    val colors = remember(dynamicColor, LocalConfiguration.current) {
        if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // The app is always dark (white text over the sky), so only the dark dynamic palette is used.
            dynamicDarkColorScheme(context).copy(onBackground = Color.White, onSurface = Color.White)
        } else {
            scheme
        }
    }
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

/** Card surface on top of the sky gradient: a dark veil keeps white text readable on bright skies. */
val CardVeil = Color(0x3D000000)
val CardStroke = Color(0x1FFFFFFF)

/**
 * Light from above: a surface's edge is brightest along its top and fades away down the sides, so the
 * card reads as lit glass rather than a drawn outline. Used in place of [CardStroke] on resting panels;
 * [CardStroke] stays for input fields and outlined controls, whose boundary has to be visible all round.
 */
val LitEdge = Brush.verticalGradient(0f to Color(0x38FFFFFF), 0.4f to Color(0x10FFFFFF), 1f to Color(0x06FFFFFF))

/**
 * The ground of the screens without a sky (Locations, Settings): the clear night sky's own dark, a touch
 * lighter towards the bottom, so leaving the forecast keeps you under the same light instead of on a flat panel.
 */
val NightField = Brush.verticalGradient(listOf(Color(0xFF0B1627), Color(0xFF162840)))

val TextDim = Color(0xD9FFFFFF)
val TextFaint = Color(0xB8FFFFFF)
val RainBlue = Color(0xFF6CB8FF)

/** Sky gradient (top, bottom) for a condition and time of day. */
fun skyColors(sky: Sky, isDay: Boolean): Pair<Color, Color> = if (isDay) when (sky) {
    // Bottom colours stay dark enough for white text (contrast 4.5:1 or better on cards).
    Sky.CLEAR -> Color(0xFF1859BC) to Color(0xFF3F8FD6)
    Sky.PARTLY -> Color(0xFF35639E) to Color(0xFF5F8DBF)
    Sky.CLOUDY -> Color(0xFF4A596F) to Color(0xFF6F7F94)
    Sky.FOG -> Color(0xFF5A6675) to Color(0xFF818D9B)
    Sky.DRIZZLE, Sky.RAIN, Sky.SLEET -> Color(0xFF2A3644) to Color(0xFF4D5C6E)
    Sky.SNOW -> Color(0xFF4F6788) to Color(0xFF7088A6)
    Sky.THUNDER -> Color(0xFF262D3D) to Color(0xFF515A70)
} else when (sky) {
    Sky.CLEAR -> Color(0xFF070C1F) to Color(0xFF26345E)
    Sky.PARTLY -> Color(0xFF10172C) to Color(0xFF34405D)
    Sky.CLOUDY -> Color(0xFF181E28) to Color(0xFF384252)
    Sky.FOG -> Color(0xFF1F242B) to Color(0xFF454D57)
    Sky.DRIZZLE, Sky.RAIN, Sky.SLEET -> Color(0xFF0D1218) to Color(0xFF27313D)
    Sky.SNOW -> Color(0xFF1A2333) to Color(0xFF475873)
    Sky.THUNDER -> Color(0xFF0B0E15) to Color(0xFF282D3C)
}
