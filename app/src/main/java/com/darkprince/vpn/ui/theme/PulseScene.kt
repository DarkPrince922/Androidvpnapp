package com.darkprince.vpn.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.darkprince.vpn.vpn.VpnState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Фаза читается только на этапе рисования. Движение не вызывает перекомпоновку
 * главной и не сбрасывается при переходе из подключения в рабочий режим.
 */
@Composable
private fun rememberWavePhase(state: VpnState, visible: Boolean): FloatState {
    val phase = remember { mutableFloatStateOf(0f) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, state, visible) {
        if (!visible || state == VpnState.ERROR) return@LaunchedEffect
        val period = when (state) {
            VpnState.CONNECTED -> 8.6f
            VpnState.CONNECTING -> 3.8f
            else -> 17f
        }
        val stepNanos = if (state == VpnState.DISCONNECTED) 48_000_000L else 32_000_000L
        val scale = coroutineContext[MotionDurationScale]
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Отслеживаем системное отключение анимаций даже без смены вкладки.
            snapshotFlow { scale?.scaleFactor ?: 1f }.collectLatest { factor ->
                if (factor <= 0f) return@collectLatest
                var last = withFrameNanos { it }
                while (isActive) {
                    val now = withFrameNanos { it }
                    val delta = now - last
                    if (delta < stepNanos) continue
                    last = now
                    val seconds = delta.coerceAtMost(100_000_000L) / 1_000_000_000f
                    phase.floatValue = (phase.floatValue + seconds / (period * factor)) % 1f
                }
            }
        }
    }
    return phase
}

private class Strand(val t: Float) {
    val path = Path()
    val arc = sin(PI * t).toFloat()
    val left = 67 + 32 * cos(t * 3.35f)
    val peak = 58 + 8 * sin(4 * t)
    val trough = 58 + 21 * cos(3 * t)
    val opacity = .48f + .41f * arc
}
@Composable
internal fun PulseScene(state: VpnState, winter: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val scheme = MaterialTheme.colorScheme
    val live = state == VpnState.CONNECTED || state == VpnState.CONNECTING
    val accent = if (state == VpnState.ERROR) scheme.error else scheme.primary
    val amplitude = animateFloatAsState(
        targetValue = when (state) {
            VpnState.CONNECTED -> 1f
            VpnState.CONNECTING -> .68f
            else -> .40f
        },
        animationSpec = tween(480), label = "pulse height",
    )
    var visible by remember { mutableStateOf(false) }
    val phase = rememberWavePhase(state, visible)
    Box(modifier.clipToBounds().onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        Spacer(Modifier.matchParentSize().graphicsLayer {
            scaleY = amplitude.value
            alpha = if (live) 1f else .68f
        }.drawWithCache {
            val warm = palette == PulsePalette && state != VpnState.ERROR
            val base = if (warm) Color(0xFFFF4106) else accent
            val dim = if (warm) Color(0xFFEE3804) else lerp(base, palette.background, .3f)
            val shine = if (warm) Color(0xFFFFAA6D) else lerp(base, scheme.onSurface, .68f)
            val brush = Brush.linearGradient(
                .0f to dim, .2f to base, .35f to shine, .44f to accent,
                .61f to base, .72f to shine, .81f to accent, 1f to dim,
                start = Offset(0f, 45f), end = Offset(390f, 75f),
            )
            val curves = Array(45) { Strand(it / 44f) }
            val stroke = Stroke(width = .96f)
            val halo = Stroke(width = 10f)
            val haze = Stroke(width = 23f)
            val glow = Path()
            onDrawBehind {
                // Два узла движутся со сдвигом фазы. У соседних кубических
                // кривых общая касательная, поэтому в узлах нет углов.
                val angle = phase.floatValue * (2 * PI).toFloat()
                val a = sin(angle)
                val b = cos(angle)
                val twist = sin(2 * angle)
                val x1 = 147 + 22*a
                val x2 = 286 + 20*b
                glow.rewind()
                for (i in curves.indices) {
                    val line = curves[i]
                    val t = line.t
                    val spread = (t - .5f) * twist
                    val y1 = line.peak + 9*b - 7*spread
                    val y2 = line.trough - 8*a + 12*spread
                    val up = -12 + 90*t - 12*a + 12*spread
                    val down = 115 - 116*t + 14*b - 19*spread
                    val path = line.path
                    path.rewind()
                    path.moveTo(-24f, line.left + 8*a)
                    path.cubicTo(55f + 15*b, 45 + 77*t - 15*b, x1-69, up, x1, y1)
                    path.cubicTo(x1+69, 2*y1-up, x2-46, down, x2, y2)
                    path.cubicTo(x2+46, 2*y2-down, 374f, 26 + 96*t - 40*line.arc + 15*a, 420f, 7 + 83*t + 12*b)
                    if (i % 4 == 0) glow.addPath(path)
                }
                withTransform({ scale(size.width / 390f, size.height / 122f, Offset.Zero) }) {
                    drawPath(glow, brush, alpha = .045f, style = haze)
                    drawPath(glow, brush, alpha = .095f, style = halo)
                    curves.forEach { drawPath(it.path, brush, alpha = it.opacity, style = stroke) }
                }
            }
        })
        if (winter) {
            val drift = remember { Animatable(0f) }
            LaunchedEffect(drift) {
                drift.animateTo(1f, repeatable(2, tween(11500, easing = LinearEasing)))
            }
            repeat(2) { layer ->
                Canvas(Modifier.matchParentSize().graphicsLayer {
                    translationY = size.height * (drift.value - layer)
                }) {
                    repeat(26) { i ->
                        val point = Offset(size.width * (.03f + ((i * 61 + 17) % 97) / 104f),
                            size.height * ((i * 17 + 9) % 83) / 83f)
                        val snow = scheme.onSurface.copy(alpha = if (i % 3 == 0) .68f else .36f)
                        if (i % 9 == 0) {
                            for (ray in 0..2) {
                                val angle = PI / 3 * ray
                                val arm = Offset(cos(angle).toFloat(), sin(angle).toFloat()) * 4.1.dp.toPx()
                                drawLine(snow, point - arm, point + arm, .9.dp.toPx(), StrokeCap.Round)
                                val tip = Offset(-arm.y, arm.x) * .22f
                                for (side in listOf(-1f, 1f)) {
                                    val branch = point + arm * (side * .58f)
                                    val end = point + arm * (side * .8f)
                                    drawLine(snow, branch, end + tip, .8.dp.toPx(), StrokeCap.Round)
                                    drawLine(snow, branch, end - tip, .8.dp.toPx(), StrokeCap.Round)
                                }
                            }
                        } else drawCircle(snow, (.62f + i%3 * .25f).dp.toPx(), point)
                    }
                }
            }
        }
    }
}

/** Маленькая ёлка у логотипа, без отдельной карточки и без анимации. */
@Composable
internal fun FestiveMark(modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.primary
    val lights = MaterialTheme.colorScheme.onSurface
    Spacer(modifier.drawWithCache {
        val tree = Path().apply {
            moveTo(10f, 5f)
            lineTo(15f, 12f); lineTo(12.4f, 12f); lineTo(17f, 17f)
            lineTo(14f, 17f); lineTo(19f, 22f); lineTo(1f, 22f)
            lineTo(6f, 17f); lineTo(3f, 17f); lineTo(7.6f, 12f)
            lineTo(5f, 12f); close()
        }
        onDrawBehind {
            withTransform({ scale(size.width / 20f, size.height / 25f, Offset.Zero) }) {
                drawLine(ink, Offset(10f,21f), Offset(10f,25f), 2f)
                drawPath(tree, ink.copy(alpha = .24f))
                drawPath(tree, ink, style = Stroke(1.45f, join = StrokeJoin.Round))
                drawCircle(lights, 1.7f, Offset(10f,2f))
                drawCircle(lights, 1f, Offset(8f,14f))
                drawCircle(lights, 1.1f, Offset(12f,19f))
            }
        }
    })
}
