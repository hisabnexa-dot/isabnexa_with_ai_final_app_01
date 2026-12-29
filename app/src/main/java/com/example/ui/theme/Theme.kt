package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val HisabNexaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun HisabNexaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accentPreset: AccentPreset = AccentPreset.DEEP_BLUE,
    homeCardShape: HomeCardShape = HomeCardShape.FLOWER,
    defaultInvoiceThermal: Boolean = false,
    defaultInvoiceFormat: InvoicePaperFormat = if (defaultInvoiceThermal) InvoicePaperFormat.RECEIPT_80MM else InvoicePaperFormat.A4,
    isBangla: Boolean = false,
    content: @Composable () -> Unit
) {
    ActiveThemeState.apply(accentPreset)
    ActiveThemeState.applyHomeCardShape(homeCardShape)
    ActiveThemeState.applyDefaultInvoiceFormat(defaultInvoiceFormat)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = accentPreset.sky,
            onPrimary = accentPreset.deep,
            primaryContainer = accentPreset.primary,
            onPrimaryContainer = Color.White,
            secondary = accentPreset.cyan,
            onSecondary = accentPreset.deep,
            secondaryContainer = accentPreset.darkElevated,
            onSecondaryContainer = accentPreset.sky,
            tertiary = accentPreset.purple,
            onTertiary = Color.White,
            background = accentPreset.darkBg,
            onBackground = DarkTextPrimary,
            surface = accentPreset.darkSurface,
            onSurface = DarkTextPrimary,
            surfaceVariant = accentPreset.darkElevated,
            onSurfaceVariant = accentPreset.darkTextSecondary,
            outline = accentPreset.darkBorder,
            outlineVariant = accentPreset.darkBorder.copy(alpha = 0.6f),
            error = ErrorRed,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = accentPreset.primary,
            onPrimary = Color.White,
            primaryContainer = accentPreset.containerLight,
            onPrimaryContainer = accentPreset.deep,
            secondary = accentPreset.secondary,
            onSecondary = Color.White,
            secondaryContainer = accentPreset.secondaryContainerLight,
            onSecondaryContainer = PrimaryTextNavy,
            tertiary = accentPreset.purple,
            onTertiary = Color.White,
            background = accentPreset.bgLight,
            onBackground = PrimaryTextNavy,
            surface = CardWhite,
            onSurface = PrimaryTextNavy,
            surfaceVariant = accentPreset.surfaceVariantLight,
            onSurfaceVariant = SecondaryTextSlate,
            outline = accentPreset.borderLight,
            outlineVariant = accentPreset.borderLight.copy(alpha = 0.7f),
            error = ErrorRed,
            onError = Color.White
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = hisabNexaTypography(isBangla = isBangla),
        shapes = HisabNexaShapes,
        content = content
    )
}
