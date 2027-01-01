package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AssistantOrbState
import com.example.ui.theme.AiyaraTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AiyaraOrb(
    state: AssistantOrbState,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 232.dp
) {
    val ext = AiyaraTheme.extended
    val transition = rememberInfiniteTransition(label = "orb_transition")

    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    AssistantOrbState.THINKING -> 2200
                    AssistantOrbState.LISTENING -> 5200
                    AssistantOrbState.SPEAKING -> 3800
                    AssistantOrbState.IDLE -> 9500
                },
                easing = LinearEasing
            )
        ),
        label = "orb_rotation"
    )

    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    AssistantOrbState.LISTENING -> 1400
                    AssistantOrbState.SPEAKING -> 1100
                    AssistantOrbState.THINKING -> 1600
                    AssistantOrbState.IDLE -> 3600
                },
                easing = LinearEasing
            )
        ),
        label = "orb_phase"
    )

    val breathe by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breathe"
    )

    val smoothLevel by animateFloatAsState(
        targetValue = when (state) {
            AssistantOrbState.LISTENING -> audioLevel.coerceIn(0.1f, 1f)
            AssistantOrbState.SPEAKING -> 0.45f + 0.35f * sin(phase * 2f)
            AssistantOrbState.THINKING -> 0.25f
            AssistantOrbState.IDLE -> 0.06f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f),
        label = "orb_level"
    )

    val primaryGlow by animateColorAsState(
        targetValue = when (state) {
            AssistantOrbState.LISTENING -> ext.orbCyan
            AssistantOrbState.THINKING -> ext.orbViolet
            AssistantOrbState.SPEAKING -> ext.orbMagenta
            AssistantOrbState.IDLE -> ext.orbBlue
        },
        animationSpec = tween(420),
        label = "orb_primary_glow"
    )

    val cd = stringResource(R.string.cd_voice_orb)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .semantics { contentDescription = cd }
            .testTag("voice_orb_button")
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxR = this.size.minDimension / 2f
            val baseR = maxR * 0.60f * (if (state == AssistantOrbState.IDLE) breathe else 1f + smoothLevel * 0.10f)

            // 1. Deep outer atmospheric halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.38f + smoothLevel * 0.18f),
                        ext.orbViolet.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                radius = maxR,
                center = center
            )

            // 2. Pulsing outer acoustic rings
            val ringAlpha = when (state) {
                AssistantOrbState.LISTENING -> 0.50f
                AssistantOrbState.SPEAKING -> 0.42f
                AssistantOrbState.THINKING -> 0.35f
                AssistantOrbState.IDLE -> 0.18f
            }
            for (i in 0..2) {
                val rScale = 1.08f + i * 0.14f + sin(phase + i * 1.4f) * (0.03f + smoothLevel * 0.06f)
                val ringRadius = (baseR * rScale).coerceAtMost(maxR * 0.96f)
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            ext.orbCyan.copy(alpha = ringAlpha * (1f - i * 0.25f)),
                            ext.orbBlue.copy(alpha = ringAlpha * 0.6f),
                            ext.orbViolet.copy(alpha = ringAlpha * (1f - i * 0.22f)),
                            ext.orbMagenta.copy(alpha = ringAlpha * 0.5f),
                            ext.orbCyan.copy(alpha = ringAlpha * (1f - i * 0.25f))
                        ),
                        center = center
                    ),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = (3.5f - i * 0.8f).dp.toPx())
                )
            }

            // 3. Organic Siri-inspired morphing energy petals
            val petalCount = 3
            for (p in 0 until petalCount) {
                val path = Path()
                val steps = 72
                val petalPhase = phase * (if (p % 2 == 0) 1f else -1.2f) + p * 2.1f
                val amp = baseR * (0.06f + smoothLevel * 0.13f)
                for (s in 0..steps) {
                    val angle = (s.toFloat() / steps) * 2f * PI.toFloat()
                    val wave = sin(angle * (3 + p) + petalPhase) * amp +
                        cos(angle * 2f - petalPhase * 0.7f) * (amp * 0.45f)
                    val r = baseR * 0.90f + wave
                    val x = center.x + cos(angle) * r
                    val y = center.y + sin(angle) * r
                    if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                val petalColor = when (p) {
                    0 -> ext.orbCyan
                    1 -> ext.orbViolet
                    else -> ext.orbBlue
                }
                drawPath(
                    path = path,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ext.orbCore.copy(alpha = 0.28f),
                            petalColor.copy(alpha = 0.42f),
                            Color.Transparent
                        ),
                        center = Offset(
                            center.x + cos(petalPhase) * baseR * 0.18f,
                            center.y + sin(petalPhase) * baseR * 0.18f
                        ),
                        radius = baseR * 1.15f
                    )
                )
            }

            // 4. Inner glass sphere core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ext.orbCore.copy(alpha = 0.92f),
                        ext.orbCyan.copy(alpha = 0.80f),
                        ext.orbBlue.copy(alpha = 0.76f),
                        ext.orbViolet.copy(alpha = 0.82f),
                        Color(0xFF0A0F2E).copy(alpha = 0.95f)
                    ),
                    center = Offset(center.x - baseR * 0.20f, center.y - baseR * 0.22f),
                    radius = baseR * 1.25f
                ),
                radius = baseR * 0.84f,
                center = center
            )

            // 5. Rotating orbital comet filaments (extra vivid in Thinking state)
            rotate(degrees = rotation, pivot = center) {
                val arcSize = Size(baseR * 1.82f, baseR * 1.82f)
                val arcTopLeft = Offset(center.x - arcSize.width / 2f, center.y - arcSize.height / 2f)
                drawArc(
                    color = ext.orbCyan.copy(alpha = if (state == AssistantOrbState.THINKING) 0.95f else 0.65f),
                    startAngle = 0f,
                    sweepAngle = 78f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = ext.orbViolet.copy(alpha = if (state == AssistantOrbState.THINKING) 0.95f else 0.6f),
                    startAngle = 180f,
                    sweepAngle = 92f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 6. Specular glass highlight
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - baseR * 0.28f, center.y - baseR * 0.30f),
                    radius = baseR * 0.42f
                ),
                radius = baseR * 0.42f,
                center = Offset(center.x - baseR * 0.28f, center.y - baseR * 0.30f)
            )
        }
    }
}

@Composable
fun OrbStateChip(
    state: AssistantOrbState,
    detectedLanguageLabel: String,
    modifier: Modifier = Modifier
) {
    val ext = AiyaraTheme.extended
    val dotColor by animateColorAsState(
        targetValue = when (state) {
            AssistantOrbState.LISTENING -> ext.orbCyan
            AssistantOrbState.THINKING -> ext.orbViolet
            AssistantOrbState.SPEAKING -> ext.orbMagenta
            AssistantOrbState.IDLE -> ext.success
        },
        animationSpec = tween(260),
        label = "state_dot_color"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .liquidGlassSurface(cornerRadius = 50.dp, isHighlighted = state != AssistantOrbState.IDLE)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = state.label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "•",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = detectedLanguageLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun VoiceWaveformBar(
    state: AssistantOrbState,
    audioLevel: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 24
) {
    val ext = AiyaraTheme.extended
    val transition = rememberInfiniteTransition(label = "wave_transition")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing)
        ),
        label = "wave_phase"
    )

    val activeAmp = when (state) {
        AssistantOrbState.LISTENING -> audioLevel.coerceIn(0.18f, 1f)
        AssistantOrbState.SPEAKING -> 0.72f
        AssistantOrbState.THINKING -> 0.42f
        AssistantOrbState.IDLE -> 0.12f
    }

    Canvas(
        modifier = modifier.height(34.dp)
    ) {
        val totalW = size.width
        val totalH = size.height
        val slotW = totalW / barCount
        val barW = (slotW * 0.48f).coerceAtLeast(3.dp.toPx())
        val mid = barCount / 2f

        for (i in 0 until barCount) {
            val distNorm = 1f - (kotlin.math.abs(i - mid) / mid).coerceIn(0f, 1f)
            val envelope = 0.25f + 0.75f * distNorm
            val wave = kotlin.math.abs(sin(phase * 1.4f + i * 0.55f))
            val hFrac = (0.14f + activeAmp * envelope * (0.35f + 0.65f * wave)).coerceIn(0.12f, 1f)
            val barH = totalH * hFrac
            val x = i * slotW + (slotW - barW) / 2f
            val y = (totalH - barH) / 2f
            val ratio = i.toFloat() / (barCount - 1).coerceAtLeast(1)
            val color = when {
                ratio < 0.35f -> ext.orbCyan
                ratio < 0.7f -> ext.orbBlue
                else -> ext.orbViolet
            }.copy(alpha = if (state == AssistantOrbState.IDLE) 0.38f else 0.92f)

            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}
