package vpn.aceinjector.pro.by.toxicdeemodder.ui.theme

import androidx.compose.ui.graphics.Color

// ACE Injector brand palette (ported faithfully from source colors.xml / AceTheme.java)
val AceBgLight = Color(0xFFEAEAEA)
val AceSurfaceLight = Color(0xFFFFFFFF)
val AceSurfaceSoftLight = Color(0xFFF0F1F4)
val AceOutlineLight = Color(0xFFE2E5EA)
val AceTextPrimaryLight = Color(0xFF333333)
val AceTextSecondaryLight = Color(0xFF5B6472)

val AceBgDark = Color(0xFF12181B)
val AceSurfaceDark = Color(0xFF1B2327)
val AceSurfaceSoftDark = Color(0xFF232C31)
val AceOutlineDark = Color(0xFF2A3439)
val AceTextPrimaryDark = Color(0xFFECF1F3)
val AceTextSecondaryDark = Color(0xFF9AA7AD)

val AceBgAmoled = Color(0xFF000000)
val AceSurfaceAmoled = Color(0xFF141414)
val AceSurfaceSoftAmoled = Color(0xFF1E1E1E)
val AceOutlineAmoled = Color(0xFF2A2A2A)

// Brand accents & semantic statuses
val AceAccentDefault = Color(0xFF694CFF)
val AceAccentDeep = Color(0xFF4F36C9)
val AceGold = Color(0xFFF5B93A)
val AceGoldBright = Color(0xFFFFCD50)
val AceOnGold = Color(0xFF3A2B00)
val AceGreen = Color(0xFF3DDC84)
val AceGreenDark = Color(0xFF1EA45B)
val AceRed = Color(0xFFFF6B6B)
val AceRedDark = Color(0xFFC43C3C)
val AceOrange = Color(0xFFFFB74D)
val AceBlue = Color(0xFF5B8DEF)
val AceBlueDark = Color(0xFF2F5FB3)
val AcePurple = Color(0xFFB18CFF)
val AcePurpleDark = Color(0xFF7C5CE0)
val AceCyan = Color(0xFF4DD0E1)
val AceCyanDark = Color(0xFF2496A8)

val AceHeroStart = Color(0xFF694CFF)
val AceHeroCenter = Color(0xFF7A4FE0)
val AceHeroEnd = Color(0xFF3C2B9E)
val AceHeroSub = Color(0xFFE5E1F5)

val AceChartDown = Color(0xFF5B8DEF)
val AceChartUp = Color(0xFF3DDC84)
val AceChartBaseline = Color(0x66F5B93A)

val AceAvatarPalette = listOf(
    Color(0xFF6C5CE7),
    Color(0xFF00B894),
    Color(0xFF0984E3),
    Color(0xFFE17055),
    Color(0xFFFD79A8),
    Color(0xFF636E72),
    Color(0xFFB18CFF),
    Color(0xFF5B8DEF),
)

val AceTypeUpdate = Color(0xFF5B8DEF)
val AceTypeAccount = Color(0xFF3DDC84)
val AceTypePromo = Color(0xFFF5B93A)
val AceTypeAlert = Color(0xFFFF6B6B)
val AceTypeServer = Color(0xFFB18CFF)

enum class AccentOption(val index: Int, val label: String, val color: Color, val deep: Color) {
    DEFAULT(0, "Default", AceAccentDefault, AceAccentDeep),
    GOLD(1, "Gold", AceGold, Color(0xFFB88310)),
    BLUE(2, "Blue", AceBlue, AceBlueDark),
    GREEN(3, "Green", AceGreen, AceGreenDark),
    RED(4, "Red", AceRed, AceRedDark),
    PURPLE(5, "Purple", AcePurple, AcePurpleDark),
    CYAN(6, "Cyan", AceCyan, AceCyanDark);

    companion object {
        fun fromIndex(index: Int): AccentOption = entries.find { it.index == index } ?: DEFAULT
    }
}
