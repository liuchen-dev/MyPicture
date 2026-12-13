package com.mypicture.app

import android.Manifest
import android.app.Activity
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas as ACanvas
import android.graphics.ColorMatrix as AColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.launch
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.compose.ui.graphics.toArgb
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.ui.input.pointer.positionChanged
import kotlinx.coroutines.Job
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Media(val id: Long, val uri: Uri, val name: String, val album: String,
                 val date: Long, val video: Boolean, val size: Long = 0, val w: Int = 0, val h: Int = 0,
                 val mime: String = "", val dur: Long = 0, val rel: String = "")

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressScale(onLong: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val sc by animateFloatAsState(if (pressed) 0.93f else 1f, label = "press")
    this.graphicsLayer(scaleX = sc, scaleY = sc)
        .combinedClickable(interactionSource = src, indication = LocalIndication.current,
            onLongClick = onLong?.let { f -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); f() } },
            onClick = onClick)
}

val LocalLoader = staticCompositionLocalOf<ImageLoader> { error("no loader") }
private val idLocale get() = if (Lang.en) Locale.ENGLISH else Locale("id", "ID")
private val fmtLock = Any()
private var dayFmt: Pair<Boolean, SimpleDateFormat>? = null
private val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
fun dayLabel(ms: Long): String = synchronized(fmtLock) {
    val en = Lang.en
    val cached = dayFmt
    val f = if (cached != null && cached.first == en) cached.second
    else SimpleDateFormat("d MMMM yyyy", idLocale).also { dayFmt = en to it }
    f.format(Date(ms))
}
fun isoDay(ms: Long): String = synchronized(fmtLock) { isoFmt.format(Date(ms)) }

fun loadMedia(c: Context, trashedOnly: Boolean = false): List<Media> {
    val out = mutableListOf<Media>()
    val typeImage = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
    val typeVideo = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
    val proj = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.DISPLAY_NAME,
        MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME,
        MediaStore.Files.FileColumns.DATE_TAKEN,
        MediaStore.Files.FileColumns.DATE_MODIFIED,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.RELATIVE_PATH
    )
    val sel = MediaStore.Files.FileColumns.MEDIA_TYPE + "=? OR " + MediaStore.Files.FileColumns.MEDIA_TYPE + "=?"
    val args = arrayOf(typeImage.toString(), typeVideo.toString())
    val query = Bundle().apply {
        putString(ContentResolver.QUERY_ARG_SQL_SELECTION, sel)
        putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
        if (trashedOnly) putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
    }
    c.contentResolver.query(MediaStore.Files.getContentUri("external"), proj, query, null)?.use { q ->
        while (q.moveToNext()) {
            val id = q.getLong(0)
            val video = q.getInt(5) == typeVideo
            val taken = q.getLong(3)
            val date = if (taken > 0) taken else q.getLong(4) * 1000
            val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            out += Media(id, ContentUris.withAppendedId(base, id), q.getString(1) ?: "", q.getString(2) ?: tr("Lainnya","Other"),
                date, video, q.getLong(6), q.getInt(7), q.getInt(8), q.getString(9) ?: "", q.getLong(10), q.getString(11) ?: "")
        }
    }
    return out.sortedByDescending { it.date }
}

fun fmtSize(b: Long): String = when {
    b >= 1048576 -> "%.2f MB".format(b / 1048576.0)
    b >= 1024 -> "${b / 1024} KB"
    else -> "$b B"
}

fun fmtDur(ms: Long): String { val t = ms / 1000; return "%d:%02d".format(t / 60, t % 60) }

fun buildMatrix(b: Float, c: Float, s: Float, f: Int): FloatArray {
    val m = AColorMatrix().apply { setSaturation(s) }
    val t = 127.5f * (1 - c) + b * 255f
    m.postConcat(AColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)))
    when (f) {
        1 -> m.postConcat(AColorMatrix().apply { setSaturation(0f) })
        2 -> m.postConcat(AColorMatrix(floatArrayOf(.393f, .769f, .189f, 0f, 0f, .349f, .686f, .168f, 0f, 0f, .272f, .534f, .131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        3 -> m.postConcat(AColorMatrix(floatArrayOf(1.1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, .88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        4 -> m.postConcat(AColorMatrix(floatArrayOf(.9f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1.12f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
    }
    return m.array
}

fun resolveExternal(c: Context, uri: Uri, type: String?): Media {
    var name = uri.lastPathSegment ?: tr("Berkas","File")
    var size = 0L
    runCatching {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { q ->
            if (q.moveToFirst()) {
                q.getString(0)?.let { name = it }
                size = q.getLong(1)
            }
        }
    }
    val mime = c.contentResolver.getType(uri) ?: type ?: ""
    return Media(uri.hashCode().toLong(), uri, name, tr("Dibuka dari aplikasi lain","Opened from another app"), System.currentTimeMillis(),
        mime.startsWith("video/"), size, 0, 0, mime, 0)
}

class MainActivity : ComponentActivity() {
    private val incoming = mutableStateOf<Intent?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val sp = getSharedPreferences("mypicture", 0)
        // warna latar jendela mengikuti tema pilihan, supaya tidak berkedip gelap saat dibuka
        window.setBackgroundDrawable(ColorDrawable(THEMES[sp.getInt("theme", 0).coerceIn(0, THEMES.lastIndex)].pal.bg.toArgb()))
        Lang.en = if (sp.contains("lang")) sp.getInt("lang", 0) == 1
        else Locale.getDefault().language !in listOf("in", "id")
        if (savedInstanceState == null) incoming.value = intent
        setContent { App(incoming.value) { incoming.value = null } }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming.value = intent
    }
}

@Composable
fun Viewer(list: List<Media>, start: Int, pal: Pal, onClose: () -> Unit, onTrashed: () -> Unit, onEdit: (Media) -> Unit) {
    if (list.isEmpty()) return
    val ctx = LocalContext.current
    val pager = rememberPagerState(start.coerceIn(0, list.lastIndex)) { list.size }
    var info by remember { mutableStateOf(false) }
    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) onTrashed()
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var playingVideo by remember { mutableStateOf<Media?>(null) }
    BackHandler(onBack = onClose)
    val cur = list[pager.currentPage.coerceIn(0, list.lastIndex)]
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        var zoomed by remember { mutableStateOf(false) }
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { list[it].id }) { p ->
            Zoomable(list[p], onPlay = { playingVideo = it }) { z -> if (p == pager.currentPage) zoomed = z }
        }
        IconButton(onClick = onClose, Modifier.statusBarsPadding().padding(4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Kembali","Back"), tint = Color.White)
        }
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp)
            .clip(RoundedCornerShape(28.dp)).background(Color(0x99000000))
            .padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = {
                val i = Intent(Intent.ACTION_SEND).setType(if (cur.video) "video/*" else "image/*")
                    .putExtra(Intent.EXTRA_STREAM, cur.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(Intent.createChooser(i, tr("Bagikan","Share")))
            }) { Icon(Icons.Rounded.IosShare, tr("Bagikan","Share"), tint = Color.White) }
            if (!cur.video) IconButton(onClick = { onEdit(cur) }) { Icon(Icons.Rounded.Edit, "Edit", tint = Color.White) }
            IconButton(onClick = { info = true }) { Icon(Icons.Rounded.Info, "Info", tint = Color.White) }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, tr("Hapus","Delete"), tint = Color.White) }
        }
        playingVideo?.let { VideoPlayer(it) { playingVideo = null } }
    }
    if (confirmDelete) DeleteDialog(1, onDismiss = { confirmDelete = false },
        onTrash = { confirmDelete = false; launchRemoval(ctx, trashLauncher, listOf(cur), permanent = false) },
        onDelete = { confirmDelete = false; launchRemoval(ctx, trashLauncher, listOf(cur), permanent = true) })
    if (info) InfoDialog(cur) { info = false }
}

@Composable
fun Zoomable(m: Media, onPlay: (Media) -> Unit = {}, onZoom: (Boolean) -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    val jobRef = remember { arrayOfNulls<Job>(1) }
    val zoomedNow = scale > 1.01f
    LaunchedEffect(zoomedNow) { onZoom(zoomedNow) }
    DisposableEffect(Unit) { onDispose { onZoom(false) } }

    // animasi membal (playful) menuju skala & posisi tujuan
    fun glide(toScale: Float, toOff: Offset) {
        jobRef[0]?.cancel()
        val s0 = scale
        val o0 = off
        jobRef[0] = scope.launch {
            animate(0f, 1f, animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f)) { t, _ ->
                scale = s0 + (toScale - s0) * t
                off = Offset(o0.x + (toOff.x - o0.x) * t, o0.y + (toOff.y - o0.y) * t)
            }
            scale = toScale; off = toOff
        }
    }

    Box(Modifier.fillMaxSize()
        .pointerInput(m.id) {
            // cubit dua jari: aktif sejak ukuran normal. Satu jari hanya menggeser foto saat sedang diperbesar.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                jobRef[0]?.cancel()
                do {
                    val ev = awaitPointerEvent()
                    if (ev.changes.size > 1 || scale > 1.01f) {
                        val z = ev.calculateZoom()
                        val pan = ev.calculatePan()
                        if (z != 1f || pan != Offset.Zero) {
                            val c = ev.calculateCentroid(useCurrent = true)
                            val ctr = Offset(size.width / 2f, size.height / 2f)
                            val ns = (scale * z).coerceIn(0.6f, 6f)
                            val rel = c - ctr
                            val ratio = ns / scale
                            val mx = (size.width * (ns - 1f) / 2f).coerceAtLeast(0f)
                            val my = (size.height * (ns - 1f) / 2f).coerceAtLeast(0f)
                            off = Offset(
                                (rel.x + pan.x - ratio * (rel.x - off.x)).coerceIn(-mx, mx),
                                (rel.y + pan.y - ratio * (rel.y - off.y)).coerceIn(-my, my))
                            scale = ns
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    }
                } while (ev.changes.any { it.pressed })
                if (scale < 1f) glide(1f, Offset.Zero)
            }
        }
        .pointerInput(m.id) {
            // Video hanya diputar lewat tombol putar di tengah (bukan dari seluruh area layar).
            // Ketuk dua kali untuk zoom hanya berlaku untuk foto.
            detectTapGestures(
                onDoubleTap = { tap ->
                    if (!m.video) {
                        if (scale > 1.01f) glide(1f, Offset.Zero)
                        else {
                            val target = 3f
                            val rel = tap - Offset(size.width / 2f, size.height / 2f)
                            val mx = size.width * (target - 1f) / 2f
                            val my = size.height * (target - 1f) / 2f
                            glide(target, Offset((-rel.x * (target - 1f)).coerceIn(-mx, mx),
                                                 (-rel.y * (target - 1f)).coerceIn(-my, my)))
                        }
                    }
                })
        }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale,
            translationX = off.x, translationY = off.y)) {
            AsyncImage(ImageRequest.Builder(ctx).data(m.uri).build(), m.name, imageLoader = LocalLoader.current,
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            // saat diperbesar, muat versi yang lebih tajam di atasnya (tanpa berkedip)
            if (zoomedNow && !m.video) AsyncImage(ImageRequest.Builder(ctx).data(m.uri).size(3072).build(), null,
                imageLoader = LocalLoader.current, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        if (m.video) Box(Modifier.align(Alignment.Center).size(72.dp).clip(RoundedCornerShape(50))
            .background(Color(0x66000000)).clickable { onPlay(m) }, Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, tr("Putar video", "Play video"), tint = Color.White,
                modifier = Modifier.size(44.dp))
        }
    }
}

@Composable
fun Pill(text: String, selected: Boolean, pal: Pal, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(if (selected) pal.accent else pal.surface)
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(text, fontSize = 13.sp, color = if (selected) (if (pal.dark) Color.Black else Color.White) else pal.text)
    }
}
