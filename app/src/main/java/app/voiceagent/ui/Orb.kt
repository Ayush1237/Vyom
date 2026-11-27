package app.voiceagent.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.voiceagent.status.VoiceState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Her face: a glowing orb that breathes when idle, pulses while listening, spins while
 * thinking or working and ripples while speaking. Tap it to talk.
 */
@Composable
fun Orb(state: VoiceState, animated: Boolean, onTap: () -> Unit, size: Dp = 220.dp) {
    val transition = rememberInfiniteTransition(label = "orb")
    val speed = when (state) {
        VoiceState.LISTENING -> 900
        VoiceState.THINKING, VoiceState.WORKING -> 1400
        VoiceState.SPEAKING -> 700
        else -> 3200
    }
    val phaseAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(speed, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    val phase = if (animated && state != VoiceState.OFF) phaseAnim else 0.25f

    val inner by animateColorAsState(
        when (state) {
            VoiceState.OFF -> Color(0xFF6B6385)
            VoiceState.LISTENING -> Color(0xFFD8B4FE)
            VoiceState.THINKING -> Color(0xFF818CF8)
            VoiceState.WORKING -> Color(0xFFA78BFA)
            VoiceState.SPEAKING -> Color(0xFFF0ABFC)
            VoiceState.IDLE -> Color(0xFFB79CFF)
        },
        animationSpec = tween(450),
        label = "inner",
    )
    val outer by animateColorAsState(
        when (state) {
            VoiceState.OFF -> Color(0xFF2A2438)
            VoiceState.LISTENING -> Color(0xFF7C3AED)
            VoiceState.THINKING -> Color(0xFF4338CA)
            VoiceState.WORKING -> Color(0xFF6D28D9)
            VoiceState.SPEAKING -> Color(0xFFA21CAF)
            VoiceState.IDLE -> Color(0xFF5B21B6)
        },
        animationSpec = tween(450),
        label = "outer",
    )
    val description = when (state) {
        VoiceState.OFF -> "Vyom is off"
        VoiceState.LISTENING -> "Listening. Tap to start again"
        VoiceState.THINKING -> "Thinking. Tap to interrupt"
        VoiceState.WORKING -> "Working. Tap to stop"
        VoiceState.SPEAKING -> "Speaking. Tap to interrupt"
        VoiceState.IDLE -> "Tap to talk to Vyom"
    }

    Canvas(
        modifier = Modifier
            .size(size)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .clickable(onClick = onTap),
    ) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val maxR = this.size.minDimension / 2f
        val wave = (sin(phase * 2 * PI).toFloat() + 1f) / 2f

        // Ripples
        val rippleCount = if (state == VoiceState.SPEAKING || state == VoiceState.LISTENING) 3 else 2
        for (i in 0 until rippleCount) {
            val p = (phase + i.toFloat() / rippleCount) % 1f
            drawCircle(
                color = inner.copy(alpha = (1f - p) * 0.35f),
                radius = maxR * (0.5f + 0.5f * p),
                center = c,
                style = Stroke(width = maxR * 0.025f),
            )
        }

        // Glow
        val glowR = maxR * (0.62f + 0.06f * wave)
        drawCircle(
            brush = Brush.radialGradient(listOf(inner.copy(alpha = 0.55f), outer.copy(alpha = 0f)), center = c, radius = glowR),
            radius = glowR,
            center = c,
        )

        // Spinning arc while thinking / working
        if (state == VoiceState.THINKING || state == VoiceState.WORKING) {
            rotate(degrees = phase * 360f, pivot = c) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, inner, Color.White), center = c),
                    startAngle = 0f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(c.x - maxR * 0.48f, c.y - maxR * 0.48f),
                    size = androidx.compose.ui.geometry.Size(maxR * 0.96f, maxR * 0.96f),
                    style = Stroke(width = maxR * 0.04f),
                )
            }
        }

        // Core
        val coreR = maxR * (0.36f + if (state == VoiceState.LISTENING) 0.06f * wave else 0.025f * wave)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.White, inner, outer),
                center = Offset(c.x - coreR * 0.3f, c.y - coreR * 0.3f),
                radius = coreR * 1.5f,
            ),
            radius = coreR,
            center = c,
        )
    }
}
