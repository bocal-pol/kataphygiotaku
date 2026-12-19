package info.rando.refuges.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import info.rando.refuges.R

/**
 * Thème Kataphygiotaku — design system SiteV26.
 *  - Accent : domaine « Création, loisirs et voyages » (chartreuse), nuance de l'appli de rando
 *    Ultreiataku : #3f5813 sur fond clair, #92cd2d sur fond sombre.
 *  - Base commune : fonds #f3f4ef / #070809, cartes #ffffff / #15171b, encre #15171b,
 *    encre secondaire #6b7280 / #9ca3af, bordures #d1d5db / #374151, danger #dc2626 fixe,
 *    rayons 6 px (champs) et 8 px (cartes, boutons), police Inter.
 */
object Taku {
    val accentClair = Color(0xFF3F5813)
    val accentSombre = Color(0xFF92CD2D)
    val teinteClair = Color(0xFFE9EFD8)   // fond actif / sélection (maquettes Ultreiataku)
    val teinteSombre = Color(0xFF1F2A0C)
    val fondClair = Color(0xFFF3F4EF)
    val fondSombre = Color(0xFF070809)
    val carteClair = Color(0xFFFFFFFF)
    val carteSombre = Color(0xFF15171B)
    val encre = Color(0xFF15171B)
    val encreSecondaire = Color(0xFF6B7280)
    val encreSecondaireSombre = Color(0xFF9CA3AF)
    val bordure = Color(0xFFD1D5DB)
    val bordureSombre = Color(0xFF374151)
    val danger = Color(0xFFDC2626)
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val clair = lightColorScheme(
    primary = Taku.accentClair, onPrimary = Color.White,
    primaryContainer = Taku.teinteClair, onPrimaryContainer = Color(0xFF1C2807),
    secondary = Color(0xFF4B5563), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEF0E8), onSecondaryContainer = Taku.encre,
    tertiary = Color(0xFF1F5FA8), onTertiary = Color.White,
    background = Taku.fondClair, onBackground = Taku.encre,
    surface = Taku.carteClair, onSurface = Taku.encre,
    surfaceVariant = Color(0xFFEEF0E8), onSurfaceVariant = Color(0xFF4B5563),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F9F5),
    surfaceContainer = Color(0xFFF3F4EF),
    surfaceContainerHigh = Color(0xFFEDEFE7),
    surfaceContainerHighest = Color(0xFFE6E9DF),
    outline = Taku.encreSecondaire, outlineVariant = Taku.bordure,
    error = Taku.danger, onError = Color.White,
    errorContainer = Color(0xFFFEF2F2), onErrorContainer = Color(0xFF991B1B),
)

private val sombre = darkColorScheme(
    primary = Taku.accentSombre, onPrimary = Color(0xFF0D1403),
    primaryContainer = Taku.teinteSombre, onPrimaryContainer = Color(0xFFD7EEB0),
    secondary = Color(0xFF9CA3AF), onSecondary = Color(0xFF111827),
    secondaryContainer = Color(0xFF1F232A), onSecondaryContainer = Color.White,
    tertiary = Color(0xFF7EB2F0), onTertiary = Color(0xFF0B1C30),
    background = Taku.fondSombre, onBackground = Color.White,
    surface = Taku.carteSombre, onSurface = Color.White,
    surfaceVariant = Color(0xFF1F232A), onSurfaceVariant = Taku.encreSecondaireSombre,
    surfaceContainerLowest = Taku.fondSombre,
    surfaceContainerLow = Color(0xFF101215),
    surfaceContainer = Taku.carteSombre,
    surfaceContainerHigh = Color(0xFF1C1F24),
    surfaceContainerHighest = Color(0xFF24282E),
    outline = Taku.encreSecondaireSombre, outlineVariant = Taku.bordureSombre,
    error = Color(0xFFF87171), onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF3B0D0D), onErrorContainer = Color(0xFFFECACA),
)

// Échelle typographique SiteV26 (display 40, h1 28, h2 20, h3 16, body 15, body-sm 13, label 13)
private val typo = Typography().let { t ->
    fun TextStyle.inter(size: Int, line: Int, w: FontWeight, ls: Double = 0.0) =
        copy(fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = ls.sp)
    Typography(
        displaySmall = t.displaySmall.inter(40, 44, FontWeight.Bold, -0.5),
        headlineMedium = t.headlineMedium.inter(28, 34, FontWeight.Bold, -0.3),
        headlineSmall = t.headlineSmall.inter(24, 30, FontWeight.Bold, -0.2),
        titleLarge = t.titleLarge.inter(20, 28, FontWeight.SemiBold, -0.1),
        titleMedium = t.titleMedium.inter(16, 24, FontWeight.SemiBold),
        titleSmall = t.titleSmall.inter(14, 20, FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.inter(15, 22, FontWeight.Normal),
        bodyMedium = t.bodyMedium.inter(14, 20, FontWeight.Normal),
        bodySmall = t.bodySmall.inter(13, 18, FontWeight.Normal),
        labelLarge = t.labelLarge.inter(14, 18, FontWeight.SemiBold),
        labelMedium = t.labelMedium.inter(13, 16, FontWeight.SemiBold),
        labelSmall = t.labelSmall.inter(11, 14, FontWeight.Medium, 0.2),
    )
}

private val formes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Immutable
data class Extras(val teinte: Color, val succes: Color, val alerte: Color, val sombre: Boolean)

val LocalExtras = staticCompositionLocalOf { Extras(Taku.teinteClair, Color(0xFF15803D), Color(0xFFB45309), false) }

@Composable
fun TakuTheme(sombre_: Boolean = isSystemInDarkTheme(), contenu: @Composable () -> Unit) {
    val extras = if (sombre_) Extras(Taku.teinteSombre, Color(0xFF4ADE80), Color(0xFFFBBF24), true)
        else Extras(Taku.teinteClair, Color(0xFF15803D), Color(0xFFB45309), false)
    androidx.compose.runtime.CompositionLocalProvider(LocalExtras provides extras) {
        MaterialTheme(colorScheme = if (sombre_) sombre else clair, typography = typo, shapes = formes, content = contenu)
    }
}
