package io.github.t0saki.droidexit.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Emerald & Slate Palette
private val Emerald40 = Color(0xFF059669)
private val Emerald80 = Color(0xFF34D399)
private val Emerald90 = Color(0xFFD1FAE5)
private val Emerald20 = Color(0xFF064E3B)
private val Emerald10 = Color(0xFF022C22)

private val Teal40 = Color(0xFF0D9488)
private val Teal80 = Color(0xFF5EEAD4)
private val Teal90 = Color(0xFFCCFBF1)
private val Teal20 = Color(0xFF134E4A)

private val SlateBlue40 = Color(0xFF3B82F6)
private val SlateBlue80 = Color(0xFF93C5FD)
private val SlateBlue90 = Color(0xFFDBEAFE)
private val SlateBlue20 = Color(0xFF1E3A8A)

private val SlateDarkBg = Color(0xFF0B1120)
private val SlateDarkSurface = Color(0xFF0F172A)
private val SlateDarkSurfaceContainer = Color(0xFF1E293B)
private val SlateDarkOutline = Color(0xFF475569)

private val SlateLightBg = Color(0xFFF8FAFC)
private val SlateLightSurface = Color(0xFFFFFFFF)
private val SlateLightSurfaceContainer = Color(0xFFF1F5F9)
private val SlateLightOutline = Color(0xFF94A3B8)

private val DarkColorScheme = darkColorScheme(
    primary = Emerald80,
    onPrimary = Emerald10,
    primaryContainer = Emerald20,
    onPrimaryContainer = Emerald90,
    secondary = Teal80,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Teal20,
    onSecondaryContainer = Teal90,
    tertiary = SlateBlue80,
    onTertiary = Color(0xFF172554),
    tertiaryContainer = SlateBlue20,
    onTertiaryContainer = SlateBlue90,
    background = SlateDarkBg,
    onBackground = Color(0xFFE2E8F0),
    surface = SlateDarkSurface,
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = SlateDarkSurfaceContainer,
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = SlateDarkOutline,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

private val LightColorScheme = lightColorScheme(
    primary = Emerald40,
    onPrimary = Color.White,
    primaryContainer = Emerald90,
    onPrimaryContainer = Emerald10,
    secondary = Teal40,
    onSecondary = Color.White,
    secondaryContainer = Teal90,
    onSecondaryContainer = Color(0xFF042F2E),
    tertiary = SlateBlue40,
    onTertiary = Color.White,
    tertiaryContainer = SlateBlue90,
    onTertiaryContainer = Color(0xFF172554),
    background = SlateLightBg,
    onBackground = Color(0xFF0F172A),
    surface = SlateLightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = SlateLightSurfaceContainer,
    onSurfaceVariant = Color(0xFF475569),
    outline = SlateLightOutline,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DroidExitTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun DroidExitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DroidExitTypography,
        content = content
    )
}
