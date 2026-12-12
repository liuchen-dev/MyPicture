package com.mypicture.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float,
               var r: Float, var ph: Float, var sp: Float)

private fun rnd() = Random.nextFloat()

private fun spawn(fx: Fx, w: Float, h: Float, anywhere: Boolean): Particle {
    val x = rnd() * w
    val y = if (anywhere) rnd() * h else -30f
    return when (fx) {
        Fx.RAIN -> Particle(rnd() * (w + 120f), y, -22f - rnd() * 10f, 300f + rnd() * 160f, 10f + rnd() * 14f, 0f, .22f + rnd() * .25f)
        Fx.SNOW -> Particle(x, y, 0f, 26f + rnd() * 44f, 1.5f + rnd() * 2.8f, rnd() * 6.28f, .6f + rnd() * .8f)
        Fx.FIREFLY -> Particle(x, rnd() * h, (rnd() - .5f) * 30f, (rnd() - .5f) * 30f, 2f + rnd() * 2f, rnd() * 6.28f, .5f + rnd() * 1.2f)
        else -> Particle(x, rnd() * h, 0f, 0f, .8f + rnd() * 1.8f, rnd() * 6.28f, .6f + rnd() * 1.6f)
    }
}

private fun step(fx: Fx, ps: List<Particle>, dt: Float, t: Float, w: Float, h: Float, tp: Offset?) {
    for (p in ps) {
        var px = 0f
        var py = 0f
        if (tp != null) {
            val dx = p.x - tp.x
            val dy = p.y - tp.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 170f && d > 1f) {
                val k = 1f - d / 170f
                px = dx / d * k
                py = dy / d * k
            }
        }
        when (fx) {
            Fx.RAIN -> {
                p.x += (p.vx + px * 220f) * dt
                p.y += p.vy * dt
                if (p.y > h + 30f) { p.y = -30f; p.x = rnd() * (w + 120f) }
            }
            Fx.SNOW -> {
                p.x += (sin(t * p.sp + p.ph) * 18f + px * 180f) * dt
                p.y += (p.vy + py * 80f) * dt
                if (p.y > h + 10f) { p.y = -10f; p.x = rnd() * w }
                if (p.x < -10f) p.x = w + 10f
                if (p.x > w + 10f) p.x = -10f
            }
            Fx.FIREFLY -> {
                p.vx += (rnd() - .5f) * 60f * dt
                p.vy += (rnd() - .5f) * 60f * dt
                val v = sqrt(p.vx * p.vx + p.vy * p.vy)
                if (v > 42f) { p.vx *= 42f / v; p.vy *= 42f / v }
                p.x += (p.vx + px * 260f) * dt
                p.y += (p.vy + py * 260f) * dt
                if (p.x < 0f || p.x > w) { p.vx = -p.vx; p.x = p.x.coerceIn(0f, w) }
                if (p.y < 0f || p.y > h) { p.vy = -p.vy; p.y = p.y.coerceIn(0f, h) }
            }
            else -> {}
        }
    }
}

/**
 * Lapisan efek latar. Tidak menangkap sentuhan (sentuhan tetap ke galeri),
 * tapi posisi jari ([touch]) dipakai agar partikel bereaksi: hujan/salju tertiup,
 * kunang-kunang menjauh, bintang membesar.
 */
@Composable
fun EffectLayer(fx: Fx, pal: Pal, touch: State<Offset?>) {
    if (fx == Fx.NONE) return
    var size by remember { mutableStateOf(IntSize.Zero) }
    var tick by remember { mutableLongStateOf(0L) }
    val parts = remember(fx, size) {
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        val n = when (fx) { Fx.RAIN -> 60; Fx.SNOW -> 80; Fx.FIREFLY -> 26; else -> 70 }
        if (w <= 0f) emptyList() else List(n) { spawn(fx, w, h, true) }
    }
    LaunchedEffect(parts) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                last = now
                step(fx, parts, dt, now / 1_000_000_000f, size.width.toFloat(), size.height.toFloat(), touch.value)
                tick = now
            }
        }
    }
    val base = if (pal.dark) Color.White else pal.accent
    Canvas(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        val t = tick / 1_000_000_000f
        val tp = touch.value
        when (fx) {
            Fx.RAIN -> parts.forEach { p ->
                drawLine(base.copy(alpha = p.sp * (if (pal.dark) 1f else 1.5f)),
                    Offset(p.x, p.y), Offset(p.x - p.vx * .04f, p.y - p.r),
                    strokeWidth = 1.4f, cap = StrokeCap.Round)
            }
            Fx.SNOW -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF9CC7F0).copy(alpha = .12f), Color.Transparent),
                    endY = size.height * .5f))
                val c = if (pal.dark) Color.White else Color(0xFF8FBCE6)
                parts.forEach { p -> drawCircle(c.copy(alpha = .85f), p.r, Offset(p.x, p.y)) }
            }
            Fx.FIREFLY -> {
                val c = if (pal.dark) Color(0xFFD9F27A) else Color(0xFFE0A800)
                parts.forEach { p ->
                    val a = .35f + .65f * (.5f + .5f * sin(t * p.sp * 1.6f + p.ph))
                    val ctr = Offset(p.x, p.y)
                    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .55f * a), Color.Transparent), ctr, p.r * 7f),
                        p.r * 7f, ctr)
                    drawCircle(c.copy(alpha = a), p.r * .7f, ctr)
                }
            }
            else -> parts.forEach { p ->
                var boost = 1f
                if (tp != null) {
                    val dx = p.x - tp.x
                    val dy = p.y - tp.y
                    val d = sqrt(dx * dx + dy * dy)
                    if (d < 150f) boost += (1f - d / 150f) * 1.8f
                }
                val a = (.2f + .8f * abs(sin(t * p.sp + p.ph))).coerceAtMost(1f)
                val ctr = Offset(p.x, p.y)
                drawCircle(base.copy(alpha = a), p.r * boost, ctr)
                if ((p.r > 1.8f && a > .7f) || boost > 1.6f) {
                    val l = p.r * 3.2f * boost
                    drawLine(base.copy(alpha = a * .7f), Offset(p.x - l, p.y), Offset(p.x + l, p.y), 1f)
                    drawLine(base.copy(alpha = a * .7f), Offset(p.x, p.y - l), Offset(p.x, p.y + l), 1f)
                }
            }
        }
    }
}
