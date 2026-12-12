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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
                 val mime: String = "", val dur: Long = 0)

class Pal(val dark: Boolean, val bg: Color, val surface: Color, val accent: Color, val text: Color)

val THEMES = listOf(
    "Gelap" to Pal(true, Color(0xFF0E0E10), Color(0xFF1A1A1E), Color(0xFF8AB4F8), Color(0xFFE8E8EA)),
    "Biru Neon Gelap" to Pal(true, Color(0xFF0A1020), Color(0xFF121B33), Color(0xFF38BDF8), Color(0xFFDCE8F5)),
    "Biru Langit Lembut" to Pal(false, Color(0xFFEAF4FD), Color(0xFFD6E9F8), Color(0xFF4A9BD9), Color(0xFF1B2B3A)),
    "Putih" to Pal(false, Color.White, Color(0xFFF2F2F2), Color(0xFF1A73E8), Color(0xFF202124)),
)

fun Modifier.pressScale(onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.93f else 1f, label = "press")
    this.graphicsLayer(scaleX = sc, scaleY = sc)
        .clickable(interactionSource = src, indication = LocalIndication.current, onClick = onClick)
}

val LocalLoader = staticCompositionLocalOf<ImageLoader> { error("no loader") }
private val idLocale = Locale("id", "ID")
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
        MediaStore.MediaColumns.DURATION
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
            out += Media(id, ContentUris.withAppendedId(base, id), q.getString(1) ?: "", q.getString(2) ?: "Lainnya",
                date, video, q.getLong(6), q.getInt(7), q.getInt(8), q.getString(9) ?: "", q.getLong(10))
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
    sb.append("Nama: ${m.name}\n")
    sb.append("Jenis: ${if (m.video) "Video" else "Foto"}\n")
    sb.append("Format: $ext" + (if (m.mime.isNotEmpty()) " (${m.mime})" else "") + "\n")
    sb.append("Resolusi: $res\n")
    sb.append("Ukuran: ${fmtSize(m.size)}\n")
    if (m.video && m.dur > 0) sb.append("Durasi: ${fmtDur(m.dur)}\n")
    sb.append("Album: ${m.album}\n")
    sb.append("Tanggal: " + SimpleDateFormat("d MMMM yyyy, HH:mm", idLocale).format(Date(m.date)))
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
    var name = uri.lastPathSegment ?: "Berkas"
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
    return Media(uri.hashCode().toLong(), uri, name, "Dibuka dari aplikasi lain", System.currentTimeMillis(),
        mime.startsWith("video/"), size, 0, 0, mime, 0)
}

class MainActivity : ComponentActivity() {
    private val incoming = mutableStateOf<Intent?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) incoming.value = intent
        setContent { App(incoming.value) { incoming.value = null } }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming.value = intent
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(incoming: Intent?, onConsumed: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("mypicture", 0) }
    var themeIdx by remember { mutableIntStateOf(prefs.getInt("theme", 0)) }
    val pal = THEMES[themeIdx].second
    val perms = if (Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    fun has() = perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(has()) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = has() }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(perms) }

    var reload by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(emptyList<Media>()) }
    LaunchedEffect(granted, reload) { if (granted) items = withContext(Dispatchers.IO) { loadMedia(ctx) } }

    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var album by remember { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Media?>(null) }
    var ext by remember { mutableStateOf<Media?>(null) }
    LaunchedEffect(incoming) {
        val uri = incoming?.data
        if (incoming != null && incoming.action == Intent.ACTION_VIEW && uri != null) {
            ext = withContext(Dispatchers.IO) { resolveExternal(ctx, uri, incoming.type) }
            onConsumed()
        }
    }
    var menu by remember { mutableStateOf(false) }

    val loader = remember { ImageLoader.Builder(ctx).components { add(VideoFrameDecoder.Factory()) }.crossfade(true).build() }
    val q = query.trim().lowercase()
    val filtered = remember(items, q) {
        if (q.isEmpty()) items else items.filter {
            it.name.lowercase().contains(q) || it.album.lowercase().contains(q) ||
                dayLabel(it.date).lowercase().contains(q) || isoDay(it.date).contains(q)
        }
    }
    val shown = if (tab == 1 && album != null) filtered.filter { it.album == album } else filtered

    val scheme = if (pal.dark) darkColorScheme(primary = pal.accent, background = pal.bg, surface = pal.surface,
        onBackground = pal.text, onSurface = pal.text)
    else lightColorScheme(primary = pal.accent, background = pal.bg, surface = pal.surface,
        onBackground = pal.text, onSurface = pal.text)

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalLoader provides loader) {
            Box(Modifier.fillMaxSize().background(pal.bg)) {
                Scaffold(
                    containerColor = pal.bg,
                    topBar = {
                        Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (tab == 1 && album != null)
                                    IconButton(onClick = { album = null }) { Icon(Icons.Default.ArrowBack, "Kembali") }
                                Text(if (tab == 1 && album != null) album!! else "MyPicture", fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold, color = pal.text, modifier = Modifier.weight(1f))
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.Palette, "Tema", tint = pal.accent) }
                                    DropdownMenu(menu, { menu = false }) {
                                        THEMES.forEachIndexed { i, t ->
                                            DropdownMenuItem(
                                                text = { Text(t.first + if (i == themeIdx) "  ✓" else "") },
                                                onClick = { themeIdx = i; prefs.edit().putInt("theme", i).apply(); menu = false })
                                        }
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = query, onValueChange = { query = it }, singleLine = true,
                                placeholder = { Text("Cari nama berkas, album, atau tanggal") },
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions.Default)
                        }
                    },
                    bottomBar = {
                        NavigationBar(containerColor = pal.surface) {
                            NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                                icon = { Icon(Icons.Default.Photo, null) }, label = { Text("Foto") })
                            NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                                icon = { Icon(Icons.Default.PhotoLibrary, null) }, label = { Text("Album") })
                        }
                    }
                ) { pad ->
                    Box(Modifier.padding(pad).fillMaxSize()) {
                        when {
                            !granted -> Center("Izin akses foto diperlukan.\nKetuk untuk memberi izin.") { permLauncher.launch(perms) }
                            shown.isEmpty() -> Center("Tidak ada foto atau video.") {}
                            tab == 0 || album != null -> PhotoGrid(shown, pal) { viewer = it }
                            else -> AlbumGrid(filtered, pal) { album = it }
                        }
                    }
                }
                var lastV by remember { mutableIntStateOf(0) }
                viewer?.let { lastV = it }
                AnimatedVisibility(viewer != null,
                    enter = fadeIn() + scaleIn(initialScale = 0.92f),
                    exit = fadeOut() + scaleOut(targetScale = 0.92f)) {
                    Viewer(shown, lastV, pal, onClose = { viewer = null }, onTrashed = { viewer = null; reload++ },
                        onEdit = { editing = it })
                }
                ext?.let { m ->
                    Viewer(listOf(m), 0, pal, onClose = { ext = null }, onTrashed = { ext = null; reload++ },
                        onEdit = { editing = it })
                }
                editing?.let { Editor(it, pal, onClose = { editing = null },
                    onSaved = { editing = null; viewer = null; ext = null; reload++ }) }
            }
        }
    }
}

@Composable
fun Center(msg: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxSize().clickable { onClick() }, Alignment.Center) {
        Text(msg, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .7f))
    }
}

@Composable
fun Thumb(m: Media, mod: Modifier) {
    val ctx = LocalContext.current
    Box(mod) {
        AsyncImage(ImageRequest.Builder(ctx).data(m.uri).size(300).build(), m.name,
            imageLoader = LocalLoader.current, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (m.video) Icon(Icons.Default.PlayCircle, null, tint = Color.White,
            modifier = Modifier.align(Alignment.Center).size(32.dp))
    }
}

@Composable
fun PhotoGrid(list: List<Media>, pal: Pal, onOpen: (Int) -> Unit) {
    val groups = remember(list) { list.withIndex().groupBy { dayLabel(it.value.date) } }
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        groups.forEach { (label, g) ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(label, color = pal.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
            }
            items(g, key = { it.value.id }) { iv ->
                Thumb(iv.value, Modifier.aspectRatio(1f).pressScale { onOpen(iv.index) })
            }
        }
    }
}

@Composable
fun AlbumGrid(list: List<Media>, pal: Pal, onOpen: (String) -> Unit) {
    val albums = remember(list) { list.groupBy { it.album }.entries.sortedBy { it.key.lowercase() } }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(albums, key = { it.key }) { (name, ms) ->
            Column(Modifier.pressScale { onOpen(name) }) {
                Thumb(ms.first(), Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(pal.surface))
                Text(name, color = pal.text, fontWeight = FontWeight.Medium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text("${ms.size} item", color = pal.text.copy(alpha = .6f), fontSize = 12.sp)
            }
        }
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
            Icon(Icons.Default.ArrowBack, "Kembali", tint = Color.White)
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000))
            .navigationBarsPadding().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconButton(onClick = {
                val i = Intent(Intent.ACTION_SEND).setType(if (cur.video) "video/*" else "image/*")
                    .putExtra(Intent.EXTRA_STREAM, cur.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(Intent.createChooser(i, "Bagikan"))
            }) { Icon(Icons.Default.Share, "Bagikan", tint = Color.White) }
            if (!cur.video) IconButton(onClick = { onEdit(cur) }) { Icon(Icons.Default.Edit, "Edit", tint = Color.White) }
            IconButton(onClick = { info = true }) { Icon(Icons.Default.Info, "Info", tint = Color.White) }
            IconButton(onClick = {
                val sender = MediaStore.createTrashRequest(ctx.contentResolver, listOf(cur.uri), true).intentSender
                trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }) { Icon(Icons.Default.Delete, "Hapus", tint = Color.White) }
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false },
        confirmButton = { TextButton(onClick = { info = false }) { Text("Tutup") } },
        title = { Text("Info") },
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
        if (m.video) Icon(Icons.Default.PlayCircle, null, tint = Color.White,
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
    val ratios = listOf("Asli" to 0f, "1:1" to 1f, "4:3" to 4f / 3f, "3:4" to 3f / 4f, "16:9" to 16f / 9f, "9:16" to 9f / 16f)
    val filters = listOf("Asli", "Hitam Putih", "Sepia", "Hangat", "Dingin")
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
                Toast.makeText(ctx, if (ok) "Tersimpan sebagai salinan di album MyPicture" else "Gagal menyimpan",
                    Toast.LENGTH_SHORT).show()
                if (ok) onSaved()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(pal.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Tutup", tint = pal.text) }
            Text("Edit", color = pal.text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            Button(onClick = { save() }, enabled = bmp != null && !saving) { Text(if (saving) "Menyimpan…" else "Simpan") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp), Alignment.Center) {
            val b = bmp
            if (b != null) {
                val r = if (ratios[ratio].second == 0f) b.width.toFloat() / b.height else ratios[ratio].second
                Image(bitmap = b.asImageBitmap(), contentDescription = null,
                    modifier = Modifier.aspectRatio(r).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop, colorFilter = ColorFilter.colorMatrix(ComposeColorMatrix(cm)))
            } else if (failed) Text("Gagal membuka foto", color = pal.text)
            else CircularProgressIndicator()
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("↻ Putar", false, pal) {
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
                Text("Terang", color = pal.text, fontSize = 12.sp, modifier = Modifier.width(60.dp))
                Slider(bright, { bright = it }, valueRange = -0.4f..0.4f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Kontras", color = pal.text, fontSize = 12.sp, modifier = Modifier.width(60.dp))
                Slider(contrast, { contrast = it }, valueRange = 0.6f..1.5f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Warna", color = pal.text, fontSize = 12.sp, modifier = Modifier.width(60.dp))
                Slider(sat, { sat = it }, valueRange = 0f..2f)
            }
        }
    }
}
