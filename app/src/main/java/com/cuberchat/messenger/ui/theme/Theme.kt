package com.cuberchat.messenger.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * "Obsidian Cipher" design system (Stitch): an OLED-dark canvas with tonal
 * layering and emerald status accents. The app is always dark by design.
 */
object CipherColors {
    val Canvas = Color(0xFF121316)
    val ContainerLowest = Color(0xFF0D0E11)
    val ContainerLow = Color(0xFF16181D)
    val Container = Color(0xFF1A1C20)
    val ContainerHigh = Color(0xFF22252A)
    val ContainerHighest = Color(0xFF2D3139)
    val GhostStroke = Color(0xFF2E3440)
    val Emerald = Color(0xFF10B981)
    val EmeraldBright = Color(0xFF4EDEA3)
    val Signal = Color(0xFF00C853)
    val Forest = Color(0xFF059669)
    val OutgoingBubble = Color(0xFF1C2A24)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
    val ReadTick = Color(0xFF38BDF8)
    val Danger = Color(0xFFFFB4AB)
    val DangerContainer = Color(0xFF93000A)
    /** Hang-up / decline button. */
    val CallEnd = Color(0xFFE5484D)
}

private val ColorScheme = darkColorScheme(
    primary = CipherColors.EmeraldBright,
    onPrimary = Color(0xFF003824),
    primaryContainer = CipherColors.Emerald,
    onPrimaryContainer = CipherColors.Canvas,
    secondary = CipherColors.Signal,
    onSecondary = Color(0xFF003912),
    tertiary = Color(0xFF68DBA9),
    background = CipherColors.Canvas,
    onBackground = Color(0xFFE3E2E6),
    surface = CipherColors.Canvas,
    onSurface = Color(0xFFE3E2E6),
    surfaceVariant = Color(0xFF343538),
    onSurfaceVariant = Color(0xFFBBCABF),
    surfaceContainerLowest = CipherColors.ContainerLowest,
    surfaceContainerLow = CipherColors.ContainerLow,
    surfaceContainer = CipherColors.Container,
    surfaceContainerHigh = CipherColors.ContainerHigh,
    surfaceContainerHighest = CipherColors.ContainerHighest,
    outline = Color(0xFF86948A),
    outlineVariant = CipherColors.GhostStroke,
    error = CipherColors.Danger,
    onError = Color(0xFF690005),
    errorContainer = CipherColors.DangerContainer,
    onErrorContainer = Color(0xFFFFDAD6),
)

/** Monospace is reserved for cryptographic details: fingerprints, timers, timestamps. */
val MonoFamily: FontFamily = FontFamily.Monospace

private val Base = Typography()
private val AppTypography = Typography(
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 26.sp),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.Medium),
)

/** Monospaced label styles from the design system (`label-lg/md/sm`). */
object MonoType {
    val large = TextStyle(fontFamily = MonoFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.1.sp)
    val medium = TextStyle(fontFamily = MonoFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.5.sp)
    val small = TextStyle(fontFamily = MonoFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 0.75.sp)
}

@Composable
fun CuberChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ColorScheme, typography = AppTypography, content = content)
}
