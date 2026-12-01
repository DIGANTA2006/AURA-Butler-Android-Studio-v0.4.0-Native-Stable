package `in`.diganta.aurabutler.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Translucent "liquid glass" container. The fill is a soft vertical gradient,
 * the border is a brighter top edge that fades out (a specular highlight), and
 * an optional [tint] lets user bubbles or accent cards stand out cleanly.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    tint: Color = Color.Unspecified,
    content: @Composable BoxScope.() -> Unit
) {
    val dark = isSystemInDarkTheme()

    val fillColors = if (dark) {
        listOf(Color(0x2EFFFFFF), Color(0x12FFFFFF))
    } else {
        listOf(Color(0xB8FFFFFF), Color(0x73FFFFFF))
    }
    val edgeColors = if (tint != Color.Unspecified) {
        if (dark) {
            listOf(tint.copy(alpha = 0.70f), Color(0x24FFFFFF))
        } else {
            listOf(tint.copy(alpha = 0.65f), Color(0x66FFFFFF))
        }
    } else if (dark) {
        listOf(Color(0x66FFFFFF), Color(0x0FFFFFFF))
    } else {
        listOf(Color(0xE6FFFFFF), Color(0x40FFFFFF))
    }

    val fill = Brush.verticalGradient(colors = fillColors)
    val edge = Brush.verticalGradient(colors = edgeColors)
    val tintBrush = if (tint != Color.Unspecified) {
        Brush.verticalGradient(
            colors = listOf(tint, tint.copy(alpha = (tint.alpha * 0.45f).coerceIn(0f, 1f)))
        )
    } else {
        null
    }

    val baseModifier = modifier
        .shadow(
            elevation = 14.dp,
            shape = shape,
            clip = false,
            ambientColor = Color(0x1F000000),
            spotColor = Color(0x2E000000)
        )
        .clip(shape)
        .background(brush = fill, shape = shape)
    val tintedModifier = if (tintBrush != null) {
        baseModifier.background(brush = tintBrush, shape = shape)
    } else {
        baseModifier
    }

    Box(
        modifier = tintedModifier.border(width = 1.dp, brush = edge, shape = shape),
        content = content
    )
}

/**
 * Applies translucent glass surface tokens across every tab's Material cards and inputs
 * so the animated AuraGlassBackdrop breathes through Analyze, Plans, Memory, Health, and Settings
 * while keeping text contrast at full opacity.
 */
@Composable
fun AuraGlassThemeOverlay(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val base = MaterialTheme.colorScheme
    val surfaceAlpha = if (dark) 0.62f else 0.78f
    val variantAlpha = if (dark) 0.54f else 0.72f
    val glassScheme = base.copy(
        surface = base.surface.copy(alpha = surfaceAlpha),
        surfaceVariant = base.surfaceVariant.copy(alpha = variantAlpha),
        surfaceContainerLowest = base.surfaceContainerLowest.copy(alpha = surfaceAlpha),
        surfaceContainerLow = base.surfaceContainerLow.copy(alpha = surfaceAlpha),
        surfaceContainer = base.surfaceContainer.copy(alpha = surfaceAlpha),
        surfaceContainerHigh = base.surfaceContainerHigh.copy(alpha = variantAlpha),
        surfaceContainerHighest = base.surfaceContainerHighest.copy(alpha = variantAlpha),        primaryContainer = base.primaryContainer.copy(alpha = surfaceAlpha),
        secondaryContainer = base.secondaryContainer.copy(alpha = surfaceAlpha),
        tertiaryContainer = base.tertiaryContainer.copy(alpha = surfaceAlpha)
    )
    MaterialTheme(colorScheme = glassScheme, content = content)
}