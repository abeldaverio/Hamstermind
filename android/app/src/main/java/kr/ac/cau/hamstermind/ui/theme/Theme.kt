package kr.ac.cau.hamstermind.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColors = darkColorScheme(
    primary = HamsterBrown80,
    secondary = HamsterBrownGrey80,
    tertiary = HamsterSand80,
)

// Only three roles are overridden, so `background`, `surface` and the rest stay
// at Material3's baseline — which is why the app currently renders on a pale
// lavender rather than anything hamster-coloured. That is the default doing its
// job, not a bug; #63 replaces the whole scheme.
private val LightColors = lightColorScheme(
    primary = HamsterBrown40,
    secondary = HamsterBrownGrey40,
    tertiary = HamsterSand40,
)

/**
 * Wrap every screen in this, including every `@Preview`. A composable rendered
 * outside it still compiles and then reads Material's own defaults, which is
 * why a preview can look right while the app does not.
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
        content = content,
    )
}
