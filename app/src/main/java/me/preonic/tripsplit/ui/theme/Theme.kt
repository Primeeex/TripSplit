package me.preonic.tripsplit.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = PineTeal,
    onPrimary = OnPineTeal,
    primaryContainer = SeaMistContainer,
    onPrimaryContainer = OnSeaMistContainer,
    secondary = SeaGlassSecondary,
    onSecondary = OnSeaGlass,
    secondaryContainer = SeaGlassContainer,
    onSecondaryContainer = OnSeaGlassContainer,
    tertiary = TerracottaTertiary,
    onTertiary = OnTerracotta,
    tertiaryContainer = TerracottaContainer,
    onTertiaryContainer = OnTerracottaContainer,
    background = PaperIvory,
    onBackground = InkCharcoal,
    surface = CrispCard,
    onSurface = InkCharcoal,
    surfaceVariant = SandSurfaceLow,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLowest = CrispCard,
    surfaceContainerLow = SandSurfaceLow,
    surfaceContainer = SandSurfaceMid,
    surfaceContainerHigh = SandSurfaceHigh,
    surfaceContainerHighest = HairlineSubtle,
    outline = HairlineOutline,
    outlineVariant = HairlineSubtle,
    error = LightError,
    onError = OnPineTeal
)

private val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnPrimary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnPrimary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurfaceCard,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurface,
    onSurfaceVariant = DarkMuted,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceCard,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkOutline,
    outline = DarkOutline,
    outlineVariant = DarkSurfaceHigh,
    error = DarkError,
    onError = DarkOnPrimary
)

val SettleWayShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun SettleWayTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // Intentionally use the curated Warm Travel Ledger palette rather than random wallpaper tints
    // so pine teal, ivory paper, and terracotta credit/debt semantics stay unmistakable.
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        typography = SettleWayTypography,
        shapes = SettleWayShapes,
        content = content
    )
}
