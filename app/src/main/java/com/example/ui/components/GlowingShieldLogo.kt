package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.ShieldBlue
import com.example.ui.theme.ShieldCyan
import com.example.ui.theme.ShieldDeepBlue
import com.example.ui.theme.ShieldGlow
import com.example.ui.theme.TextMuted

@Composable
fun GlowingShieldLogo(
    isActive: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 108.dp,
    contentDescriptionText: String = "ReelGuard glowing blue shield emblem",
) {
    val transition = rememberInfiniteTransition(label = "shield_glow_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_scale",
    )

    val effectivePulse = if (isActive) pulse else 0.72f

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDescriptionText },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f

            // Ambient radial glow behind the shield
            val glowRadius = (w * 0.56f) * effectivePulse
            if (isActive) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ShieldCyan.copy(alpha = 0.34f),
                            ShieldBlue.copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = Offset(cx, cy),
                )
            } else {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            MidnightBorder.copy(alpha = 0.35f),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = w * 0.45f,
                    ),
                    radius = w * 0.45f,
                    center = Offset(cx, cy),
                )
            }

            // Outer shield silhouette
            fun buildShieldPath(inset: Float): Path {
                val topY = h * (0.14f + inset)
                val shoulderY = h * (0.24f + inset * 0.65f)
                val leftX = w * (0.19f + inset)
                val rightX = w * (0.81f - inset)
                val midBottomY = h * (0.58f - inset * 0.3f)
                val tipY = h * (0.87f - inset)

                return Path().apply {
                    moveTo(cx, topY)
                    lineTo(rightX, shoulderY)
                    cubicTo(
                        rightX,
                        midBottomY,
                        cx + (rightX - cx) * 0.52f,
                        tipY - h * 0.08f,
                        cx,
                        tipY,
                    )
                    cubicTo(
                        cx - (cx - leftX) * 0.52f,
                        tipY - h * 0.08f,
                        leftX,
                        midBottomY,
                        leftX,
                        shoulderY,
                    )
                    close()
                }
            }

            val outerShield = buildShieldPath(0f)
            val innerShield = buildShieldPath(0.065f)

            // Outer shield dark body
            drawPath(
                path = outerShield,
                brush = Brush.verticalGradient(
                    colors = if (isActive) {
                        listOf(Color(0xFF0E254B), Color(0xFF091326))
                    } else {
                        listOf(MidnightSurface, Color(0xFF090E1A))
                    },
                ),
            )

            // Luminous outer stroke
            drawPath(
                path = outerShield,
                brush = Brush.linearGradient(
                    colors = if (isActive) {
                        listOf(ShieldCyan, ShieldBlue, ShieldDeepBlue)
                    } else {
                        listOf(TextMuted, MidnightBorder)
                    },
                    start = Offset(cx, 0f),
                    end = Offset(cx, h),
                ),
                style = Stroke(
                    width = w * 0.036f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Inner bevel ring
            drawPath(
                path = innerShield,
                color = if (isActive) ShieldGlow.copy(alpha = 0.42f) else MidnightBorder.copy(alpha = 0.5f),
                style = Stroke(
                    width = w * 0.014f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Minimalist glowing vertical light core inside shield
            drawLine(
                brush = Brush.verticalGradient(
                    colors = if (isActive) {
                        listOf(
                            Color.Transparent,
                            ShieldCyan,
                            Color.White.copy(alpha = 0.9f),
                            ShieldBlue,
                            Color.Transparent,
                        )
                    } else {
                        listOf(
                            Color.Transparent,
                            TextMuted.copy(alpha = 0.5f),
                            Color.Transparent,
                        )
                    },
                    startY = h * 0.27f,
                    endY = h * 0.74f,
                ),
                start = Offset(cx, h * 0.28f),
                end = Offset(cx, h * 0.73f),
                strokeWidth = w * 0.026f,
                cap = StrokeCap.Round,
            )
        }
    }
}
