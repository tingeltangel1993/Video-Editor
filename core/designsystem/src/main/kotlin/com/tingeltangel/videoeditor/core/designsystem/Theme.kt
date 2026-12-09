package com.tingeltangel.videoeditor.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Farbpalette, angelehnt an professionelle Schnittsoftware: neutrales Graphit, ein Akzent. */
object VeColors {
    val Background = Color(0xFF0B0C0E)
    val ViewerBackground = Color(0xFF070809)
    val Surface = Color(0xFF131518)
    val SurfaceRaised = Color(0xFF1A1D21)
    val SurfaceHigh = Color(0xFF22262B)
    val SurfaceHighest = Color(0xFF2A2E34)
    val Outline = Color(0xFF2A2E34)
    val OutlineStrong = Color(0xFF3A3F47)

    val TextPrimary = Color(0xFFE8EAED)
    val TextSecondary = Color(0xFF9BA1A8)
    val TextTertiary = Color(0xFF626870)

    val Accent = Color(0xFF4F8BFF)
    val AccentStrong = Color(0xFF3A6FE0)
    val AccentMuted = Color(0xFF1C2C4D)
    val OnAccentMuted = Color(0xFFD6E3FF)

    val Playhead = Color(0xFFFF453A)
    val Danger = Color(0xFFFF5A52)
    val Success = Color(0xFF3FBF7F)

    val TimelineBackground = Color(0xFF0E1012)
    val TimelineLaneA = Color(0xFF121417)
    val TimelineLaneB = Color(0xFF0F1114)
    val RulerBackground = Color(0xFF16181C)

    val ClipVideo = Color(0xFF2D5A8A)
    val ClipImage = Color(0xFF5A4A8E)
    val ClipAudio = Color(0xFF2C6A4B)
    val TrackVideoLabel = Color(0xFF7FA8E8)
    val TrackAudioLabel = Color(0xFF6FC79A)
    val ClipText = Color(0xFF7A3F72)
    val ClipSubtitle = Color(0xFF7D6020)
    val TrackTextLabel = Color(0xFFE59AD6)
    val TrackSubtitleLabel = Color(0xFFEBC56A)
}

private val ColorScheme = darkColorScheme(
    primary = VeColors.Accent,
    onPrimary = Color.White,
    primaryContainer = VeColors.AccentMuted,
    onPrimaryContainer = VeColors.OnAccentMuted,
    secondary = VeColors.TextSecondary,
    onSecondary = VeColors.Background,
    secondaryContainer = VeColors.SurfaceHigh,
    onSecondaryContainer = VeColors.TextPrimary,
    tertiary = VeColors.Success,
    background = VeColors.Background,
    onBackground = VeColors.TextPrimary,
    surface = VeColors.Surface,
    onSurface = VeColors.TextPrimary,
    surfaceVariant = VeColors.SurfaceHigh,
    onSurfaceVariant = VeColors.TextSecondary,
    surfaceTint = Color.Transparent,
    outline = VeColors.OutlineStrong,
    outlineVariant = VeColors.Outline,
    error = VeColors.Danger,
    onError = Color.White,
    surfaceDim = VeColors.Background,
    surfaceBright = VeColors.SurfaceHighest,
    surfaceContainerLowest = VeColors.Background,
    surfaceContainerLow = VeColors.Surface,
    surfaceContainer = VeColors.SurfaceRaised,
    surfaceContainerHigh = VeColors.SurfaceHigh,
    surfaceContainerHighest = VeColors.SurfaceHighest,
    inverseSurface = VeColors.TextPrimary,
    inverseOnSurface = VeColors.Background,
)

private val BaseTypography = Typography()

private val AppTypography = Typography(
    headlineSmall = BaseTypography.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = BaseTypography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = BaseTypography.bodyLarge,
    bodyMedium = BaseTypography.bodyMedium,
    bodySmall = BaseTypography.bodySmall.copy(fontSize = 12.sp),
    labelLarge = BaseTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = BaseTypography.labelMedium.copy(fontWeight = FontWeight.Medium),
    labelSmall = BaseTypography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.2.sp),
)

object VeTextStyles {
    val Timecode = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
    val TimecodeSmall = Timecode.copy(fontSize = 10.sp, fontWeight = FontWeight.Normal)
    val SectionLabel = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

/** Die App läuft ausschließlich im Dark Mode – wie professionelle Schnittsoftware. */
@Composable
fun VideoEditorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
