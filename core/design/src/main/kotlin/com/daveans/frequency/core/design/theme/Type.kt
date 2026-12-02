package com.daveans.frequency.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.daveans.frequency.core.design.R

@OptIn(ExperimentalTextApi::class)
private fun interTight(weight: FontWeight) = Font(
    resId = R.font.inter_tight,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Inter Tight, bundled with the app (SIL Open Font License). One variable font file. */
val InterTight = FontFamily(
    interTight(FontWeight.Normal),
    interTight(FontWeight.Medium),
    interTight(FontWeight.SemiBold),
    interTight(FontWeight.Bold),
    interTight(FontWeight.ExtraBold),
)

/** Text styles. Titles are ExtraBold; body is Regular and SemiBold. */
@Immutable
data class FrequencyTypography(
    /** Big page titles: "For you", "Search", "Library". */
    val display: TextStyle,
    /** Album, artist and playlist titles, and sheet titles. */
    val title: TextStyle,
    /** Section headings: "Jump back in", "Recent searches". */
    val section: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val wordmark: TextStyle,
)

val DefaultTypography = FrequencyTypography(
    display = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.02).em),
    title = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.01).em),
    section = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, lineHeight = 24.sp),
    body = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodyStrong = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp),
    label = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp),
    caption = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    wordmark = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.02).em),
)

val LocalFrequencyTypography = staticCompositionLocalOf { DefaultTypography }
