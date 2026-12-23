package vpn.aceinjector.pro.by.toxicdeemodder.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import vpn.aceinjector.pro.by.toxicdeemodder.R

enum class AppFontOption(val key: String, val label: String) {
    DEFAULT("", "Default (System)"),
    POPPINS("poppins", "Poppins"),
    MONTSERRAT("montserrat", "Montserrat"),
    UBUNTU("ubuntu", "Ubuntu"),
    MERRIWEATHER("merriweather", "Merriweather"),
    QUICKSAND("quicksand", "Quicksand"),
    COMIC_NEUE("comicneue", "Comic Neue");

    fun toFontFamily(): FontFamily = when (this) {
        DEFAULT -> FontFamily.SansSerif
        POPPINS -> FontFamily(Font(R.font.poppins, FontWeight.Normal))
        MONTSERRAT -> FontFamily(Font(R.font.montserrat, FontWeight.Normal))
        UBUNTU -> FontFamily(Font(R.font.ubuntu, FontWeight.Normal))
        MERRIWEATHER -> FontFamily(Font(R.font.merriweather, FontWeight.Normal))
        QUICKSAND -> FontFamily(Font(R.font.quicksand, FontWeight.Normal))
        COMIC_NEUE -> FontFamily(Font(R.font.comicneue, FontWeight.Normal))
    }

    companion object {
        fun fromKey(key: String): AppFontOption = entries.find { it.key == key } ?: DEFAULT
    }
}

fun aceTypography(fontOption: AppFontOption): Typography {
    val family = fontOption.toFontFamily()
    return Typography(
        displaySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.5).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 30.sp
        ),
        headlineSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            lineHeight = 26.sp
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            lineHeight = 24.sp
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 21.sp
        ),
        titleSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 19.sp
        ),
        bodySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.4.sp
        ),
        labelSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            letterSpacing = 0.5.sp
        )
    )
}
