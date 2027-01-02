package com.example.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import com.example.R
import com.example.data.model.PendingSensitiveAction
import com.example.ui.theme.AiyaraTheme
import com.example.ui.theme.LocalAiyaraColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen animated liquid aurora background with drifting translucent fluid
 * caustic blobs and subtle wave ribbons across both dark navy and crystal light themes.
 */
@Composable
fun AmbientAiyaraBackground(
    modifier: Modifier = Modifier,
    wallpaperBitmap: Bitmap? = null,
    wallpaperDim: Float = 0.36f,
    wallpaperBlurDp: Float = 12f,
    wallpaperFitCrop: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = AiyaraTheme.extended
    if (wallpaperBitmap != null) {
        val imageBitmap = remember(wallpaperBitmap) { wallpaperBitmap.asImageBitmap() }
        val supportsHardwareBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val effectiveDim = wallpaperDim.coerceIn(0f, 0.80f)
        // Pure neutral scrim so the user's gallery photo keeps its real colors without any blue wash
        val scrimColor = if (ext.isDark) {
            Color.Black.copy(alpha = effectiveDim)
        } else {
            Color.White.copy(alpha = effectiveDim)
        }
        // Ultra-clear neutral liquid glass that scales cleanly with Wallpaper Dim (0% = crisp transparent photo)
        val wallpaperExtendedColors = remember(ext, effectiveDim) {
            if (ext.isDark) {
                ext.copy(
                    isCustomWallpaper = true,
                    glassSurface = Color.Black.copy(alpha = (0.08f + effectiveDim * 0.62f).coerceIn(0.08f, 0.65f)),
                    glassSurfaceHighlight = Color.Black.copy(alpha = (0.04f + effectiveDim * 0.45f).coerceIn(0.04f, 0.50f)),
                    glassBorder = Color.White.copy(alpha = 0.28f),
                    glassRimTop = Color.White.copy(alpha = 0.48f),
                    glassRimBottom = Color.White.copy(alpha = 0.14f),
                    glassNavFill = Color.Black.copy(alpha = (0.16f + effectiveDim * 0.60f).coerceIn(0.16f, 0.72f)),
                    glassActivePill = Color.White.copy(alpha = 0.20f),
                    glassSheen = Color.Transparent
                )
            } else {
                ext.copy(
                    isCustomWallpaper = true,
                    glassSurface = Color.White.copy(alpha = (0.10f + effectiveDim * 0.68f).coerceIn(0.10f, 0.74f)),
                    glassSurfaceHighlight = Color.White.copy(alpha = (0.12f + effectiveDim * 0.62f).coerceIn(0.12f, 0.78f)),
                    glassBorder = Color.White.copy(alpha = 0.55f),
                    glassRimTop = Color.White.copy(alpha = 0.78f),
                    glassRimBottom = Color.White.copy(alpha = 0.24f),
                    glassNavFill = Color.White.copy(alpha = (0.20f + effectiveDim * 0.64f).coerceIn(0.20f, 0.80f)),
                    glassActivePill = Color.Black.copy(alpha = 0.12f),
                    glassSheen = Color.Transparent
                )
            }
        }
        val backingColor = if (ext.isDark) Color.Black else Color.White
        Box(modifier = modifier.fillMaxSize().background(backingColor)) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Custom wallpaper background",
                contentScale = if (wallpaperFitCrop) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (supportsHardwareBlur && wallpaperBlurDp > 0.5f) {
                            Modifier.blur(wallpaperBlurDp.dp)
                        } else {
                            Modifier
                        }
                    )
            )
            // Neutral dim veil for readability without tinting the image light blue
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimColor)
            )
            CompositionLocalProvider(
                LocalAiyaraColors provides wallpaperExtendedColors,
                LocalContentColor provides MaterialTheme.colorScheme.onBackground
            ) {
                content()
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "liquid_bg_transition")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "liquid_drift"
    )
    val driftSlow by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "liquid_drift_slow"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ext.ambientTop, ext.ambientMid, ext.ambientBottom)
                )
            )
            .drawBehind {
                val w = size.width
                val h = size.height
                val alphaBoost = if (ext.isDark) 1f else 0.72f

                val c1 = Offset(
                    x = w * (0.20f + 0.14f * cos(drift)),
                    y = h * (0.14f + 0.08f * sin(drift))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ext.orbCyan.copy(alpha = 0.28f * alphaBoost),
                            ext.orbBlue.copy(alpha = 0.10f * alphaBoost),
                            Color.Transparent
                        ),
                        center = c1,
                        radius = size.maxDimension * 0.42f
                    ),
                    center = c1,
                    radius = size.maxDimension * 0.42f
                )

                val c2 = Offset(
                    x = w * (0.82f + 0.12f * sin(driftSlow + 1.1f)),
                    y = h * (0.38f + 0.12f * cos(driftSlow))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ext.orbViolet.copy(alpha = 0.30f * alphaBoost),
                            ext.orbMagenta.copy(alpha = 0.10f * alphaBoost),
                            Color.Transparent
                        ),
                        center = c2,
                        radius = size.maxDimension * 0.44f
                    ),
                    center = c2,
                    radius = size.maxDimension * 0.44f
                )

                val c3 = Offset(
                    x = w * (0.26f + 0.16f * sin(drift * 0.8f + 2.6f)),
                    y = h * (0.78f + 0.09f * cos(driftSlow + 0.8f))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ext.orbBlue.copy(alpha = 0.28f * alphaBoost),
                            ext.orbCyan.copy(alpha = 0.08f * alphaBoost),
                            Color.Transparent
                        ),
                        center = c3,
                        radius = size.maxDimension * 0.40f
                    ),
                    center = c3,
                    radius = size.maxDimension * 0.40f
                )

                val c4 = Offset(
                    x = w * (0.78f + 0.10f * cos(drift + 1.9f)),
                    y = h * (0.88f + 0.06f * sin(driftSlow + 2.1f))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ext.orbMagenta.copy(alpha = 0.18f * alphaBoost),
                            Color.Transparent
                        ),
                        center = c4,
                        radius = size.maxDimension * 0.34f
                    ),
                    center = c4,
                    radius = size.maxDimension * 0.34f
                )

                val ribbon = Path().apply {
                    val baseY = h * 0.56f
                    moveTo(0f, baseY)
                    cubicTo(
                        w * 0.28f,
                        baseY - 70f * sin(drift),
                        w * 0.68f,
                        baseY + 85f * cos(driftSlow),
                        w,
                        baseY + 25f * sin(drift + 1f)
                    )
                }
                drawPath(
                    path = ribbon,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            ext.orbCyan.copy(alpha = if (ext.isDark) 0.11f else 0.18f),
                            ext.orbViolet.copy(alpha = if (ext.isDark) 0.12f else 0.18f),
                            Color.Transparent
                        )
                    ),
                    style = Stroke(width = 48.dp.toPx())
                )
            }
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

/**
 * Reusable liquid-glass card with diagonal translucent depth fill, soft top-edge
 * specular sheen, and iridescent top-to-bottom rim lighting.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = AiyaraTheme.extended
    val shape = RoundedCornerShape(cornerRadius)
    val rimBrush = if (borderColor != null) {
        Brush.linearGradient(colors = listOf(borderColor, borderColor.copy(alpha = 0.45f)))
    } else {
        Brush.linearGradient(
            colors = listOf(
                ext.glassRimTop,
                ext.glassBorder,
                ext.glassRimBottom
            ),
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }

    Box(
        modifier = modifier
            .then(
                if (ext.isCustomWallpaper) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = if (ext.isDark) 10.dp else 12.dp,
                        shape = shape,
                        ambientColor = ext.orbBlue.copy(alpha = 0.20f),
                        spotColor = ext.orbViolet.copy(alpha = 0.22f)
                    )
                }
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        ext.glassSurfaceHighlight,
                        ext.glassSurface,
                        ext.glassSurface.copy(alpha = (ext.glassSurface.alpha * 0.86f).coerceIn(0f, 1f))
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(0f, 900f)
                )
            )
            .drawWithContent {
                drawContent()
                if (!ext.isCustomWallpaper) {
                    // Glossy liquid reflection across the upper curve on default Aurora glass
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                ext.glassSheen,
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = size.height * 0.36f
                        ),
                        size = Size(size.width, size.height * 0.42f),
                        cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                    )
                }
            }
            .border(width = 1.dp, brush = rimBrush, shape = shape)
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content
            )
        }
    }
}

/**
 * Compact liquid-glass pill modifier used on chips, badges, tiles, and input bars.
 */
@Composable
fun Modifier.liquidGlassSurface(
    cornerRadius: Dp = 24.dp,
    isHighlighted: Boolean = false
): Modifier {
    val ext = AiyaraTheme.extended
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .clip(shape)
        .background(
            Brush.linearGradient(
                colors = if (isHighlighted) {
                    listOf(
                        ext.orbCyan.copy(alpha = if (ext.isDark) 0.30f else 0.22f),
                        ext.orbBlue.copy(alpha = if (ext.isDark) 0.26f else 0.18f),
                        ext.orbViolet.copy(alpha = if (ext.isDark) 0.24f else 0.16f)
                    )
                } else {
                    listOf(ext.glassSurfaceHighlight, ext.glassSurface)
                }
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = if (isHighlighted) {
                    listOf(ext.orbCyan, ext.orbViolet.copy(alpha = 0.7f))
                } else {
                    listOf(ext.glassRimTop, ext.glassBorder, ext.glassRimBottom)
                }
            ),
            shape = shape
        )
}

@Composable
fun AiPlaceholderNoticeBanner(modifier: Modifier = Modifier) {
    val ext = AiyaraTheme.extended
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ext.warning.copy(alpha = if (ext.isDark) 0.14f else 0.12f),
        border = BorderStroke(1.dp, ext.warning.copy(alpha = 0.50f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = "AI notice",
                tint = ext.warning,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp)
            )
            Text(
                text = stringResource(R.string.ai_placeholder_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun SensitiveActionConfirmDialog(
    action: PendingSensitiveAction,
    hasPermission: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isCall = action is PendingSensitiveAction.PhoneCall
    val title = when (action) {
        is PendingSensitiveAction.PhoneCall -> "Confirm Phone Call"
        is PendingSensitiveAction.SendSms -> "Confirm SMS Message"
        is PendingSensitiveAction.WhatsAppMessage -> "Confirm WhatsApp Message"
        is PendingSensitiveAction.AccessibilitySend -> "Confirm Send Action"
    }
    val body = when (action) {
        is PendingSensitiveAction.PhoneCall -> {
            val mode = if (hasPermission) "Direct call via Android phone." else "Will open your Phone dialer (call permission not granted)."
            "Call ${action.displayLabel}?\n\n$mode"
        }
        is PendingSensitiveAction.SendSms -> {
            val mode = if (hasPermission) "Will send directly via SMS." else "Will open your SMS app pre-filled (SMS permission not granted)."
            "To: ${action.phoneNumber}\nMessage: \"${action.message}\"\n\n$mode"
        }
        is PendingSensitiveAction.WhatsAppMessage -> {
            val dest = if (!action.phoneNumber.isNullOrBlank()) "${action.displayLabel} (${action.phoneNumber})" else action.displayLabel
            "To: $dest\nMessage: \"${action.message}\"\n\nWill open WhatsApp with this message pre-filled so you stay in full control."
        }
        is PendingSensitiveAction.AccessibilitySend -> {
            "${action.description}\n\nAIYARA will only tap Send after you confirm."
        }
    }
    val confirmLabel = when (action) {
        is PendingSensitiveAction.PhoneCall -> "Call Now"
        is PendingSensitiveAction.SendSms -> "Send SMS"
        is PendingSensitiveAction.WhatsAppMessage -> "Open WhatsApp"
        is PendingSensitiveAction.AccessibilitySend -> "Tap Send"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isCall) Icons.Rounded.Call else Icons.Rounded.Sms,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Text(text = body, style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("confirm_sensitive_action_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_sensitive_action_button")
            ) {
                Spacer(Modifier.width(2.dp))
                Text("Cancel")
            }
        }
    )
}
