package app.voiceagent.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Vyom's colours, taken from her logo: deep night purple with glowing violet and lavender. */
object VyomColors {
    val Night = Color(0xFF07040F)
    val Deep = Color(0xFF110A24)
    val Card = Color(0xFF1A1233)
    val CardHigh = Color(0xFF241A45)
    val Violet = Color(0xFF8B5CF6)
    val Purple = Color(0xFFA855F7)
    val Indigo = Color(0xFF6366F1)
    val Lavender = Color(0xFFC4B5FD)
    val Pink = Color(0xFFF0ABFC)
    val Text = Color(0xFFF5F0FF)
    val Muted = Color(0xFFB9ACDA)
    val Danger = Color(0xFFFF7A93)
    val Good = Color(0xFF7CF5C4)

    /** Soft glow at the top of every screen. */
    val Background = Brush.verticalGradient(
        0f to Color(0xFF22104A),
        0.35f to Color(0xFF0E0820),
        1f to Night,
    )

    /** For the main buttons and the header. */
    val Accent = Brush.linearGradient(listOf(Violet, Purple, Indigo))
}

@Composable
fun VyomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = VyomColors.Lavender,
            onPrimary = Color(0xFF1C0F3F),
            primaryContainer = Color(0xFF4C1D95),
            onPrimaryContainer = VyomColors.Text,
            secondary = VyomColors.Pink,
            onSecondary = Color(0xFF2E0B3A),
            secondaryContainer = VyomColors.CardHigh,
            onSecondaryContainer = VyomColors.Text,
            tertiary = VyomColors.Good,
            background = VyomColors.Night,
            onBackground = VyomColors.Text,
            surface = VyomColors.Deep,
            onSurface = VyomColors.Text,
            surfaceVariant = VyomColors.Card,
            onSurfaceVariant = VyomColors.Muted,
            surfaceContainer = VyomColors.Card,
            surfaceContainerHigh = VyomColors.CardHigh,
            surfaceContainerHighest = VyomColors.CardHigh,
            surfaceContainerLow = VyomColors.Deep,
            outline = Color(0xFF5B4A8A),
            outlineVariant = Color(0xFF34295A),
            error = VyomColors.Danger,
        ),
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}
