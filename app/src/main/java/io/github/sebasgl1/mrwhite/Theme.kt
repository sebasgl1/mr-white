package io.github.sebasgl1.mrwhite

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/** Estilo gráfico de la app. Las reglas y las pantallas son las mismas; solo cambia cómo se dibujan. */
enum class Look(val label: String) { EXPEDIENTE("Expediente secreto"), CLASICO("Clásico") }

val LocalLook = staticCompositionLocalOf { Look.EXPEDIENTE }

/** true si se está dibujando con el estilo Expediente. */
val dossier: Boolean @Composable @ReadOnlyComposable get() = LocalLook.current == Look.EXPEDIENTE

/** Colores con significado (roles, palabra, elegido) según el estilo y el fondo donde van. */
class Pal(
    val accent: Color, val word: Color, val civil: Color, val under: Color, val white: Color, val mayor: Color,
    val pick: Color, val onPick: Color,
)

val Ink = Color(0xFF101114)
val Gold = Color(0xFFF2C230)
private val PaperInk = Color(0xFF2A241C)
val Cream = Color(0xFFF1E6CB)
val StampRed = Color(0xFFA81E1A)

private val ClassicPal = Pal(
    accent = Gold, word = Gold, civil = Color(0xFF4FD1A0), under = Color(0xFFFF6B57), white = Color(0xFFF5F5F0), mayor = Gold,
    pick = Gold, onPick = Ink,
)
private val PaperPal = Pal(
    accent = StampRed, word = PaperInk, civil = Color(0xFF2F5D3A), under = StampRed, white = PaperInk, mayor = Color(0xFF7A4A12),
    pick = StampRed, onPick = Color(0xFFFBF1DA),
)
val LocalPal = staticCompositionLocalOf { ClassicPal }
val pal: Pal @Composable @ReadOnlyComposable get() = LocalPal.current

val Elite = FontFamily(Font(R.font.elite))
val Courier = FontFamily(Font(R.font.courier), Font(R.font.courierb, FontWeight.Bold))
val Staat = FontFamily(Font(R.font.stat))

private val ClassicScheme = darkColorScheme(
    primary = Color(0xFFF5F5F0), onPrimary = Ink,
    secondaryContainer = Color(0xFF3A3420), onSecondaryContainer = Gold,
    background = Ink, onBackground = Color(0xFFEDEDE8),
    surface = Color(0xFF1B1D22), onSurface = Color(0xFFEDEDE8),
    surfaceVariant = Color(0xFF2A2D34), onSurfaceVariant = Color(0xFF9A9FAB),
    error = Color(0xFFFF6B57), outline = Color(0xFF3E424B),
)

/** Sobre el escritorio de cuero verde: textos crema. */
private val DeskScheme = darkColorScheme(
    primary = Cream, onPrimary = PaperInk,
    background = Color(0xFF1B302A), onBackground = Cream,
    surface = Color(0xFF1B302A), onSurface = Cream,
    surfaceVariant = Color(0xFF29433B), onSurfaceVariant = Color(0xFFD9CFB4),
    outline = Color(0xFFC9BD9C),
)

/** Sobre papel: tinta oscura. */
private val PaperScheme = lightColorScheme(
    primary = StampRed, onPrimary = Color(0xFFFBF1DA),
    secondaryContainer = Color(0xFFE3D3A8), onSecondaryContainer = PaperInk,
    background = Color(0xFFEFE4C6), onBackground = PaperInk,
    surface = Color(0xFFEFE4C6), onSurface = PaperInk,
    surfaceVariant = Color(0xFFDDCDA3), onSurfaceVariant = Color(0xFF5C4F3A),
    surfaceContainerHighest = Color(0xFFDDCDA3), surfaceContainerHigh = Color(0xFFF1E7CB),
    error = StampRed, outline = Color(0xFF7A6A4C),
)

private val CourierType = Typography().run {
    copy(
        bodyLarge = bodyLarge.copy(fontFamily = Courier), bodyMedium = bodyMedium.copy(fontFamily = Courier),
        bodySmall = bodySmall.copy(fontFamily = Courier), labelLarge = labelLarge.copy(fontFamily = Courier, fontWeight = FontWeight.Bold),
        labelMedium = labelMedium.copy(fontFamily = Courier), labelSmall = labelSmall.copy(fontFamily = Courier),
        titleLarge = titleLarge.copy(fontFamily = Elite), titleMedium = titleMedium.copy(fontFamily = Elite),
        headlineSmall = headlineSmall.copy(fontFamily = Elite),
    )
}

@Composable
private fun Themed(scheme: ColorScheme, type: Typography, p: Pal, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type) {
        CompositionLocalProvider(
            LocalPal provides p, LocalContentColor provides scheme.onBackground, LocalTextStyle provides type.bodyLarge,
            content = content,
        )
    }
}

@Composable
fun MrWhiteTheme(look: Look, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLook provides look) {
        val inner: @Composable () -> Unit = {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
        }
        if (look == Look.EXPEDIENTE) Themed(DeskScheme, CourierType, PaperPal, inner)
        else Themed(ClassicScheme, Typography(), ClassicPal, inner)
    }
}

/** Lo que va escrito sobre papel (hojas, carpetas, diálogos). En el estilo clásico no cambia nada. */
@Composable
fun OnPaper(content: @Composable () -> Unit) {
    if (dossier) Themed(PaperScheme, CourierType, PaperPal, content) else content()
}
