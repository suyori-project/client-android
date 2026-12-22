package io.suyori.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Suyori typography scale mapped from `design/tokens.json`.
 * Uses system sans-serif with automatic CJK fallback on Android 8+.
 * Monospace is strictly reserved for raw release filenames, device login codes, and Stats for Nerds.
 */
object SuyoriFontFamilies {
    val Sans: FontFamily = FontFamily.SansSerif
    val Mono: FontFamily = FontFamily.Monospace
}

private const val TABULAR_NUMERALS = "tnum"

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = TABULAR_NUMERALS)

val SuyoriTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 41.4.sp,
        letterSpacing = (-0.9).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.5.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.36).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 23.4.sp,
        letterSpacing = (-0.18).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.8.sp,
        letterSpacing = 0.12.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.12.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = SuyoriFontFamilies.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.12.sp,
    ),
)

val SuyoriMonoTextStyle = TextStyle(
    fontFamily = SuyoriFontFamilies.Mono,
    fontWeight = FontWeight.Normal,
    fontSize = 11.sp,
    lineHeight = 15.sp,
    fontFeatureSettings = TABULAR_NUMERALS,
    color = SuyoriPalette.TextTertiary,
)
