package com.yhchat.canary.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.components.rememberFloatPreference
import com.yhchat.canary.ui.components.rememberIntPreference
import com.yhchat.canary.ui.components.rememberStringPreference

private val DarkColorScheme = darkColorScheme(
    primary = ChatPrimaryDark,
    secondary = PurpleGrey80,
    tertiary = Pink80,
    background = ChatBackgroundDark,
    surface = ChatSurfaceDark,
    onPrimary = Color(0xFF371E73),
    onSecondary = Color(0xFF332D41),
    onTertiary = Color(0xFF492532),
    onBackground = Color(0xFFE6E1E5),
    onSurface = Color(0xFFE6E1E5),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = Color(0xFFCAC4D0),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF49454F),
    scrim = Color(0xFF000000)
)

private val LightColorScheme = lightColorScheme(
    primary = ChatPrimary,
    secondary = PurpleGrey40,
    tertiary = Pink40,
    background = ChatBackground,
    surface = ChatSurface,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F),
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F),
    outline = Color(0xFF79747E),
    outlineVariant = Color(0xFFCAC4D0),
    scrim = Color(0xFF000000)
)

val LocalGlobalScale = staticCompositionLocalOf { 1.0f }
internal val LocalCustomThemeColor = staticCompositionLocalOf<Color?> { null }

@Composable
private fun customThemeColor(): Color? {
    // The picker only writes opaque RGB. Zero is unused, unlike white (-1) or purple.
    val argb by rememberIntPreference("theme_settings", "custom_primary_color", 0)
    return if (argb == 0) null else Color(argb)
}

@Composable
internal fun rememberAppColorScheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    customColor: Color? = customThemeColor()
): ColorScheme {
    val context = LocalContext.current
    val themeMode by rememberStringPreference("display_settings", "theme_mode", "system")
    val monetEnabled by rememberBooleanPreference("display_settings", "enable_monet_colors", true)
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> darkTheme
    }
    val base = if (dark) DarkColorScheme else LightColorScheme
    return when {
        customColor != null -> remember(base, customColor) { seededColorScheme(base, customColor) }
        monetEnabled && dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> base
    }
}

@Composable
fun YhchatCanaryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val customColor = customThemeColor()
    val colors = rememberAppColorScheme(darkTheme, dynamicColor, customColor)
    val globalScale by rememberFloatPreference("display_settings", "global_scale", 1.0f)
    val fontScalePercent by rememberFloatPreference("display_settings", "font_scale", 100f)
    val fontScalePreference = fontScalePercent / 100f
    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density * globalScale,
        fontScale = baseDensity.fontScale * globalScale * fontScalePreference
    )

    CompositionLocalProvider(
        LocalCustomThemeColor provides customColor,
        LocalContentColor provides colors.onSurface,
        LocalGlobalScale provides globalScale,
        LocalDensity provides scaledDensity
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = Typography,
            content = content
        )
    }
}
