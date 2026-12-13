package com.mypicture.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/**
 * Pemutar video bawaan (tanpa library tambahan, jadi ukuran aplikasi tetap kecil).
 * Putar/jeda, bilah geser, putar layar (portrait/landscape), ketuk dua kali kiri = mundur 5 dtk,
 * ketuk dua kali kanan = maju 10 dtk. Layar tetap menyala selama video diputar.
 */
@Composable
fun VideoPlayer(m: Media, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val activity = remember { ctx.findActivity() }
    val accent = MaterialTheme.colorScheme.primary
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var vv by remember { mutableStateOf<VideoView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var dur by remember { mutableIntStateOf(0) }
    var pos by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var hint by remember { mutableStateOf("") }
    var hintLeft by remember { mutableStateOf(false) }
    var hintTick by remember { mutableIntStateOf(0) }

    BackHandler(onBack = onClose)

    // layar penuh (sembunyikan bilah sistem) + kembalikan orientasi awal saat ditutup
    DisposableEffect(Unit) {
        val orig = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val ctrl = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            ctrl?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = orig
        }
    }
    // layar tetap hidup selama diputar
    DisposableEffect(playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }
    // jeda otomatis kalau aplikasi ke latar belakang; hentikan pemutar hanya saat pemutar ditutup
    DisposableEffect(Unit) {
        val lc = (activity as? ComponentActivity)?.lifecycle
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) { vv?.pause(); playing = false }
        }
        lc?.addObserver(obs)
        onDispose { lc?.removeObserver(obs); vv?.stopPlayback() }
    }
    // pengaman: kalau 4 detik belum siap (kadang terjadi di pembukaan pertama), muat ulang sekali
    LaunchedEffect(vv) {
        val v = vv ?: return@LaunchedEffect
        delay(4000)
        if (!ready && !failed) v.setVideoURI(m.uri)
    }
    // posisi diperbarui hanya saat video benar-benar diputar (saat jeda/di latar belakang tidak ada pekerjaan berulang)
    LaunchedEffect(vv, ready, playing) {
        val v = vv ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        if (!dragging) pos = v.currentPosition
        while (playing) {
            if (!dragging) pos = v.currentPosition
            delay(250)
        }
    }
    LaunchedEffect(controls, playing, dragging) {
        if (controls && playing && !dragging) { delay(3000); controls = false }
    }
    LaunchedEffect(hintTick) { if (hintTick > 0) { delay(700); hint = "" } }

    fun seekBy(ms: Int) {
        val v = vv ?: return
        val t = (v.currentPosition + ms).coerceIn(0, dur)
        v.seekTo(t); pos = t
        if (ended && t < dur) { ended = false; v.start(); playing = true }
    }
    fun togglePlay() {
        val v = vv ?: return
        if (ended) { v.seekTo(0); v.start(); ended = false; playing = true }
        else if (v.isPlaying) { v.pause(); playing = false }
        else { v.start(); playing = true }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { c ->
            FrameLayout(c).apply {
                val v = VideoView(c)
                addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                v.setOnPreparedListener { dur = v.duration; ready = true; v.start(); playing = true }
                v.setOnCompletionListener { playing = false; ended = true; controls = true }
                v.setOnErrorListener { _, _, _ -> failed = true; true }
                v.setVideoURI(m.uri)
                vv = v
            }
        }, modifier = Modifier.fillMaxSize())

        // lapisan sentuhan: ketuk = tampil/sembunyi kontrol, ketuk 2x kiri/kanan = lompat
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(
                onTap = { controls = !controls },
                onDoubleTap = { o ->
                    if (o.x < size.width / 2f) { seekBy(-5000); hintLeft = true; hint = "-5" }
                    else { seekBy(10000); hintLeft = false; hint = "+10" }
                    hintTick++
                })
        })

        if (hint.isNotEmpty()) {
            Row(Modifier.align(if (hintLeft) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 48.dp).clip(RoundedCornerShape(50)).background(Color(0x66000000))
                .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (hintLeft) Icons.Rounded.Replay5 else Icons.Rounded.Forward10, null,
                    tint = Color.White, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(6.dp))
                Text(hint + tr(" dtk", " s"), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }

        if (!ready && !failed) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)

        if (failed) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr("Video tidak bisa diputar di sini", "This video can't be played here"), color = Color.White)
            TextButton(onClick = {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(m.uri, "video/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }) { Text(tr("Buka dengan aplikasi lain", "Open with another app"), color = accent) }
        }

        AnimatedVisibility(controls || ended || failed, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                IconButton(onClick = onClose, Modifier.statusBarsPadding().padding(4.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Kembali", "Back"), tint = Color.White)
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000))))
                    .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { togglePlay() }) {
                        Icon(if (ended) Icons.Rounded.Replay else if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            tr("Putar/jeda", "Play/pause"), tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    Text(fmtDur(pos.toLong()), color = Color.White, fontSize = 12.sp)
                    SeekBar(pos.toFloat(), dur.coerceAtLeast(1).toFloat(), accent,
                        Modifier.weight(1f).padding(horizontal = 8.dp),
                        onChange = { dragging = true; pos = it.toInt() },
                        onFinish = { vv?.seekTo(pos); dragging = false })
                    Text(fmtDur(dur.toLong()), color = Color.White, fontSize = 12.sp)
                    IconButton(onClick = {
                        activity?.requestedOrientation = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }) {
                        Icon(Icons.Rounded.ScreenRotation, tr("Putar layar", "Rotate screen"), tint = Color.White)
                    }
                }
            }
        }
    }
}

/** Garis durasi sederhana: garis tipis + titik kecil, bisa diketuk atau digeser. */
@Composable
private fun SeekBar(value: Float, max: Float, accent: Color, modifier: Modifier,
                    onChange: (Float) -> Unit, onFinish: () -> Unit) {
    val curMax by rememberUpdatedState(max)
    val curChange by rememberUpdatedState(onChange)
    val curFinish by rememberUpdatedState(onFinish)
    val frac = if (max > 0f) (value / max).coerceIn(0f, 1f) else 0f
    Box(modifier.height(32.dp)
        .pointerInput(Unit) {
            val r = 7.dp.toPx()
            detectTapGestures(onTap = { o ->
                curChange(((o.x - r) / (size.width - 2 * r)).coerceIn(0f, 1f) * curMax); curFinish()
            })
        }
        .pointerInput(Unit) {
            val r = 7.dp.toPx()
            detectHorizontalDragGestures(
                onDragStart = { o -> curChange(((o.x - r) / (size.width - 2 * r)).coerceIn(0f, 1f) * curMax) },
                onDragEnd = { curFinish() }, onDragCancel = { curFinish() }) { change, _ ->
                change.consume()
                curChange(((change.position.x - r) / (size.width - 2 * r)).coerceIn(0f, 1f) * curMax)
            }
        }) {
        Canvas(Modifier.fillMaxSize()) {
            val r = 7.dp.toPx()
            val cy = size.height / 2f
            val w = size.width - 2 * r
            val stroke = 2.dp.toPx()
            drawLine(Color.White.copy(alpha = .35f), Offset(r, cy), Offset(r + w, cy), stroke, StrokeCap.Round)
            drawLine(accent, Offset(r, cy), Offset(r + w * frac, cy), stroke, StrokeCap.Round)
            drawCircle(accent, radius = 6.dp.toPx(), center = Offset(r + w * frac, cy))
        }
    }
}
