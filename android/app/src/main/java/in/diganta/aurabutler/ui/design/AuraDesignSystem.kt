package `in`.diganta.aurabutler.ui.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * AURA Design System — unified tokens for professional butler UI.
 * All spacing, elevation, border radius, shape, and animation values flow from here.
 * Colors are accessed directly via MaterialTheme.colorScheme inside @Composable functions.
 */

/** Spacing scale (dp). */
object AuraSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val xxl = 48.dp
}

/** Elevation levels (dp). */
object AuraElevation {
    val card = 2.dp
    val raised = 4.dp
    val overlay = 8.dp
    val dialog = 16.dp
}

/** Border radius scale (dp). */
object AuraRadius {
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val full = 999.dp
}

/** Component shape definitions. */
object AuraShapes {
    val card = RoundedCornerShape(AuraRadius.md)
    val button = RoundedCornerShape(AuraRadius.sm)
    val chip = RoundedCornerShape(AuraRadius.full)
    val textField = RoundedCornerShape(AuraRadius.md)
    val dialog = RoundedCornerShape(AuraRadius.lg)
}

/** Animation durations (ms). */
object AuraDuration {
    val fast = 150L
    val normal = 250L
    val slow = 400L
}
