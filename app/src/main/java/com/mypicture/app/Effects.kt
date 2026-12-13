package com.mypicture.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float,
               var r: Float, var ph: Float, var sp: Float,
               var kind: Int = 0, var k2: Int = 0, var rot: Float = 0f, var spin: Float = 0f)

private fun rnd() = Random.nextFloat()
private fun rs() = if (Random.nextBoolean()) 1f else -1f

private val LEAF_COLORS = listOf(Color(0xFFE8590C), Color(0xFFD9480F), Color(0xFFC92A2A), Color(0xFFF59F00), Color(0xFF9C5B2E))

// Bentuk daun biasa & daun maple dibuat sekali (ukuran 1x1, digambar dengan skala).
private val LEAF_PATH = Path().apply {
    moveTo(0f, -1f)
    cubicTo(.95f, -.3f, .7f, .75f, 0f, 1f)
    cubicTo(-.7f, .75f, -.95f, -.3f, 0f, -1f)
    close()
}
private val MAPLE_PATH = Path().apply {
    val pts = listOf(0f to 1f, 31f to .5f, 62f to .95f, 90f to .42f, 118f to .72f, 150f to .38f, 180f to .28f,
        -150f to .38f, -118f to .72f, -90f to .42f, -62f to .95f, -31f to .5f)
    pts.forEachIndexed { i, (deg, rad) ->
        val a = Math.toRadians(deg.toDouble())
        val x = (rad * sin(a)).toFloat()
        val y = (-rad * cos(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private var lastTouchMeteor = 0f

private fun spawn(fx: Fx, w: Float, h: Float, anywhere: Boolean): Particle {
    val x = rnd() * w
    val y = if (anywhere) rnd() * h else -30f
    return when (fx) {
        Fx.RAIN -> Particle(rnd() * (w + 120f), y, -22f - rnd() * 10f, 300f + rnd() * 160f, 10f + rnd() * 14f, 0f, .22f + rnd() * .25f)
        Fx.SNOW ->
            if (rnd() < .22f) Particle(x, y, 0f, 16f + rnd() * 22f, 6f + rnd() * 6f, rnd() * 6.28f, .5f + rnd() * .6f,
                kind = 1, rot = rnd() * 6.28f, spin = rs() * (.25f + rnd() * .5f))
            else Particle(x, y, 0f, 26f + rnd() * 44f, 1.5f + rnd() * 2.8f, rnd() * 6.28f, .6f + rnd() * .8f)
        Fx.LEAVES -> Particle(x, y, 0f, 38f + rnd() * 50f, 7f + rnd() * 7f, rnd() * 6.28f, .5f + rnd() * .7f,
            kind = (rnd() * LEAF_COLORS.size).toInt(), k2 = if (rnd() < .45f) 1 else 0,
            rot = rnd() * 6.28f, spin = rs() * (.5f + rnd() * 1.1f))
        Fx.FIREFLY -> Particle(x, rnd() * h, (rnd() - .5f) * 30f, (rnd() - .5f) * 30f, 2f + rnd() * 2f, rnd() * 6.28f, .5f + rnd() * 1.2f)
        else -> Particle(x, rnd() * h, 0f, 0f, .8f + rnd() * 1.8f, rnd() * 6.28f, .6f + rnd() * 1.6f)
    }
}

private fun launchMeteor(p: Particle, x: Float, y: Float) {
    val speed = 750f + rnd() * 450f
    val ang = Math.toRadians(18.0 + rnd() * 20.0)
    p.x = x; p.y = y
    p.vx = -(speed * cos(ang)).toFloat()
    p.vy = (speed * sin(ang)).toFloat()
    p.r = .9f + rnd() * .6f
    p.k2 = 1
}

private fun step(fx: Fx, ps: List<Particle>, dt: Float, t: Float, w: Float, h: Float, tp: Offset?) {
    var touchMeteorUsed = false
    for (p in ps) {
        var px = 0f
        var py = 0f
        if (tp != null && p.kind != 2) {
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
                p.rot += p.spin * dt
                if (p.y > h + 14f) { p.y = -14f; p.x = rnd() * w }
                if (p.x < -14f) p.x = w + 14f
                if (p.x > w + 14f) p.x = -14f
            }
            Fx.LEAVES -> {
                p.x += (sin(t * p.sp + p.ph) * 42f + px * 200f) * dt
                p.y += (p.vy + py * 60f) * dt
                p.rot += (p.spin + sin(t * p.sp + p.ph) * .6f) * dt
                if (p.y > h + 20f) { p.y = -20f; p.x = rnd() * w }
                if (p.x < -20f) p.x = w + 20f
                if (p.x > w + 20f) p.x = -20f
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
            Fx.METEOR -> if (p.kind == 2) {
                if (p.k2 == 0) {
                    p.ph -= dt
                    if (tp != null && !touchMeteorUsed && t - lastTouchMeteor > 1.4f) {
                        launchMeteor(p, tp.x + 180f, tp.y - 120f)
                        lastTouchMeteor = t
                        touchMeteorUsed = true
                    } else if (p.ph <= 0f) {
                        launchMeteor(p, w * (.3f + rnd() * .7f), rnd() * h * .35f)
                    }
                } else {
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.r -= dt
                    if (p.r <= 0f || p.x < -250f || p.y > h + 250f) { p.k2 = 0; p.ph = 1.5f + rnd() * 3.5f }
                }
            }
            else -> {}
        }
    }
}

private fun DrawScope.crystal(c: Offset, r: Float, rot: Float, col: Color) {
    for (i in 0 until 6) {
        val a = rot + i * 1.0472f
        val ca = cos(a)
        val sa = sin(a)
        drawLine(col, c, Offset(c.x + ca * r, c.y + sa * r), 1.5f, StrokeCap.Round)
        val b = Offset(c.x + ca * r * .6f, c.y + sa * r * .6f)
        val bl = r * .34f
        for (s in listOf(-1f, 1f)) {
            val ba = a + s * .785f
            drawLine(col, b, Offset(b.x + cos(ba) * bl, b.y + sin(ba) * bl), 1.2f, StrokeCap.Round)
        }
    }
    drawCircle(col, 1.6f, c)
}

private fun DrawScope.leaf(p: Particle) {
    val col = LEAF_COLORS[p.kind % LEAF_COLORS.size].copy(alpha = .92f)
    withTransform({
        translate(p.x, p.y)
        rotate(Math.toDegrees(p.rot.toDouble()).toFloat(), Offset.Zero)
        scale(p.r, p.r, Offset.Zero)
    }) {
        if (p.k2 == 1) {
            drawPath(MAPLE_PATH, col)
            drawLine(col, Offset(0f, .2f), Offset(0f, 1.25f), .09f, StrokeCap.Round)
        } else {
            drawPath(LEAF_PATH, col)
            drawLine(Color(0x55000000), Offset(0f, -.9f), Offset(0f, 1.1f), .06f, StrokeCap.Round)
        }
    }
}

/**
 * Lapisan efek latar. Tidak menangkap sentuhan (sentuhan tetap ke galeri),
 * tapi posisi jari ([touch]) dipakai agar partikel bereaksi.
 */
@Composable
fun EffectLayer(fx: Fx, pal: Pal, touch: State<Offset?>, active: Boolean = true) {
    if (fx == Fx.NONE || !active) return
    var size by remember { mutableStateOf(IntSize.Zero) }
    var tick by remember { mutableLongStateOf(0L) }
    val parts = remember(fx, size) {
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        val n = when (fx) { Fx.RAIN -> 60; Fx.SNOW -> 70; Fx.FIREFLY -> 26; Fx.LEAVES -> 26; Fx.METEOR -> 55; else -> 70 }
        if (w <= 0f) emptyList() else {
            val l = List(n) { spawn(fx, w, h, true) }
            if (fx == Fx.METEOR) l + List(3) { Particle(0f, 0f, 0f, 0f, 0f, 1f + rnd() * 3f, 1f, kind = 2) } else l
        }
    }
    LaunchedEffect(parts) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                // batasi sekitar 60 fps (di layar 90/120 Hz) supaya hemat baterai
                if (last != 0L && now - last < 15_000_000L) return@withFrameNanos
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
                parts.forEach { p ->
                    if (p.kind == 1) crystal(Offset(p.x, p.y), p.r, p.rot, (if (pal.dark) Color(0xFFD6F0FF) else Color(0xFF6FA8DC)).copy(alpha = .9f))
                    else drawCircle(c.copy(alpha = .85f), p.r, Offset(p.x, p.y))
                }
            }
            Fx.LEAVES -> parts.forEach { leaf(it) }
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
            else -> {
                if (fx == Fx.METEOR) drawRect(Brush.verticalGradient(
                    listOf(Color(0xFF1B2A6B).copy(alpha = if (pal.dark) .22f else .08f), Color.Transparent), endY = size.height * .6f))
                parts.forEach { p ->
                    if (p.kind == 2) {
                        if (p.k2 == 1) {
                            val a = (p.r * 2f).coerceIn(0f, 1f)
                            val len = sqrt(p.vx * p.vx + p.vy * p.vy)
                            val tail = Offset(p.x - p.vx / len * 170f, p.y - p.vy / len * 170f)
                            val head = Offset(p.x, p.y)
                            drawLine(Brush.linearGradient(listOf(Color.Transparent, base.copy(alpha = a)), tail, head),
                                tail, head, 2.6f, StrokeCap.Round)
                            drawCircle(Color.White.copy(alpha = a), 2.8f, head)
                        }
                    } else {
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
    }
}
