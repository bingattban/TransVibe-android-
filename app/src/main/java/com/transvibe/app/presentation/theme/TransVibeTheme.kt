package com.transvibe.app.presentation.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.transvibe.app.R

/**
 * Central design tokens for TransVibe aligned with the official brand emblem:
 * Deep Midnight Navy, Electric Cyan glow, and Warm Amber/Gold accents.
 */
object TransVibeColors {
    // Light Theme — crisp ink on cool slate canvas with pure-white elevated cards
    val LightPrimary = Color(0xFF0284C7)
    val LightPrimaryContainer = Color(0xFFDCEFFD)
    val LightOnPrimaryContainer = Color(0xFF082F49)
    val LightSecondary = Color(0xFF2563EB)
    val LightSecondaryContainer = Color(0xFFDBEAFE)
    val LightTertiary = Color(0xFFB45309)
    val LightTertiaryContainer = Color(0xFFFEF3C7)
    val LightSurface = Color(0xFFEEF3F9)
    val LightSurfaceContainer = Color(0xFFE5ECF5)
    val LightSurfaceContainerLow = Color(0xFFFFFFFF)
    val LightSurfaceContainerHigh = Color(0xFFD8E3F0)
    val LightSurfaceContainerHighest = Color(0xFFC6D5E6)
    val LightOnSurface = Color(0xFF0B1324)
    val LightOnSurfaceVariant = Color(0xFF3B4A62)
    val LightOutline = Color(0xFF5A6B84)
    val LightOutlineVariant = Color(0xFFCBD5E1)

    // Dark Theme — clear surface elevation ladder & crisp, non-faded typography
    val DarkPrimary = Color(0xFF38BDF8)
    val DarkPrimaryContainer = Color(0xFF0C4A6E)
    val DarkOnPrimaryContainer = Color(0xFFE0F2FE)
    val DarkSecondary = Color(0xFF60A5FA)
    val DarkSecondaryContainer = Color(0xFF1E3A8A)
    val DarkTertiary = Color(0xFFFBBF24)
    val DarkTertiaryContainer = Color(0xFF78350F)
    val DarkSurface = Color(0xFF070B14)
    val DarkSurfaceContainer = Color(0xFF172236)
    val DarkSurfaceContainerLow = Color(0xFF111A2B)
    val DarkSurfaceContainerHigh = Color(0xFF1F2D45)
    val DarkSurfaceContainerHighest = Color(0xFF2B3C57)
    val DarkOnSurface = Color(0xFFF8FAFC)
    val DarkOnSurfaceVariant = Color(0xFFB8C5D9)
    val DarkOutline = Color(0xFF7B8FA8)
    val DarkOutlineVariant = Color(0xFF2B3A52)

    // Status Colors (WCAG AA compliant in both light and dark modes)
    val Success = Color(0xFF15803D)
    val SuccessContainer = Color(0xFFDCFCE7)
    val SuccessDark = Color(0xFF34D399)
    val SuccessContainerDark = Color(0xFF064E3B)
    val Warning = Color(0xFFB45309)
    val WarningContainer = Color(0xFFFEF3C7)
    val WarningDark = Color(0xFFFBBF24)
    val WarningContainerDark = Color(0xFF78350F)
    val Error = Color(0xFFB91C1C)
    val ErrorContainer = Color(0xFFFEE2E2)
    val ErrorDark = Color(0xFFF87171)
    val ErrorContainerDark = Color(0xFF7F1D1D)
    val Info = Color(0xFF0369A1)
    val InfoContainer = Color(0xFFE0F2FE)
    val InfoDark = Color(0xFF38BDF8)
    val InfoContainerDark = Color(0xFF0C4A6E)
    val Download = Color(0xFF0E7490)
    val DownloadDark = Color(0xFF22D3EE)

    // Compatibility aliases
    val MidnightNavy = DarkSurface
    val DeepSurface = DarkSurfaceContainer
    val CardSurface = DarkSurfaceContainerHigh
    val CardBorder = DarkPrimary.copy(alpha = 0.24f)
    val ElectricCyan = DarkPrimary
    val WarmGold = DarkTertiary
    val EmeraldSuccess = SuccessDark
    val CoralError = ErrorDark
    val TextPrimary = DarkOnSurface
    val TextSecondary = DarkOnSurfaceVariant
    val LightCyan = LightPrimary
}

private val LightColors = lightColorScheme(
    primary = TransVibeColors.LightPrimary,
    onPrimary = Color.White,
    primaryContainer = TransVibeColors.LightPrimaryContainer,
    onPrimaryContainer = TransVibeColors.LightOnPrimaryContainer,
    secondary = TransVibeColors.LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = TransVibeColors.LightSecondaryContainer,
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = TransVibeColors.LightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = TransVibeColors.LightTertiaryContainer,
    onTertiaryContainer = Color(0xFF451A03),
    background = TransVibeColors.LightSurface,
    onBackground = TransVibeColors.LightOnSurface,
    surface = TransVibeColors.LightSurface,
    onSurface = TransVibeColors.LightOnSurface,
    surfaceVariant = TransVibeColors.LightSurfaceContainerHigh,
    onSurfaceVariant = TransVibeColors.LightOnSurfaceVariant,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = TransVibeColors.LightSurfaceContainerLow,
    surfaceContainer = TransVibeColors.LightSurfaceContainer,
    surfaceContainerHigh = TransVibeColors.LightSurfaceContainerHigh,
    surfaceContainerHighest = TransVibeColors.LightSurfaceContainerHighest,
    outline = TransVibeColors.LightOutline,
    outlineVariant = TransVibeColors.LightOutlineVariant,
    error = TransVibeColors.Error,
    onError = Color.White,
    errorContainer = TransVibeColors.ErrorContainer,
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF0F172A),
    inverseOnSurface = Color(0xFFF8FAFC),
    inversePrimary = TransVibeColors.DarkPrimary
)

private val DarkColors = darkColorScheme(
    primary = TransVibeColors.DarkPrimary,
    onPrimary = Color(0xFF062033),
    primaryContainer = TransVibeColors.DarkPrimaryContainer,
    onPrimaryContainer = TransVibeColors.DarkOnPrimaryContainer,
    secondary = TransVibeColors.DarkSecondary,
    onSecondary = Color(0xFF0B1324),
    secondaryContainer = TransVibeColors.DarkSecondaryContainer,
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = TransVibeColors.DarkTertiary,
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = TransVibeColors.DarkTertiaryContainer,
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = TransVibeColors.DarkSurface,
    onBackground = TransVibeColors.DarkOnSurface,
    surface = TransVibeColors.DarkSurface,
    onSurface = TransVibeColors.DarkOnSurface,
    surfaceVariant = TransVibeColors.DarkSurfaceContainerHigh,
    onSurfaceVariant = TransVibeColors.DarkOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF050810),
    surfaceContainerLow = TransVibeColors.DarkSurfaceContainerLow,
    surfaceContainer = TransVibeColors.DarkSurfaceContainer,
    surfaceContainerHigh = TransVibeColors.DarkSurfaceContainerHigh,
    surfaceContainerHighest = TransVibeColors.DarkSurfaceContainerHighest,
    outline = TransVibeColors.DarkOutline,
    outlineVariant = TransVibeColors.DarkOutlineVariant,
    error = TransVibeColors.ErrorDark,
    onError = Color(0xFF690005),
    errorContainer = TransVibeColors.ErrorContainerDark,
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFF1F5F9),
    inverseOnSurface = Color(0xFF0F172A),
    inversePrimary = TransVibeColors.LightPrimary
)

data class StatusColors(
    val ready: Color,
    val readyContainer: Color,
    val processing: Color,
    val processingContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val offline: Color,
    val offlineContainer: Color,
    val download: Color,
    val downloadContainer: Color,
    val info: Color,
    val infoContainer: Color
)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(
        ready = Color.Unspecified,
        readyContainer = Color.Unspecified,
        processing = Color.Unspecified,
        processingContainer = Color.Unspecified,
        warning = Color.Unspecified,
        warningContainer = Color.Unspecified,
        error = Color.Unspecified,
        errorContainer = Color.Unspecified,
        offline = Color.Unspecified,
        offlineContainer = Color.Unspecified,
        download = Color.Unspecified,
        downloadContainer = Color.Unspecified,
        info = Color.Unspecified,
        infoContainer = Color.Unspecified
    )
}

object AppSpacing {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 24.dp
    val xxxl: Dp = 32.dp
    val card: Dp = 20.dp
    val screenPadding: Dp = 16.dp
}

// Cairo Font Family
private val CairoFontFamily = try {
    FontFamily(
        Font(R.font.cairo_regular, FontWeight.Normal),
        Font(R.font.cairo_regular, FontWeight.Light),
        Font(R.font.cairo_medium, FontWeight.Medium),
        Font(R.font.cairo_semibold, FontWeight.SemiBold),
        Font(R.font.cairo_bold, FontWeight.Bold),
        Font(R.font.cairo_extrabold, FontWeight.ExtraBold)
    )
} catch (e: Exception) {
    FontFamily.Default
}

// Zero positive letterSpacing for Arabic cursive legibility & stronger weights for small text
private val AppTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = 0.sp
    ),
    displayMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp
    ),
    displaySmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 39.sp,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 35.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 31.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 27.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp
    ),
    bodySmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    labelMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.sp
    )
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TransVibeTheme(
    themeMode: String,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    val status = if (darkTheme) {
        StatusColors(
            ready = TransVibeColors.SuccessDark,
            readyContainer = TransVibeColors.SuccessContainerDark,
            processing = TransVibeColors.DarkPrimary,
            processingContainer = TransVibeColors.DarkPrimaryContainer,
            warning = TransVibeColors.WarningDark,
            warningContainer = TransVibeColors.WarningContainerDark,
            error = TransVibeColors.ErrorDark,
            errorContainer = TransVibeColors.ErrorContainerDark,
            offline = Color(0xFFB8C5D9),
            offlineContainer = Color(0xFF1F2D45),
            download = TransVibeColors.DownloadDark,
            downloadContainer = Color(0xFF164E63),
            info = TransVibeColors.InfoDark,
            infoContainer = TransVibeColors.InfoContainerDark
        )
    } else {
        StatusColors(
            ready = TransVibeColors.Success,
            readyContainer = TransVibeColors.SuccessContainer,
            processing = TransVibeColors.LightPrimary,
            processingContainer = TransVibeColors.LightPrimaryContainer,
            warning = TransVibeColors.Warning,
            warningContainer = TransVibeColors.WarningContainer,
            error = TransVibeColors.Error,
            errorContainer = TransVibeColors.ErrorContainer,
            offline = Color(0xFF475569),
            offlineContainer = Color(0xFFE2E8F0),
            download = TransVibeColors.Download,
            downloadContainer = TransVibeColors.LightPrimaryContainer,
            info = TransVibeColors.Info,
            infoContainer = TransVibeColors.InfoContainer
        )
    }

    val colorScheme = if (darkTheme) DarkColors else LightColors

    CompositionLocalProvider(
        LocalStatusColors provides status,
        LocalContentColor provides colorScheme.onBackground
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

// Stable compatibility API kept for any legacy callers.
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.70f),
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val highlighted = borderColor != scheme.outlineVariant.copy(alpha = 0.70f)
    com.transvibe.app.presentation.components.GlassCard(
        modifier = modifier,
        highlighted = highlighted
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun TransVibeBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f

    CompositionLocalProvider(LocalContentColor provides scheme.onBackground) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(scheme.background)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                scheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.85f, size.height * 0.08f),
                            radius = size.width * 0.85f
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                scheme.tertiary.copy(alpha = if (isDark) 0.07f else 0.06f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.15f, size.height * 0.92f),
                            radius = size.width * 0.75f
                        )
                    )
                }
        ) {
            content()
        }
    }
}
