package vpn.aceinjector.pro.by.toxicdeemodder.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

data class AceExtendedColors(
    val gold: Color = AceGold,
    val onGold: Color = AceOnGold,
    val success: Color = AceGreenDark,
    val warning: Color = Color(0xFF9A6A00),
    val danger: Color = AceRedDark,
    val isDark: Boolean = false,
    val accent: Color = AceAccentDefault,
    val accentDeep: Color = AceAccentDeep,
)

val LocalAceColors = staticCompositionLocalOf { AceExtendedColors() }

enum class NightModeOption(val key: String, val label: String) {
    SYSTEM("system", "Follow system"),
    LIGHT("off", "Light"),
    DARK("on", "Dark");

    companion object {
        fun fromKey(key: String): NightModeOption = entries.find { it.key == key } ?: SYSTEM
    }
}

@Composable
fun AceInjectorTheme(
    nightMode: NightModeOption = NightModeOption.SYSTEM,
    amoled: Boolean = false,
    accentOption: AccentOption = AccentOption.DEFAULT,
    fontOption: AppFontOption = AppFontOption.DEFAULT,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (nightMode) {
        NightModeOption.SYSTEM -> systemDark
        NightModeOption.LIGHT -> false
        NightModeOption.DARK -> true
    }

    val primary = accentOption.color
    val onPrimary = if (accentOption == AccentOption.GOLD || accentOption == AccentOption.GREEN || accentOption == AccentOption.CYAN) {
        AceOnGold
    } else {
        Color.White
    }

    val colorScheme = if (useDark) {
        val bg = if (amoled) AceBgAmoled else AceBgDark
        val surface = if (amoled) AceSurfaceAmoled else AceSurfaceDark
        val surfaceSoft = if (amoled) AceSurfaceSoftAmoled else AceSurfaceSoftDark
        val outline = if (amoled) AceOutlineAmoled else AceOutlineDark
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = accentOption.deep.copy(alpha = 0.28f),
            onPrimaryContainer = primary,
            secondary = AceGold,
            onSecondary = AceOnGold,
            background = bg,
            onBackground = AceTextPrimaryDark,
            surface = surface,
            onSurface = AceTextPrimaryDark,
            surfaceVariant = surfaceSoft,
            onSurfaceVariant = AceTextSecondaryDark,
            surfaceContainerLowest = bg,
            surfaceContainerLow = surface,
            surfaceContainer = surface,
            surfaceContainerHigh = surfaceSoft,
            surfaceContainerHighest = outline,
            outline = outline,
            outlineVariant = outline.copy(alpha = 0.65f),
            error = AceRed,
            onError = Color.Black
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primary.copy(alpha = 0.14f),
            onPrimaryContainer = accentOption.deep,
            secondary = AceGold,
            onSecondary = AceOnGold,
            background = AceBgLight,
            onBackground = AceTextPrimaryLight,
            surface = AceSurfaceLight,
            onSurface = AceTextPrimaryLight,
            surfaceVariant = AceSurfaceSoftLight,
            onSurfaceVariant = AceTextSecondaryLight,
            surfaceContainerLowest = AceSurfaceLight,
            surfaceContainerLow = AceSurfaceLight,
            surfaceContainer = AceSurfaceSoftLight,
            surfaceContainerHigh = AceSurfaceSoftLight,
            surfaceContainerHighest = AceOutlineLight,
            outline = AceOutlineLight,
            outlineVariant = AceOutlineLight,
            error = AceRedDark,
            onError = Color.White
        )
    }

    val extended = AceExtendedColors(
        gold = AceGold,
        onGold = AceOnGold,
        success = if (useDark) AceGreen else AceGreenDark,
        warning = if (useDark) AceOrange else Color(0xFFB45309),
        danger = if (useDark) AceRed else AceRedDark,
        isDark = useDark,
        accent = accentOption.color,
        accentDeep = accentOption.deep
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !useDark
            insetsController.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalAceColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = aceTypography(fontOption),
            shapes = AceShapes,
            content = content
        )
    }
}
