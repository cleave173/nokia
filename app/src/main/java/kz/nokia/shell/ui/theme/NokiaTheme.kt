package kz.nokia.shell.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density

/**
 * Точная цветовая палитра эталона B1.1 («Графит + Хром»).
 */
object NokiaColors {
    val HousingTop = Color(0xFF272B33)
    val HousingMid = Color(0xFF1D2027)
    val HousingBottom = Color(0xFF15181E)

    val BezelTop = Color(0xFF6E7787)
    val BezelMid = Color(0xFF3D4452)
    val BezelBottom = Color(0xFF232730)

    val LcdBackground = Color(0xFFCDE3A3)
    val LcdGridLine = Color(0x080F1E08)
    val LcdInkPrimary = Color(0xFF0D1707)
    val LcdInkSecondary = Color(0xFF243B15)
    val LcdDivider = Color(0x330D1707)
    val LcdSoftBarBg = Color(0x0D0D1707)

    val KeyWell = Color(0xFF0B0D11)
    val KeyTop = Color(0xFF4F5666)
    val KeyMid = Color(0xFF373C48)
    val KeyBottom = Color(0xFF282C36)
    val KeyBorder = Color(0xFF6E778A)
    val KeyBorderBottom = Color(0xFF1A1D24)
    val KeyShadow = Color(0xFF15181F)
    val KeySubLabel = Color(0xFFC2CCDB)

    val GreenTop = Color(0xFF34D66C)
    val GreenMid = Color(0xFF1BA64B)
    val GreenBottom = Color(0xFF127D36)
    val GreenBorder = Color(0xFF9DF7BC)
    val GreenBorderBottom = Color(0xFF0A5222)
    val GreenShadow = Color(0xFF0B5223)

    val RedTop = Color(0xFFF55858)
    val RedMid = Color(0xFFD42626)
    val RedBottom = Color(0xFFA31717)
    val RedBorder = Color(0xFFFFB3B3)
    val RedBorderBottom = Color(0xFF6B0D0D)
    val RedShadow = Color(0xFF6B0D0D)

    val DpadWellTop = Color(0xFF090B0F)
    val DpadWellBottom = Color(0xFF151820)
    val ChromeTop = Color(0xFFE2E8F0)
    val ChromeMid = Color(0xFFAEB8C7)
    val ChromeBottom = Color(0xFF778294)
    val ChromeBorder = Color(0xFFF1F5F9)
    val ChromeShadow = Color(0xFF3F4654)
    val ChromeNotch = Color(0x590F172A)
    val DpadInk = Color(0xFF141923)
    val DpadGlowFill = Color(0xFF3B82F6)
    val DpadGlowHighlight = Color(0xFFBFDBFE)

    val OkWell = Color(0xFF0D1016)
    val OkTop = Color(0xFF4B74BD)
    val OkMid = Color(0xFF2C4F8F)
    val OkBottom = Color(0xFF1D3769)
    val OkBorder = Color(0xFFA8C4F5)
    val OkShadow = Color(0xFF122245)

    val SectionDivider = Color(0x26FFFFFF)

    val HousingGradient: Brush = Brush.verticalGradient(
        0.0f to HousingTop,
        0.52f to HousingMid,
        1.0f to HousingBottom
    )

    val BezelGradient: Brush = Brush.verticalGradient(
        listOf(BezelTop, BezelMid, BezelBottom)
    )
}

private val NokiaDarkColorScheme = darkColorScheme(
    primary = NokiaColors.OkMid,
    background = NokiaColors.HousingBottom,
    surface = NokiaColors.HousingMid,
    onPrimary = Color.White,
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun NokiaShellTheme(content: @Composable () -> Unit) {
    val currentDensity = LocalDensity.current
    val clampedDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale.coerceIn(1.0f, 1.12f)
    )
    MaterialTheme(
        colorScheme = NokiaDarkColorScheme
    ) {
        CompositionLocalProvider(
            LocalDensity provides clampedDensity,
            LocalTextStyle provides TextStyle(
                fontFamily = FontFamily.Monospace
            ),
            content = content
        )
    }
}
