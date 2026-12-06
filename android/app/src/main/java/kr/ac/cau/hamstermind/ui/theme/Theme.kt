package kr.ac.cau.hamstermind.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// Every role is set, not only primary/secondary/tertiary: a role left out
// falls back to Material's baseline purple, and a surface or an outline in
// lavender is exactly the "two apps stitched together" look #63 removes.
private val LightColors = lightColorScheme(
    primary = CaramelLight,
    onPrimary = OnCaramelLight,
    primaryContainer = CaramelContainerLight,
    onPrimaryContainer = OnCaramelContainerLight,
    secondary = CocoaLight,
    onSecondary = OnCocoaLight,
    secondaryContainer = CocoaContainerLight,
    onSecondaryContainer = OnCocoaContainerLight,
    tertiary = SeedLight,
    onTertiary = OnSeedLight,
    tertiaryContainer = SeedContainerLight,
    onTertiaryContainer = OnSeedContainerLight,
    background = CreamBackground,
    onBackground = OnCreamBackground,
    surface = CreamBackground,
    onSurface = OnCreamBackground,
    surfaceVariant = CreamSurfaceVariant,
    onSurfaceVariant = OnCreamSurfaceVariant,
    outline = CreamOutline,
    outlineVariant = CreamOutlineVariant,
    surfaceContainerLowest = CreamContainerLowest,
    surfaceContainerLow = CreamContainerLow,
    surfaceContainer = CreamContainer,
    surfaceContainerHigh = CreamContainerHigh,
    surfaceContainerHighest = CreamContainerHighest,
)

private val DarkColors = darkColorScheme(
    primary = CaramelDark,
    onPrimary = OnCaramelDark,
    primaryContainer = CaramelContainerDark,
    onPrimaryContainer = OnCaramelContainerDark,
    secondary = CocoaDark,
    onSecondary = OnCocoaDark,
    secondaryContainer = CocoaContainerDark,
    onSecondaryContainer = OnCocoaContainerDark,
    tertiary = SeedDark,
    onTertiary = OnSeedDark,
    tertiaryContainer = SeedContainerDark,
    onTertiaryContainer = OnSeedContainerDark,
    background = BurrowBackground,
    onBackground = OnBurrowBackground,
    surface = BurrowBackground,
    onSurface = OnBurrowBackground,
    surfaceVariant = BurrowSurfaceVariant,
    onSurfaceVariant = OnBurrowSurfaceVariant,
    outline = BurrowOutline,
    outlineVariant = BurrowOutlineVariant,
    surfaceContainerLowest = BurrowContainerLowest,
    surfaceContainerLow = BurrowContainerLow,
    surfaceContainer = BurrowContainer,
    surfaceContainerHigh = BurrowContainerHigh,
    surfaceContainerHighest = BurrowContainerHighest,
)

/**
 * Rounder than Material's defaults, to echo the trading-card corners
 * (HamsterCard draws its frame at 16 dp, which is `large`).
 */
private val HamstermindShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Wrap every screen in this, including every `@Preview`. A composable rendered
 * outside it still compiles and then reads Material's own defaults, which is
 * why a preview can look right while the app does not.
 *
 * Follows the system's dark mode. The rarity colours do not change with it:
 * see Color.kt.
 *
 * `dynamicColor` defaults to false, unlike the Android Studio template. The
 * cards are the artwork and their rarity is communicated by colour, so letting
 * the device wallpaper repaint the palette would undermine the one thing the UI
 * has to get right. Pass `dynamicColor = true` to try it.
 */
@Composable
fun HamstermindTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        // Material You exists from API 31 only, and minSdk is 26, so the
        // version check is load-bearing — not boilerplate to delete.
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = HamstermindTypography,
        shapes = HamstermindShapes,
        content = content,
    )
}
