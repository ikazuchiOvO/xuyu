package com.xuyu.chat.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.xuyu.chat.model.AppSettings

data class AccentPalette(
    val key: String,
    val label: String,
    val lightPrimary: Color,
    val lightOnPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val lightSecondary: Color,
    val lightSecondaryContainer: Color,
    val lightTertiary: Color,
    val lightTertiaryContainer: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
    val darkSecondary: Color,
    val darkSecondaryContainer: Color,
    val darkTertiary: Color,
    val darkTertiaryContainer: Color
)

object AccentPalettes {
    val all = listOf(
        AccentPalette(
            key = "violet", label = "暮紫",
            lightPrimary = Color(0xFF5B4BE8), lightOnPrimary = Color.White,
            lightPrimaryContainer = Color(0xFFE6E1FF), lightOnPrimaryContainer = Color(0xFF20156B),
            lightSecondary = Color(0xFF625B7A), lightSecondaryContainer = Color(0xFFE8E0F8),
            lightTertiary = Color(0xFFB85C3E), lightTertiaryContainer = Color(0xFFFFDBD0),
            darkPrimary = Color(0xFFC4BFFF), darkOnPrimary = Color(0xFF2A1998),
            darkPrimaryContainer = Color(0xFF4536C9), darkOnPrimaryContainer = Color(0xFFE6E0FF),
            darkSecondary = Color(0xFFCCC2E0), darkSecondaryContainer = Color(0xFF4A435E),
            darkTertiary = Color(0xFFFFB59E), darkTertiaryContainer = Color(0xFF7E2E12)
        ),
        AccentPalette(
            key = "ocean", label = "海盐",
            lightPrimary = Color(0xFF1466B3), lightOnPrimary = Color.White,
            lightPrimaryContainer = Color(0xFFD5E3FF), lightOnPrimaryContainer = Color(0xFF001C39),
            lightSecondary = Color(0xFF565E71), lightSecondaryContainer = Color(0xFFDAE2F9),
            lightTertiary = Color(0xFF006B5F), lightTertiaryContainer = Color(0xFF9FF2E0),
            darkPrimary = Color(0xFFA6C8FF), darkOnPrimary = Color(0xFF00315C),
            darkPrimaryContainer = Color(0xFF0E4A86), darkOnPrimaryContainer = Color(0xFFD5E3FF),
            darkSecondary = Color(0xFFBEC6DC), darkSecondaryContainer = Color(0xFF3E4759),
            darkTertiary = Color(0xFF84D5C5), darkTertiaryContainer = Color(0xFF005047)
        ),
        AccentPalette(
            key = "forest", label = "松针",
            lightPrimary = Color(0xFF2C6E52), lightOnPrimary = Color.White,
            lightPrimaryContainer = Color(0xFFB4F1D1), lightOnPrimaryContainer = Color(0xFF002116),
            lightSecondary = Color(0xFF4F6357), lightSecondaryContainer = Color(0xFFD1E8D9),
            lightTertiary = Color(0xFF775900), lightTertiaryContainer = Color(0xFFFFE08A),
            darkPrimary = Color(0xFF98D5B5), darkOnPrimary = Color(0xFF003826),
            darkPrimaryContainer = Color(0xFF10513A), darkOnPrimaryContainer = Color(0xFFB4F1D1),
            darkSecondary = Color(0xFFB6CCBE), darkSecondaryContainer = Color(0xFF374B40),
            darkTertiary = Color(0xFFF0C348), darkTertiaryContainer = Color(0xFF5A4300)
        ),
        AccentPalette(
            key = "sunset", label = "落日",
            lightPrimary = Color(0xFFB54B25), lightOnPrimary = Color.White,
            lightPrimaryContainer = Color(0xFFFFDBCF), lightOnPrimaryContainer = Color(0xFF3B0A00),
            lightSecondary = Color(0xFF77574C), lightSecondaryContainer = Color(0xFFFFDBD0),
            lightTertiary = Color(0xFF5F5E7D), lightTertiaryContainer = Color(0xFFE5E0FF),
            darkPrimary = Color(0xFFFFB59C), darkOnPrimary = Color(0xFF5F1600),
            darkPrimaryContainer = Color(0xFF8C3310), darkOnPrimaryContainer = Color(0xFFFFDBCF),
            darkSecondary = Color(0xFFE7BDB0), darkSecondaryContainer = Color(0xFF5D4036),
            darkTertiary = Color(0xFFC8C4EB), darkTertiaryContainer = Color(0xFF474664)
        )
    )

    fun byKey(key: String): AccentPalette = all.firstOrNull { it.key == key } ?: all.first()
}

private val BaseLight = lightColorScheme(
    primary = Color(0xFF5B4BE8), onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E1FF), onPrimaryContainer = Color(0xFF20156B),
    secondary = Color(0xFF625B7A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E0F8), onSecondaryContainer = Color(0xFF1E1832),
    tertiary = Color(0xFFB85C3E), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDBD0), onTertiaryContainer = Color(0xFF3B0A00),
    background = Color(0xFFF9F8FC), onBackground = Color(0xFF1B1A21),
    surface = Color(0xFFF9F8FC), onSurface = Color(0xFF1B1A21),
    surfaceVariant = Color(0xFFE9E6F0), onSurfaceVariant = Color(0xFF666273),
    outline = Color(0xFF878394), outlineVariant = Color(0xFFD9D5E3),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF5F3FA),
    surfaceContainer = Color(0xFFF0EDF6), surfaceContainerHigh = Color(0xFFEAE7F2),
    surfaceContainerHighest = Color(0xFFE4E0ED),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF302F38), inverseOnSurface = Color(0xFFF3EFF8),
    inversePrimary = Color(0xFFC4BFFF), scrim = Color(0xFF000000)
)

private val BaseDark = darkColorScheme(
    primary = Color(0xFFC4BFFF), onPrimary = Color(0xFF2A1998),
    primaryContainer = Color(0xFF4536C9), onPrimaryContainer = Color(0xFFE6E0FF),
    secondary = Color(0xFFCCC2E0), onSecondary = Color(0xFF332D43),
    secondaryContainer = Color(0xFF4A435E), onSecondaryContainer = Color(0xFFE8DFF8),
    tertiary = Color(0xFFFFB59E), onTertiary = Color(0xFF5E1700),
    tertiaryContainer = Color(0xFF7E2E12), onTertiaryContainer = Color(0xFFFFDBD0),
    background = Color(0xFF121117), onBackground = Color(0xFFE5E1EA),
    surface = Color(0xFF121117), onSurface = Color(0xFFE5E1EA),
    surfaceVariant = Color(0xFF474457), onSurfaceVariant = Color(0xFFC8C3D6),
    outline = Color(0xFF928EA3), outlineVariant = Color(0xFF474457),
    surfaceContainerLowest = Color(0xFF0D0C12), surfaceContainerLow = Color(0xFF1A1920),
    surfaceContainer = Color(0xFF1E1D25), surfaceContainerHigh = Color(0xFF282630),
    surfaceContainerHighest = Color(0xFF33313C),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE5E1EA), inverseOnSurface = Color(0xFF302F38),
    inversePrimary = Color(0xFF5B4BE8), scrim = Color(0xFF000000)
)

fun lightSchemeFor(p: AccentPalette): ColorScheme = BaseLight.copy(
    primary = p.lightPrimary, onPrimary = p.lightOnPrimary,
    primaryContainer = p.lightPrimaryContainer, onPrimaryContainer = p.lightOnPrimaryContainer,
    secondary = p.lightSecondary, secondaryContainer = p.lightSecondaryContainer,
    tertiary = p.lightTertiary, tertiaryContainer = p.lightTertiaryContainer
)

fun darkSchemeFor(p: AccentPalette): ColorScheme = BaseDark.copy(
    primary = p.darkPrimary, onPrimary = p.darkOnPrimary,
    primaryContainer = p.darkPrimaryContainer, onPrimaryContainer = p.darkOnPrimaryContainer,
    secondary = p.darkSecondary, secondaryContainer = p.darkSecondaryContainer,
    tertiary = p.darkTertiary, tertiaryContainer = p.darkTertiaryContainer
)

private val AppFont = FontFamily.SansSerif

val XuyuTypography = Typography(
    displaySmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 29.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 27.sp),
    titleMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 26.sp, letterSpacing = 0.1.sp),
    bodyMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    bodySmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.15.sp),
    labelLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.3.sp)
)

val XuyuShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun XuyuTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> {
            val palette = AccentPalettes.byKey(settings.accent)
            if (dark) darkSchemeFor(palette) else lightSchemeFor(palette)
        }
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = XuyuTypography,
        shapes = XuyuShapes,
        content = content
    )
}