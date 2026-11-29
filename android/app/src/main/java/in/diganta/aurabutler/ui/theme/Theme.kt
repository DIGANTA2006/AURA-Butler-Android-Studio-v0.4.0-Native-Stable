package `in`.diganta.aurabutler.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import `in`.diganta.aurabutler.ui.glass.AuraGlassBackdrop

val AuraGreen = Color(0xFF18362C)
val AuraGreenSoft = Color(0xFF31594B)
val AuraGold = Color(0xFFD6B66A)
val AuraCream = Color(0xFFF6F3EC)
val AuraInk = Color(0xFF17201D)

// Glass tones: the surfaces are translucent so the animated backdrop shows through
// cards, sheets, the top bar, the composer and the navigation bar.
private val LightColors = lightColorScheme(
    primary = AuraGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDEBE4),
    onPrimaryContainer = Color(0xFF0A241B),
    secondary = Color(0xFF735E28),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE8A9),
    onSecondaryContainer = Color(0xFF251A00),
    background = AuraCream,
    onBackground = AuraInk,
    surface = Color(0xD9FFFBF5),
    onSurface = AuraInk,
    surfaceVariant = Color(0xB8E7E5DD),
    onSurfaceVariant = Color(0xFF454943),
    surfaceContainerLowest = Color(0x99FFFFFF),
    surfaceContainerLow = Color(0xCCFFFBF5),
    surfaceContainer = Color(0xD9FFFBF5),
    surfaceContainerHigh = Color(0xE6FFFBF5),
    surfaceContainerHighest = Color(0xF2FFFBF5),
    error = Color(0xFFBA1A1A)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA8D5C1),
    onPrimary = Color(0xFF083729),
    primaryContainer = Color(0xFF244F40),
    onPrimaryContainer = Color(0xFFC3F1DB),
    secondary = AuraGold,
    onSecondary = Color(0xFF3D2F00),
    secondaryContainer = Color(0xFF574500),
    onSecondaryContainer = Color(0xFFFFE08A),
    background = Color(0xFF111410),
    onBackground = Color(0xFFE2E4DE),
    surface = Color(0xCC171B17),
    onSurface = Color(0xFFE2E4DE),
    surfaceVariant = Color(0xB3414842),
    onSurfaceVariant = Color(0xFFC1C9C2),
    surfaceContainerLowest = Color(0x66101410),
    surfaceContainerLow = Color(0xB3171B17),
    surfaceContainer = Color(0xCC171B17),
    surfaceContainerHigh = Color(0xE6202520),
    surfaceContainerHighest = Color(0xF2283028)
)

// Rounder corners across cards, sheets and dialogs.
private val AuraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun AuraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = MaterialTheme.typography,
        shapes = AuraShapes
    ) {
        AuraGlassBackdrop(content = content)
    }
}