package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

// Bundled full Source Sans 3 (Regular, SemiBold, Bold) for crisp English typography
val SourceSans3Family = FontFamily(
    Font(R.font.source_sans_3, FontWeight.Normal),
    Font(R.font.source_sans_3, FontWeight.Medium),
    Font(R.font.source_sans_3_semibold, FontWeight.SemiBold),
    Font(R.font.source_sans_3_bold, FontWeight.Bold),
    Font(R.font.source_sans_3_bold, FontWeight.ExtraBold)
)

// Bundled full Bengali+Latin Mina (Regular, Bold) matching the bold, geometric, squared-stem "জাতীয় বাংলা" style
val MinaFamily = FontFamily(
    Font(R.font.mina, FontWeight.Normal),
    Font(R.font.mina, FontWeight.Medium),
    Font(R.font.mina_bold, FontWeight.SemiBold),
    Font(R.font.mina_bold, FontWeight.Bold),
    Font(R.font.mina_bold, FontWeight.ExtraBold)
)

// Keep AnekBanglaFamily available for any legacy references
val AnekBanglaFamily = MinaFamily

// Legacy aliases routed to Source Sans 3 so English text across the app shares one cohesive style
val OutfitFamily = SourceSans3Family

val NotoSansBengaliFamily = FontFamily(
    Font(R.font.noto_sans_bengali, FontWeight.Normal)
)

val PlusJakartaSansFamily = SourceSans3Family

val HindSiliguriFamily = FontFamily(
    Font(R.font.hind_siliguri, FontWeight.Normal),
    Font(R.font.hind_siliguri, FontWeight.Medium),
    Font(R.font.hind_siliguri_semibold, FontWeight.SemiBold),
    Font(R.font.hind_siliguri_bold, FontWeight.Bold)
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal)
)

fun hisabNexaTypography(isBangla: Boolean = false): Typography {
    val displayFont = if (isBangla) FontFamily.Default else SourceSans3Family
    val bodyFont = if (isBangla) FontFamily.Default else SourceSans3Family

    return Typography(
        displaySmall = TextStyle(
            fontFamily = displayFont,
            fontWeight = FontWeight.Bold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 28.sp else 30.sp,
            lineHeight = if (isBangla) 35.sp else 36.sp,
            letterSpacing = (-0.2).sp,
            fontFeatureSettings = "tnum"
        ),
        headlineMedium = TextStyle(
            fontFamily = displayFont,
            fontWeight = FontWeight.Bold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 22.sp else 23.sp,
            lineHeight = if (isBangla) 29.sp else 29.sp,
            letterSpacing = (-0.1).sp,
            fontFeatureSettings = "tnum"
        ),
        headlineSmall = TextStyle(
            fontFamily = displayFont,
            fontWeight = FontWeight.Bold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 19.sp else 20.sp,
            lineHeight = if (isBangla) 26.sp else 26.sp,
            letterSpacing = 0.sp,
            fontFeatureSettings = "tnum"
        ),
        titleLarge = TextStyle(
            fontFamily = displayFont,
            fontWeight = FontWeight.Bold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 17.5.sp else 18.sp,
            lineHeight = if (isBangla) 24.sp else 24.sp,
            letterSpacing = 0.sp
        ),
        titleMedium = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Bold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 15.5.sp else 16.sp,
            lineHeight = if (isBangla) 22.sp else 22.sp,
            letterSpacing = 0.05.sp
        ),
        titleSmall = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 14.sp else 14.5.sp,
            lineHeight = if (isBangla) 20.sp else 20.sp,
            letterSpacing = 0.05.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 14.5.sp else 15.sp,
            lineHeight = if (isBangla) 21.sp else 22.sp,
            letterSpacing = 0.05.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 13.5.sp else 14.sp,
            lineHeight = if (isBangla) 19.sp else 20.sp,
            letterSpacing = 0.08.sp
        ),
        bodySmall = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 12.sp else 12.5.sp,
            lineHeight = if (isBangla) 17.sp else 18.sp,
            letterSpacing = 0.08.sp
        ),
        labelLarge = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 13.sp else 13.5.sp,
            lineHeight = if (isBangla) 18.sp else 19.sp,
            letterSpacing = 0.05.sp
        ),
        labelMedium = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 11.5.sp else 12.sp,
            lineHeight = if (isBangla) 16.sp else 16.sp,
            letterSpacing = 0.08.sp
        ),
        labelSmall = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSynthesis = FontSynthesis.All,
            fontSize = if (isBangla) 11.sp else 11.5.sp,
            lineHeight = if (isBangla) 15.sp else 15.sp,
            letterSpacing = 0.08.sp
        )
    )
}
