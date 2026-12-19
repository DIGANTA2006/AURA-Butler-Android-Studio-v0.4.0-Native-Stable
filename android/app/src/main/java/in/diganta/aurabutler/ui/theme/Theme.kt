package `in`.diganta.aurabutler.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.diganta.aurabutler.ui.glass.AuraGlassBackdrop

// ============================================================
// AURA PROFESSIONAL DESIGN SYSTEM
// ============================================================

// --- Brand Colors ---
val AuraEmerald = Color(0xFF0E6B4E)      // Primary - trustworthy, premium
val AuraEmeraldLight = Color(0xFF1AA86D)
val AuraEmeraldContainer = Color(0xFFD1F5E2)
val AuraGold = Color(0xFFC9A03A)         // Accent - warmth, intelligence
val AuraGoldLight = Color(0xFFE5C45A)
val AuraGoldContainer = Color(0xFFFFF3D4)
val AuraSlate = Color(0xFF1E2D29)        // Neutral - professional, readable
val AuraSlateLight = Color(0xFF4A5F56)
val AuraSurface = Color(0xFFFAFBFA)      // Light surface
val AuraSurfaceVariant = Color(0xFFF2F5F3)
val AuraOutline = Color(0xFFC0C8C4)
val AuraError = Color(0xFFC0392B)
val AuraSuccess = Color(0xFF0E6B4E)

// --- Legacy Color Aliases (for backward compatibility) ---
val AuraGreen = AuraEmerald
val AuraGreenSoft = AuraEmeraldLight
val AuraCream = AuraSurface
val AuraInk = AuraSlate

private val LightColors = lightColorScheme(
    primary = AuraEmerald,
    onPrimary = Color.White,
    primaryContainer = AuraEmeraldContainer,
    onPrimaryContainer = Color(0xFF052016),
    secondary = AuraGold,
    onSecondary = Color.White,
    secondaryContainer = AuraGoldContainer,
    onSecondaryContainer = Color(0xFF3D2E00),
    tertiary = AuraEmeraldLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFB8E8D0),
    onTertiaryContainer = Color(0xFF003D28),
    error = AuraError,
    onError = Color.White,
    errorContainer = Color(0xFFFDECEA),
    onErrorContainer = Color(0xFF410002),
    background = AuraSurface,
    onBackground = AuraSlate,
    surface = AuraSurface,
    onSurface = AuraSlate,
    surfaceVariant = AuraSurfaceVariant,
    onSurfaceVariant = AuraSlateLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFCFB),
    surfaceContainer = AuraSurface,
    surfaceContainerHigh = Color(0xFFE8EDE9),
    surfaceContainerHighest = Color(0xFFDDE3DF),
    outline = AuraOutline,
    outlineVariant = Color(0xFFD0D8D4),
    inverseSurface = Color(0xFF2A322E),
    inverseOnSurface = Color(0xFFE8F0EB),
    inversePrimary = Color(0xFFA8E6C8)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD3B8),
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF0A5038),
    onPrimaryContainer = Color(0xFFC8F0DD),
    secondary = AuraGoldLight,
    onSecondary = Color(0xFF3D2E00),
    secondaryContainer = Color(0xFF574500),
    onSecondaryContainer = Color(0xFFFFF3D4),
    tertiary = Color(0xFF6FC89D),
    onTertiary = Color(0xFF003825),
    tertiaryContainer = Color(0xFF0E5038),
    onTertiaryContainer = Color(0xFFB8E8D0),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1411),
    onBackground = Color(0xFFE0E8E4),
    surface = Color(0xFF0F1411),
    onSurface = Color(0xFFE0E8E4),
    surfaceVariant = Color(0xFF3E4A44),
    onSurfaceVariant = Color(0xFFBFC8C3),
    surfaceContainerLowest = Color(0xFF090E0C),
    surfaceContainerLow = Color(0xFF171D19),
    surfaceContainer = Color(0xFF1A211D),
    surfaceContainerHigh = Color(0xFF252C28),
    surfaceContainerHighest = Color(0xFF303934),
    outline = Color(0xFF7A8882),
    outlineVariant = Color(0xFF4E5A54),
    inverseSurface = Color(0xFFE0E8E4),
    inverseOnSurface = Color(0xFF1A211D),
    inversePrimary = AuraEmerald
)

// --- Professional Shapes ---
private val AuraShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
)

// --- Professional Typography ---
private val AuraFontFamily = FontFamily.Default // System font for performance; replace with custom font if needed

private val AuraTypography = Typography(
    // Display styles - for hero sections
    displayLarge = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W700,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = -0.25.sp
    ),
    displayMedium = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W700,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp
    ),
    displaySmall = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W600,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp
    ),
    // Headline styles - for section headers
    headlineLarge = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W600,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W600,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W600,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp
    ),
    // Title styles - for card titles, dialog titles
    titleLarge = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W600,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W500,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    titleSmall = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W500,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    // Body styles - for content
    bodyLarge = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W400,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W400,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W400,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),
    // Label styles - for buttons, chips, small UI
    labelLarge = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W500,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W500,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.W500,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

// --- Semantic Colors for easy access ---
object AuraColors {
    val Primary = AuraEmerald
    val PrimaryLight = AuraEmeraldLight
    val PrimaryContainer = AuraEmeraldContainer
    val Accent = AuraGold
    val AccentLight = AuraGoldLight
    val AccentContainer = AuraGoldContainer
    val Success = AuraSuccess
    val Error = AuraError
    val Slate = AuraSlate
    val SlateLight = AuraSlateLight
    val Surface = AuraSurface
    val SurfaceVariant = AuraSurfaceVariant
    val Outline = AuraOutline
}

@Composable
fun AuraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = AuraTypography,
        shapes = AuraShapes
    ) {
        AuraGlassBackdrop(content = content)
    }
}