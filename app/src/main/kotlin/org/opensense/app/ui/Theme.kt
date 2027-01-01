package org.opensense.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

/** Cockpit design tokens for Xuv 500 Sense. Refined obsidian glass in dark mode, crisp daylight cloud in light mode. */
@Immutable data class Tokens(
    val dark: Boolean,
    val ground: Color,
    val card: Color,
    val raised: Color,
    val line: Color,
    val rim: Color,
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val ice: Color,
    val iceSoft: Color,
    val mint: Color,
    val amber: Color,
    val onAmber: Color,
    val red: Color,
    val alarm: Color,
)

private val Night = Tokens(
    dark = true,
    ground = Color(0xFF0A0D10),
    card = Color(0xFF13181E),
    raised = Color(0xFF1C232C),
    line = Color(0xFF26303A),
    rim = Color(0x28FFFFFF),
    ink = Color(0xFFF3F6F9),
    muted = Color(0xFFA2AFBC),
    faint = Color(0xFF7B8996),
    ice = Color(0xFF8DD0FF),
    iceSoft = Color(0x248DD0FF),
    mint = Color(0xFF52E0A6),
    amber = Color(0xFFFFBD59),
    onAmber = Color(0xFF1B1406),
    red = Color(0xFFFF7067),
    alarm = Color(0xFFD6362C),
)

private val Day = Tokens(
    dark = false,
    ground = Color(0xFFF1F4F8),
    card = Color(0xFFFFFFFF),
    raised = Color(0xFFE3E9F0),
    line = Color(0xFFCFD8E2),
    rim = Color(0x140D1B2A),
    ink = Color(0xFF11171D),
    muted = Color(0xFF52606C),
    faint = Color(0xFF677582),
    ice = Color(0xFF136293),
    iceSoft = Color(0x1A136293),
    mint = Color(0xFF0E7D52),
    amber = Color(0xFF915600),
    onAmber = Color(0xFFFFFFFF),
    red = Color(0xFFB3261E),
    alarm = Color(0xFFC9372C),
)

val LocalTokens = staticCompositionLocalOf { Night }
val C: Tokens @Composable @ReadOnlyComposable get() = LocalTokens.current

/** One place to change the typeface. */
val AppFont = FontFamily(
    Font(DeviceFontFamilyName("sans-serif-light"), FontWeight.Light),
    Font(DeviceFontFamilyName("sans-serif"), FontWeight.Normal),
    Font(DeviceFontFamilyName("sans-serif-medium"), FontWeight.Medium),
    Font(DeviceFontFamilyName("sans-serif-medium"), FontWeight.SemiBold),
)

@Composable fun XuvTheme(dark: Boolean, content: @Composable () -> Unit) {
    val t = if (dark) Night else Day
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = t.ice, onPrimary = t.ground, background = t.ground, onBackground = t.ink,
        surface = t.card, onSurface = t.ink, surfaceVariant = t.raised, onSurfaceVariant = t.muted,
        surfaceContainer = t.card, surfaceContainerHigh = t.card, surfaceContainerHighest = t.raised,
        surfaceContainerLow = t.card, outline = t.line, outlineVariant = t.line, error = t.red,
        secondaryContainer = t.raised, onSecondaryContainer = t.ink,
    )
    CompositionLocalProvider(
        LocalTokens provides t,
        LocalTextSelectionColors provides TextSelectionColors(t.ice, t.ice.copy(alpha = .35f)),
    ) {
        MaterialTheme(
            scheme,
            typography = Typography().let {
                it.copy(
                    bodyLarge = it.bodyLarge.copy(fontFamily = AppFont),
                    bodyMedium = it.bodyMedium.copy(fontFamily = AppFont),
                    labelLarge = it.labelLarge.copy(fontFamily = AppFont),
                    titleLarge = it.titleLarge.copy(fontFamily = AppFont),
                    headlineSmall = it.headlineSmall.copy(fontFamily = AppFont),
                )
            },
            content = content,
        )
    }
}

/** Layered tonal cockpit surface with a crisp specular hairline border. */
@Composable fun Modifier.cockpitCard(shape: Shape = RoundedCornerShape(20.dp), fill: Color = C.card, accent: Color? = null, width: Dp = 1.dp): Modifier {
    val borderColor = accent?.copy(alpha = if (C.dark) .55f else .45f) ?: C.rim
    val bg = if (C.dark && fill == C.card) {
        Brush.verticalGradient(listOf(fill.copy(alpha = .98f), Color(0xFF10151A)))
    } else Brush.verticalGradient(listOf(fill, fill))
    return this.background(bg, shape).border(width, borderColor, shape)
}

/** Subtle breathing connection dot. Respects Android's Remove animations setting. */
@Composable fun StatusPulse(color: Color, active: Boolean, size: Dp = 8.dp) {
    val quiet = calm()
    val alpha = if (!active || quiet) 1f else {
        val t = rememberInfiniteTransition(label = "pulse")
        t.animateFloat(.55f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a").value
    }
    Box(Modifier.size(size + 6.dp), Alignment.Center) {
        if (active) Box(Modifier.size(size + 6.dp).background(color.copy(alpha = .22f * alpha), CircleShape))
        Box(Modifier.size(size).background(color.copy(alpha = alpha), CircleShape))
    }
}

/** Compact animated audio equalizer micro-bars shown beside active music playback. */
@Composable fun EqBars(playing: Boolean, color: Color = C.ice, modifier: Modifier = Modifier) {
    val quiet = calm()
    val t = if (playing && !quiet) rememberInfiniteTransition(label = "eq") else null
    val h1 = t?.animateFloat(.28f, 1f, infiniteRepeatable(tween(430), RepeatMode.Reverse), label = "1")?.value ?: if (playing) .8f else .28f
    val h2 = t?.animateFloat(.92f, .32f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "2")?.value ?: if (playing) .55f else .28f
    val h3 = t?.animateFloat(.36f, .96f, infiniteRepeatable(tween(470), RepeatMode.Reverse), label = "3")?.value ?: if (playing) .7f else .28f
    Row(modifier.height(14.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
        listOf(h1, h2, h3).forEach { f ->
            Box(Modifier.width(2.5.dp).fillMaxHeight(f).background(color, CircleShape))
        }
    }
}

/** Follows the phone's text size, but numbers that are already huge grow only a little, so they still fit. */
@Composable fun textSize(size: Int): TextUnit {
    val scale = LocalDensity.current.fontScale
    val most = when { size >= 90 -> 1f; size >= 40 -> 1.15f; size >= 24 -> 1.4f; else -> 2f }
    return (size * minOf(scale, most) / scale).sp
}
@Composable fun textStyle(size: Int = 16, weight: FontWeight = FontWeight.Normal, color: Color = C.ink, spacing: Float = 0f, line: Float = 1.3f, align: TextAlign = TextAlign.Start) = TextStyle(
    color = color, fontSize = textSize(size), fontWeight = weight, fontFamily = AppFont, letterSpacing = spacing.em, lineHeight = textSize(size) * line, textAlign = align,
    fontFeatureSettings = "tnum", lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)
@Composable fun Txt(text: String, modifier: Modifier = Modifier, size: Int = 16, weight: FontWeight = FontWeight.Normal, color: Color = C.ink, spacing: Float = 0f, line: Float = 1.3f,
    align: TextAlign = TextAlign.Start, max: Int = Int.MAX_VALUE) = Txt(AnnotatedString(text), modifier, size, weight, color, spacing, line, align, max)
@Composable fun Txt(text: AnnotatedString, modifier: Modifier = Modifier, size: Int = 16, weight: FontWeight = FontWeight.Normal, color: Color = C.ink, spacing: Float = 0f, line: Float = 1.3f,
    align: TextAlign = TextAlign.Start, max: Int = Int.MAX_VALUE) = BasicText(text, modifier, textStyle(size, weight, color, spacing, line, align), overflow = TextOverflow.Ellipsis, maxLines = max)
/** The large, light numbers and headlines of this app. */
@Composable fun Big(text: String, size: Int, modifier: Modifier = Modifier, color: Color = C.ink, line: Float = 1f, align: TextAlign = TextAlign.Start, max: Int = Int.MAX_VALUE) =
    Txt(text, modifier, size, FontWeight.Light, color, if (size >= 100) -.06f else if (size >= 60) -.045f else -.03f, line, align, max)
val Medium = FontWeight.Medium
val Bold = FontWeight.SemiBold
