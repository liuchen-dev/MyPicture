package com.mypicture.app

import android.Manifest
import android.app.Activity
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
import android.os.Bundle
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
import androidx.compose.foundation.gestures.detectTransformGestures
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
fun dayLabel(ms: Long): String = SimpleDateFormat("d MMMM yyyy", idLocale).format(Date(ms))
fun isoDay(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

fun loadMedia(c: Context): List<Media> {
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
    c.contentResolver.query(MediaStore.Files.getContentUri("external"), proj, sel, args, null)?.use { q ->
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

fun infoText(m: Media): String {
    val ext = m.name.substringAfterLast('.', "").uppercase().ifEmpty { m.mime.substringAfter('/').uppercase() }
    val res = if (m.w > 0 && m.h > 0) "${m.w} × ${m.h} px" +
        (if (!m.video) " (%.1f MP)".format(m.w.toDouble() * m.h / 1_000_000.0) else "") else "-"
    val sb = StringBuilder()
    sb.append(tr("Nama","Name") + ": ${m.name}\n")
    sb.append(tr("Jenis","Type") + ": ${if (m.video) "Video" else tr("Foto","Photo")}\n")
    sb.append(tr("Format","Format") + ": $ext" + (if (m.mime.isNotEmpty()) " (${m.mime})" else "") + "\n")
    sb.append(tr("Resolusi","Resolution") + ": $res\n")
    sb.append(tr("Ukuran","Size") + ": ${fmtSize(m.size)}\n")
    if (m.video && m.dur > 0) sb.append(tr("Durasi","Duration") + ": ${fmtDur(m.dur)}\n")
    sb.append("Album: ${m.album}\n")
    sb.append(tr("Tanggal","Date") + ": " + SimpleDateFormat("d MMMM yyyy, HH:mm", idLocale).format(Date(m.date)))
    return sb.toString()
}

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
    BackHandler(onBack = onClose)
    val cur = list[pager.currentPage.coerceIn(0, list.lastIndex)]
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { list[it].id }) { p -> Zoomable(list[p]) }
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
            IconButton(onClick = {
                val sender = MediaStore.createTrashRequest(ctx.contentResolver, listOf(cur.uri), true).intentSender
                trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }) { Icon(Icons.Rounded.Delete, tr("Hapus","Delete"), tint = Color.White) }
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false },
        confirmButton = { TextButton(onClick = { info = false }) { Text(tr("Tutup","Close")) } },
        title = { Text(tr("Info","Info")) },
        text = { Text(infoText(cur)) })
}

@Composable
fun Zoomable(m: Media) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize()
        .pointerInput(m.id) {
            detectTapGestures(
                onTap = { if (m.video) runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(m.uri, "video/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } },
                onDoubleTap = { scale = if (scale > 1f) 1f else 3f; off = Offset.Zero })
        }
        .then(if (scale > 1f) Modifier.pointerInput(m.id) {
            detectTransformGestures { _, pan, zoom, _ -> scale = (scale * zoom).coerceIn(1f, 5f); off += pan }
        } else Modifier)
    ) {
        AsyncImage(ImageRequest.Builder(ctx).data(m.uri).build(), m.name, imageLoader = LocalLoader.current,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale,
                translationX = off.x, translationY = off.y))
        if (m.video) Icon(Icons.Rounded.PlayCircle, null, tint = Color.White,
            modifier = Modifier.align(Alignment.Center).size(64.dp))
    }
}

@Composable
fun Pill(text: String, selected: Boolean, pal: Pal, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(if (selected) pal.accent else pal.surface)
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(text, fontSize = 13.sp, color = if (selected) (if (pal.dark) Color.Black else Color.White) else pal.text)
    }
}

@Composable
fun Editor(m: Media, pal: Pal, onClose: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var ratio by remember { mutableIntStateOf(0) }
    var bright by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var sat by remember { mutableFloatStateOf(1f) }
    var filter by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val ratios = listOf(tr("Asli","Original") to 0f, "1:1" to 1f, "4:3" to 4f / 3f, "3:4" to 3f / 4f, "16:9" to 16f / 9f, "9:16" to 9f / 16f)
    val filters = listOf(tr("Asli","Original"), tr("Hitam Putih","B&W"), "Sepia", tr("Hangat","Warm"), tr("Dingin","Cool"))
    val cm = remember(bright, contrast, sat, filter) { buildMatrix(bright, contrast, sat, filter) }
    BackHandler(onBack = onClose)

    LaunchedEffect(m.id) {
        val r = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, m.uri)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val mx = maxOf(info.size.width, info.size.height)
                    if (mx > 3072) {
                        val k = 3072f / mx
                        d.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
                    }
                }
            }.getOrNull()
        }
        bmp = r
        failed = r == null
    }

    fun save() {
        val b = bmp ?: return
        saving = true
        scope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val r = ratios[ratio].second
                var cw = b.width
                var ch = b.height
                if (r > 0f) {
                    if (b.width.toFloat() / b.height > r) cw = (b.height * r).toInt() else ch = (b.width / r).toInt()
                }
                val x = (b.width - cw) / 2
                val y = (b.height - ch) / 2
                val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
                val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(AColorMatrix(cm)) }
                ACanvas(out).drawBitmap(b, Rect(x, y, x + cw, y + ch), Rect(0, 0, cw, ch), paint)
                val cv = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME,
                        "MyPicture_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MyPicture")
                }
                val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)!!
                ctx.contentResolver.openOutputStream(u)!!.use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            }.isSuccess
            withContext(Dispatchers.Main) {
                saving = false
                Toast.makeText(ctx, if (ok) tr("Tersimpan sebagai salinan di album MyPicture","Saved as a copy in the MyPicture album") else tr("Gagal menyimpan","Save failed"),
                    Toast.LENGTH_SHORT).show()
                if (ok) onSaved()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(pal.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, tr("Tutup","Close"), tint = pal.text) }
            Text(tr("Edit","Edit"), color = pal.text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            Button(onClick = { save() }, enabled = bmp != null && !saving) { Text(if (saving) tr("Menyimpan…","Saving…") else tr("Simpan","Save")) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp), Alignment.Center) {
            val b = bmp
            if (b != null) {
                val r = if (ratios[ratio].second == 0f) b.width.toFloat() / b.height else ratios[ratio].second
                Image(bitmap = b.asImageBitmap(), contentDescription = null,
                    modifier = Modifier.aspectRatio(r).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop, colorFilter = ColorFilter.colorMatrix(ComposeColorMatrix(cm)))
            } else if (failed) Text(tr("Gagal membuka foto","Failed to open photo"), color = pal.text)
            else CircularProgressIndicator()
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(tr("↻ Putar","↻ Rotate"), false, pal) {
                    bmp?.let { b ->
                        bmp = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true)
                    }
                }
                ratios.forEachIndexed { i, r -> Pill(r.first, i == ratio, pal) { ratio = i } }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filters.forEachIndexed { i, n -> Pill(n, i == filter, pal) { filter = i } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Terang","Brightness"), color = pal.text, fontSize = 12.sp, modifier = Modifier.width(60.dp))
                Slider(bright, { bright = it }, valueRange = -0.4f..0.4f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Kontras","Contrast"), color = pal.text, fontSize = 12.sp, modifier = Modifier.width(60.dp))
                Slider(contrast, { contrast = it }, valueRange = 0.6f..1.5f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Warna","Color"), color = pal.text, fontSize = 12.sp, modifier = Modifier.width(60.dp))
                Slider(sat, { sat = it }, valueRange = 0f..2f)
            }
        }
    }
}
