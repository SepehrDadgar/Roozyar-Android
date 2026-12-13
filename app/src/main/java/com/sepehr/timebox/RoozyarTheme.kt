package com.sepehr.timebox

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Roozyar design language
 * -----------------------
 *  - Indigo (primary)   = things you act on: buttons, focus timer, selection.
 *  - Teal  (tertiary)   = progress and "done": goal bars, heatmap, completed tasks, breaks.
 *  - Slate (secondary)  = quiet controls: chips, tonal buttons, navigation indicator.
 *  - Subject / category colors (data) come from the same indigo-teal-amber family, so
 *    calendar blocks and chart bars belong to the app instead of fighting it.
 *
 *  Layers: page (background) -> card (surface + hairline border) -> inset row (surfaceContainerLow).
 *  Screens never hardcode colors, radii or paddings; they use RoozyarUi.kt components and [Space].
 */

/** Opt-in "Material You" colors. Off by default so the app looks the same on every phone. */
object RoozyarAppearance {
    var useSystemColors by mutableStateOf(false)
}

object Space {
    val screen = 20.dp   // horizontal page margin
    val section = 18.dp  // gap between cards / sections
    val card = 16.dp     // padding inside a card
    val gap = 12.dp      // gap between items inside a card
    val tight = 8.dp
}

private val RoozyarLightColors = lightColorScheme(
    primary = Color(0xFF3F5FC4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E7FB),
    onPrimaryContainer = Color(0xFF0E1D52),
    secondary = Color(0xFF5B6489),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E5F5),
    onSecondaryContainer = Color(0xFF181E3A),
    tertiary = Color(0xFF0B7D6E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD2EEE9),
    onTertiaryContainer = Color(0xFF00302A),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF4F5FA),
    onBackground = Color(0xFF191B24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF191B24),
    surfaceVariant = Color(0xFFE6E9F2),
    onSurfaceVariant = Color(0xFF4B5165),
    outline = Color(0xFF7C8298),
    outlineVariant = Color(0xFFD8DCE8),
    inverseSurface = Color(0xFF2E3039),
    inverseOnSurface = Color(0xFFF1F2FA),
    inversePrimary = Color(0xFFAFC2FF),
    surfaceDim = Color(0xFFDCDEE8),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F3F9),
    surfaceContainer = Color(0xFFECEFF6),
    surfaceContainerHigh = Color(0xFFE7EAF2),
    surfaceContainerHighest = Color(0xFFE2E5EE)
)

private val RoozyarDarkColors = darkColorScheme(
    primary = Color(0xFFAFC2FF),
    onPrimary = Color(0xFF14296B),
    primaryContainer = Color(0xFF2A3F85),
    onPrimaryContainer = Color(0xFFDDE4FF),
    secondary = Color(0xFFB7BEDD),
    onSecondary = Color(0xFF21283F),
    secondaryContainer = Color(0xFF363E5C),
    onSecondaryContainer = Color(0xFFDCE1FA),
    tertiary = Color(0xFF7ED6C7),
    onTertiary = Color(0xFF00382F),
    tertiaryContainer = Color(0xFF0B5A4F),
    onTertiaryContainer = Color(0xFFC9F1EA),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF0E1016),
    onBackground = Color(0xFFE3E4EE),
    surface = Color(0xFF161921),
    onSurface = Color(0xFFE3E4EE),
    surfaceVariant = Color(0xFF2A2F3B),
    onSurfaceVariant = Color(0xFFB8BDCF),
    outline = Color(0xFF8289A0),
    outlineVariant = Color(0xFF2C3140),
    inverseSurface = Color(0xFFE3E4EE),
    inverseOnSurface = Color(0xFF2E3039),
    inversePrimary = Color(0xFF3F5FC4),
    surfaceDim = Color(0xFF0E1016),
    surfaceBright = Color(0xFF2F3340),
    surfaceContainerLowest = Color(0xFF0A0C11),
    surfaceContainerLow = Color(0xFF1B1F28),
    surfaceContainer = Color(0xFF1F2330),
    surfaceContainerHigh = Color(0xFF292D3A),
    surfaceContainerHighest = Color(0xFF343846)
)

private val baseTypography = Typography()

private val RoozyarTypography = baseTypography.copy(
    headlineMedium = baseTypography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
    headlineSmall = baseTypography.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = baseTypography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = baseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = baseTypography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = baseTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
)

private val RoozyarShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),   // text fields
    small = RoundedCornerShape(12.dp),        // chips
    medium = RoundedCornerShape(16.dp),       // inset rows, list items
    large = RoundedCornerShape(22.dp),        // cards
    extraLarge = RoundedCornerShape(28.dp)    // dialogs
)

@Composable
fun RoozyarTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        RoozyarAppearance.useSystemColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> RoozyarDarkColors
        else -> RoozyarLightColors
    }
    val typography = if (context.resources.configuration.locales[0].language == "fa") RoozyarTypography.withoutTracking() else RoozyarTypography
    MaterialTheme(colorScheme = colors, typography = typography, shapes = RoozyarShapes, content = content)
}

/** Arabic-script letters join each other, and any letter spacing breaks the joins, so Persian text uses none. */
private fun Typography.withoutTracking() = copy(
    displayLarge = displayLarge.copy(letterSpacing = 0.sp),
    displayMedium = displayMedium.copy(letterSpacing = 0.sp),
    displaySmall = displaySmall.copy(letterSpacing = 0.sp),
    headlineLarge = headlineLarge.copy(letterSpacing = 0.sp),
    headlineMedium = headlineMedium.copy(letterSpacing = 0.sp),
    headlineSmall = headlineSmall.copy(letterSpacing = 0.sp),
    titleLarge = titleLarge.copy(letterSpacing = 0.sp),
    titleMedium = titleMedium.copy(letterSpacing = 0.sp),
    titleSmall = titleSmall.copy(letterSpacing = 0.sp),
    bodyLarge = bodyLarge.copy(letterSpacing = 0.sp),
    bodyMedium = bodyMedium.copy(letterSpacing = 0.sp),
    bodySmall = bodySmall.copy(letterSpacing = 0.sp),
    labelLarge = labelLarge.copy(letterSpacing = 0.sp),
    labelMedium = labelMedium.copy(letterSpacing = 0.sp),
    labelSmall = labelSmall.copy(letterSpacing = 0.sp)
)
