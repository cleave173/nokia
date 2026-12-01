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
 * Классическая чёрная палитра Nokia 105 / 1280: матовый графит, серебристый кант и тёмный ОК.
 */
object NokiaColors {
    val HousingTop = Color(0xFF23262C)
    val HousingMid = Color(0xFF191B20)
    val HousingBottom = Color(0xFF111317)

    val BezelTop = Color(0xFF7B8494)
    val BezelMid = Color(0xFF434954)
    val BezelBottom = Color(0xFF232730)

    val LcdBackground = Color(0xFFCDE3A3)
    val LcdGridLine = Color(0x080F1E08)
    val LcdInkPrimary = Color(0xFF0D1707)
    val LcdInkSecondary = Color(0xFF243B15)
    val LcdDivider = Color(0x330D1707)
    val LcdSoftBarBg = Color(0x0D0D1707)

    val KeyWell = Color(0xFF0A0B0E)
    val KeyTop = Color(0xFF3E434D)
    val KeyMid = Color(0xFF2C3038)
    val KeyBottom = Color(0xFF20232A)
    val KeyBorder = Color(0xFF565D6B)
    val KeyBorderBottom = Color(0xFF13151A)
    val KeyShadow = Color(0xFF0E1014)
    val KeySubLabel = Color(0xFFA8B2C2)

    val GreenTop = Color(0xFF2BC460)
    val GreenMid = Color(0xFF179443)
    val GreenBottom = Color(0xFF106E31)
    val GreenBorder = Color(0xFF86EFAC)
    val GreenBorderBottom = Color(0xFF09451E)
    val GreenShadow = Color(0xFF09451E)

    val RedTop = Color(0xFFE84C4C)
    val RedMid = Color(0xFFC42323)
    val RedBottom = Color(0xFF941616)
    val RedBorder = Color(0xFFFCA5A5)
    val RedBorderBottom = Color(0xFF5E0D0D)
    val RedShadow = Color(0xFF5E0D0D)

    val DpadWellTop = Color(0xFF07080B)
    val DpadWellBottom = Color(0xFF12141A)
    val ChromeTop = Color(0xFF3C424D)
    val ChromeMid = Color(0xFF2A2E37)
    val ChromeBottom = Color(0xFF1E2128)
    val ChromeBorder = Color(0xFFCBD5E1)
    val ChromeShadow = Color(0xFF0C0E12)
    val ChromeNotch = Color(0xE6090B0F)
    val ChromeNotchHighlight = Color(0x66CBD5E1)
    val DpadInk = Color(0xFFF1F5F9)
    val DpadGlowFill = Color(0xFF3B82F6)
    val DpadGlowHighlight = Color(0xFFDBEAFE)

    val OkWell = Color(0xFF0A0C10)
    val OkTop = Color(0xFF4B5260)
    val OkMid = Color(0xFF323742)
    val OkBottom = Color(0xFF22262E)
    val OkBorder = Color(0xFF8D97A8)
    val OkPressedBorder = Color(0xFF93C5FD)
    val OkShadow = Color(0xFF101217)

    val SectionDivider = Color(0x24FFFFFF)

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
