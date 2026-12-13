package com.mypicture.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas as ACanvas
import android.graphics.ColorMatrix as AColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect as ARect
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Satu langkah riwayat edit. Bitmap dipakai bersama (tidak disalin) kalau hanya slider/filter yang berubah. */
data class Snap(val bmp: Bitmap, val b: Float = 0f, val c: Float = 1f, val s: Float = 1f, val f: Int = 0)

private enum class Tool { NONE, CROP, FILTER, ADJUST }

private fun updateCrop(c: Rect, h: Int, pos: Offset, drag: Offset, ox: Float, oy: Float,
                       sc: Float, bw: Float, bh: Float, ratio: Float): Rect {
    val px = ((pos.x - ox) / sc).coerceIn(0f, bw)
    val py = ((pos.y - oy) / sc).coerceIn(0f, bh)
    val minS = 70f / sc
    if (h == 9) { // geser seluruh kotak
        val w = c.width
        val hh = c.height
        val l = (c.left + drag.x / sc).coerceIn(0f, max(0f, bw - w))
        val t = (c.top + drag.y / sc).coerceIn(0f, max(0f, bh - hh))
        return Rect(l, t, l + w, t + hh)
    }
    if (ratio > 0f) { // sudut dengan rasio terkunci
        val ax = if (h == 1 || h == 3) c.right else c.left
        val ay = if (h == 1 || h == 2) c.bottom else c.top
        val dirX = if (h == 1 || h == 3) -1f else 1f
        val dirY = if (h == 1 || h == 2) -1f else 1f
        val maxW = min(if (dirX > 0) bw - ax else ax, (if (dirY > 0) bh - ay else ay) * ratio)
        val w = max((px - ax) * dirX, (py - ay) * dirY * ratio)
            .coerceAtLeast(max(minS, minS * ratio)).coerceAtMost(max(maxW, 1f))
        val hg = w / ratio
        val l = if (dirX > 0) ax else ax - w
        val t = if (dirY > 0) ay else ay - hg
        return Rect(l, t, l + w, t + hg)
    }
    var l = c.left
    var t = c.top
    var r = c.right
    var b = c.bottom
    when (h) {
        1 -> { l = px.coerceAtMost(r - minS); t = py.coerceAtMost(b - minS) }
        2 -> { r = px.coerceAtLeast(l + minS); t = py.coerceAtMost(b - minS) }
        3 -> { l = px.coerceAtMost(r - minS); b = py.coerceAtLeast(t + minS) }
        4 -> { r = px.coerceAtLeast(l + minS); b = py.coerceAtLeast(t + minS) }
        5 -> l = px.coerceAtMost(r - minS)
        6 -> t = py.coerceAtMost(b - minS)
        7 -> r = px.coerceAtLeast(l + minS)
        8 -> b = py.coerceAtLeast(t + minS)
    }
    return Rect(l, t, r, b)
}

@Composable
private fun CropOverlay(bw: Float, bh: Float, crop: Rect, ratio: Float, boxSize: IntSize, onChange: (Rect) -> Unit) {
    if (boxSize.width == 0 || boxSize.height == 0) return
    val scale = min(boxSize.width / bw, boxSize.height / bh)
    val ox = (boxSize.width - bw * scale) / 2f
    val oy = (boxSize.height - bh * scale) / 2f
    val thr = with(LocalDensity.current) { 34.dp.toPx() }
    val cropNow by rememberUpdatedState(crop)
    val onChangeNow by rememberUpdatedState(onChange)
    Canvas(Modifier.fillMaxSize().pointerInput(bw, bh, boxSize, ratio) {
        var handle = 0
        detectDragGestures(
            onDragStart = { p ->
                val c = cropNow
                val l = ox + c.left * scale
                val t = oy + c.top * scale
                val r = ox + c.right * scale
                val b = oy + c.bottom * scale
                fun near(x: Float, y: Float) = (p.x - x) * (p.x - x) + (p.y - y) * (p.y - y) < thr * thr
                handle = when {
                    near(l, t) -> 1
                    near(r, t) -> 2
                    near(l, b) -> 3
                    near(r, b) -> 4
                    ratio == 0f && abs(p.x - l) < thr && p.y in t..b -> 5
                    ratio == 0f && abs(p.y - t) < thr && p.x in l..r -> 6
                    ratio == 0f && abs(p.x - r) < thr && p.y in t..b -> 7
                    ratio == 0f && abs(p.y - b) < thr && p.x in l..r -> 8
                    p.x in l..r && p.y in t..b -> 9
                    else -> 0
                }
            },
            onDragEnd = { handle = 0 },
            onDragCancel = { handle = 0 },
            onDrag = { change, drag ->
                change.consume()
                if (handle != 0) onChangeNow(updateCrop(cropNow, handle, change.position, drag, ox, oy, scale, bw, bh, ratio))
            })
    }) {
        val l = ox + crop.left * scale
        val t = oy + crop.top * scale
        val r = ox + crop.right * scale
        val b = oy + crop.bottom * scale
        val dim = Color(0x99000000)
        drawRect(dim, Offset.Zero, Size(size.width, t))
        drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
        drawRect(dim, Offset(0f, t), Size(l, b - t))
        drawRect(dim, Offset(r, t), Size(size.width - r, b - t))
        drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(2f))
        for (i in 1..2) {
            val gx = l + (r - l) * i / 3f
            val gy = t + (b - t) * i / 3f
            drawLine(Color.White.copy(alpha = .35f), Offset(gx, t), Offset(gx, b), 1f)
            drawLine(Color.White.copy(alpha = .35f), Offset(l, gy), Offset(r, gy), 1f)
        }
        val len = 26.dp.toPx()
        val sw = 5.dp.toPx()
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(Color.White, Offset(x - sw / 2 * dx, y), Offset(x + len * dx, y), sw)
            drawLine(Color.White, Offset(x, y - sw / 2 * dy), Offset(x, y + len * dy), sw)
        }
        corner(l, t, 1f, 1f); corner(r, t, -1f, 1f); corner(l, b, 1f, -1f); corner(r, b, -1f, -1f)
        if (ratio == 0f) {
            val half = len / 2
            val mx = (l + r) / 2
            val my = (t + b) / 2
            drawLine(Color.White, Offset(mx - half, t), Offset(mx + half, t), sw)
            drawLine(Color.White, Offset(mx - half, b), Offset(mx + half, b), sw)
            drawLine(Color.White, Offset(l, my - half), Offset(l, my + half), sw)
            drawLine(Color.White, Offset(r, my - half), Offset(r, my + half), sw)
        }
    }
}

@Composable
private fun ToolBtn(icon: ImageVector, label: String, active: Boolean, pal: Pal, flip90: Boolean = false, onClick: () -> Unit) {
    val col = if (active) pal.accent else pal.text.copy(alpha = .85f)
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
        .background(if (active) pal.accent.copy(alpha = .14f) else Color.Transparent)
        .widthIn(min = 64.dp).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = col, modifier = Modifier.size(24.dp).graphicsLayer(rotationZ = if (flip90) 90f else 0f))
        Text(label, color = col, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
fun Editor(m: Media, pal: Pal, sameFolder: Boolean = false, onClose: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hist = remember { mutableStateListOf<Snap>() }
    var idx by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf<Snap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(Tool.NONE) }
    var crop by remember { mutableStateOf(Rect.Zero) }
    var ratioIdx by remember { mutableIntStateOf(0) }
    var ratio by remember { mutableFloatStateOf(0f) }
    var customOpen by remember { mutableStateOf(false) }
    var discardOpen by remember { mutableStateOf(false) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val cur = hist.getOrNull(idx)
    val shown = draft ?: cur
    val filters = listOf(tr("Asli", "Original"), tr("Hitam Putih", "B&W"), "Sepia", tr("Hangat", "Warm"), tr("Dingin", "Cool"))
    val ratioNames = listOf(tr("Bebas", "Free"), tr("Asli", "Original"), "1:1", "4:3", "3:4", "16:9", "9:16", tr("Kustom", "Custom"))
    val fixed = listOf(1f, 4f / 3f, 3f / 4f, 16f / 9f, 9f / 16f)

    fun requestClose() { if (idx > 0 || draft != null) discardOpen = true else onClose() }
    BackHandler { if (tool != Tool.NONE) tool = Tool.NONE else requestClose() }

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
        if (r == null) failed = true else { hist.clear(); hist.add(Snap(r)); idx = 0 }
    }
    // bitmap berubah (potong/putar/cermin/undo) -> kotak potong kembali penuh
    LaunchedEffect(cur?.bmp) {
        cur?.bmp?.let { crop = Rect(0f, 0f, it.width.toFloat(), it.height.toFloat()); ratio = 0f; ratioIdx = 0 }
    }

    fun push(s: Snap) {
        while (hist.size > idx + 1) hist.removeAt(hist.lastIndex)
        hist.add(s)
        if (hist.size > 5) hist.removeAt(0)
        idx = hist.lastIndex
        draft = null
    }
    fun transform(op: Matrix.() -> Unit) {
        val s = cur ?: return
        runCatching {
            val nb = Bitmap.createBitmap(s.bmp, 0, 0, s.bmp.width, s.bmp.height, Matrix().apply(op), true)
            push(s.copy(bmp = nb))
        }.onFailure { Toast.makeText(ctx, tr("Memori tidak cukup", "Not enough memory"), Toast.LENGTH_SHORT).show() }
    }
    fun setRatio(i: Int, r: Float) {
        ratioIdx = i
        ratio = r
        val b = cur?.bmp ?: return
        val bw = b.width.toFloat()
        val bh = b.height.toFloat()
        if (r > 0f) {
            val w: Float
            val h: Float
            if (bw / bh > r) { h = bh; w = h * r } else { w = bw; h = w / r }
            val l = (bw - w) / 2
            val t = (bh - h) / 2
            crop = Rect(l, t, l + w, t + h)
        }
    }
    fun applyCrop() {
        val s = cur ?: return
        val b = s.bmp
        val l = crop.left.roundToInt().coerceIn(0, b.width - 1)
        val t = crop.top.roundToInt().coerceIn(0, b.height - 1)
        val w = crop.width.roundToInt().coerceIn(1, b.width - l)
        val h = crop.height.roundToInt().coerceIn(1, b.height - t)
        runCatching { push(s.copy(bmp = Bitmap.createBitmap(b, l, t, w, h))) }
            .onFailure { Toast.makeText(ctx, tr("Memori tidak cukup", "Not enough memory"), Toast.LENGTH_SHORT).show() }
        tool = Tool.NONE
    }
    fun save() {
        val s = shown ?: return
        val b = s.bmp
        val cr = if (tool == Tool.CROP) crop else null
        saving = true
        scope.launch(Dispatchers.IO) {
            var inOriginal = false
            val ok = runCatching {
                val l = (cr?.left ?: 0f).roundToInt().coerceIn(0, b.width - 1)
                val t = (cr?.top ?: 0f).roundToInt().coerceIn(0, b.height - 1)
                val cw = (cr?.width ?: b.width.toFloat()).roundToInt().coerceIn(1, b.width - l)
                val ch = (cr?.height ?: b.height.toFloat()).roundToInt().coerceIn(1, b.height - t)
                val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
                val paint = Paint().apply {
                    colorFilter = ColorMatrixColorFilter(AColorMatrix(buildMatrix(s.b, s.c, s.s, s.f)))
                }
                ACanvas(out).drawBitmap(b, ARect(l, t, l + cw, t + ch), ARect(0, 0, cw, ch), paint)
                val base = m.name.substringBeforeLast('.').ifBlank { "MyPicture" }
                var done = false
                // 1) Izin "Akses semua file" aktif: tulis langsung ke folder asli (folder apa pun)
                if (sameFolder && Environment.isExternalStorageManager()) {
                    done = runCatching {
                        val path = ctx.contentResolver.query(m.uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        val dir = path?.let { File(it).parentFile }
                        if (dir == null || !dir.isDirectory) error("folder asli tidak ditemukan")
                        var f = File(dir, base + "_edit.jpg")
                        var n = 2
                        while (f.exists()) { f = File(dir, base + "_edit_" + n + ".jpg"); n++ }
                        try {
                            f.outputStream().use { os -> out.compress(Bitmap.CompressFormat.JPEG, 95, os) }
                        } catch (e: Exception) { f.delete(); throw e }
                        MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf("image/jpeg"), null)
                    }.isSuccess
                    if (done) inOriginal = true
                }
                // 2) Tanpa izin itu: folder asli lewat MediaStore (hanya DCIM/Pictures), lalu folder MyPicture
                if (!done) {
                    fun insertAt(dir: String, name: String) = runCatching {
                        val cv = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, name)
                            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                            put(MediaStore.Images.Media.RELATIVE_PATH, dir)
                        }
                        ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                    }.getOrNull()
                    val origDir = if (sameFolder) m.rel.takeIf { it.isNotBlank() } else null
                    val inOrig = origDir?.let { insertAt(it, base + "_edit.jpg") }
                    inOriginal = inOrig != null
                    val u = (inOrig ?: insertAt(Environment.DIRECTORY_PICTURES + "/MyPicture",
                        "MyPicture_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"))!!
                    ctx.contentResolver.openOutputStream(u)!!.use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                }
            }.isSuccess
            withContext(Dispatchers.Main) {
                saving = false
                Toast.makeText(ctx, if (ok && inOriginal) tr("Tersimpan sebagai salinan di folder yang sama dengan foto asli", "Saved as a copy in the original photo's folder")
                else if (ok) tr("Tersimpan sebagai salinan di album MyPicture", "Saved as a copy in the MyPicture album")
                else tr("Gagal menyimpan", "Save failed"), Toast.LENGTH_SHORT).show()
                if (ok) onSaved()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(pal.bg).blockTouches().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { requestClose() }) { Icon(Icons.Rounded.Close, tr("Tutup", "Close"), tint = pal.text) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { draft = null; if (idx > 0) idx-- }, enabled = idx > 0) {
                Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = pal.text.copy(alpha = if (idx > 0) 1f else .3f))
            }
            IconButton(onClick = { draft = null; if (idx < hist.lastIndex) idx++ }, enabled = idx < hist.lastIndex) {
                Icon(Icons.AutoMirrored.Rounded.Redo, "Redo", tint = pal.text.copy(alpha = if (idx < hist.lastIndex) 1f else .3f))
            }
            Spacer(Modifier.width(4.dp))
            SaveButton(pal, saving, cur != null && !saving) { save() }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp).onSizeChanged { boxSize = it }, Alignment.Center) {
            val s = shown
            if (s != null) {
                val cm = remember(s.b, s.c, s.s, s.f) { buildMatrix(s.b, s.c, s.s, s.f) }
                val img = remember(s.bmp) { s.bmp.asImageBitmap() }
                Image(bitmap = img, contentDescription = null, contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.colorMatrix(ComposeColorMatrix(cm)), modifier = Modifier.fillMaxSize())
                if (tool == Tool.CROP) CropOverlay(s.bmp.width.toFloat(), s.bmp.height.toFloat(), crop, ratio, boxSize) { crop = it }
            } else if (failed) Text(tr("Gagal membuka foto", "Failed to open photo"), color = pal.text)
            else CircularProgressIndicator()
        }
        when (tool) {
            Tool.CROP -> Column(Modifier.padding(vertical = 6.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ratioNames.forEachIndexed { i, n ->
                        Pill(n, i == ratioIdx, pal) {
                            val b = cur?.bmp
                            when (i) {
                                0 -> { ratioIdx = 0; ratio = 0f }
                                1 -> if (b != null) setRatio(1, b.width.toFloat() / b.height)
                                7 -> customOpen = true
                                else -> setRatio(i, fixed[i - 2])
                            }
                            Unit
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { tool = Tool.NONE }) { Text(tr("Batal", "Cancel")) }
                    Text(tr("Geser sudut / sisi kotak untuk mengatur ukuran", "Drag corners / edges to resize"),
                        color = pal.text.copy(alpha = .55f), fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterVertically))
                    FilledIconButton(onClick = { applyCrop() }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.Check, tr("Terapkan", "Apply"))
                    }
                }
            }
            Tool.FILTER -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filters.forEachIndexed { i, n -> Pill(n, i == (shown?.f ?: 0), pal) { cur?.let { push(it.copy(f = i)) } } }
            }
            Tool.ADJUST -> Column(Modifier.padding(horizontal = 16.dp)) {
                val s = shown
                val sliderCol = SliderDefaults.colors(thumbColor = pal.accent, activeTrackColor = pal.accent,
                    inactiveTrackColor = pal.text.copy(alpha = .2f))
                if (s != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Terang", "Brightness"), color = pal.text, fontSize = 12.sp, modifier = Modifier.width(70.dp))
                        Slider(s.b, { draft = (draft ?: cur)?.copy(b = it) }, valueRange = -0.4f..0.4f, colors = sliderCol,
                            onValueChangeFinished = { draft?.let { push(it) } })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Kontras", "Contrast"), color = pal.text, fontSize = 12.sp, modifier = Modifier.width(70.dp))
                        Slider(s.c, { draft = (draft ?: cur)?.copy(c = it) }, valueRange = 0.6f..1.5f, colors = sliderCol,
                            onValueChangeFinished = { draft?.let { push(it) } })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Warna", "Color"), color = pal.text, fontSize = 12.sp, modifier = Modifier.width(70.dp))
                        Slider(s.s, { draft = (draft ?: cur)?.copy(s = it) }, valueRange = 0f..2f, colors = sliderCol,
                            onValueChangeFinished = { draft?.let { push(it) } })
                    }
                }
            }
            Tool.NONE -> {}
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            ToolBtn(Icons.Rounded.Crop, tr("Potong", "Crop"), tool == Tool.CROP, pal) { tool = if (tool == Tool.CROP) Tool.NONE else Tool.CROP }
            ToolBtn(Icons.Rounded.RotateLeft, tr("Putar kiri", "Rotate L"), false, pal) { transform { postRotate(-90f) } }
            ToolBtn(Icons.Rounded.RotateRight, tr("Putar kanan", "Rotate R"), false, pal) { transform { postRotate(90f) } }
            ToolBtn(Icons.Rounded.Flip, tr("Cermin ↔", "Mirror ↔"), false, pal) { transform { postScale(-1f, 1f) } }
            ToolBtn(Icons.Rounded.Flip, tr("Cermin ↕", "Mirror ↕"), false, pal, flip90 = true) { transform { postScale(1f, -1f) } }
            ToolBtn(Icons.Rounded.Palette, "Filter", tool == Tool.FILTER, pal) { tool = if (tool == Tool.FILTER) Tool.NONE else Tool.FILTER }
            ToolBtn(Icons.Rounded.Tune, tr("Atur", "Adjust"), tool == Tool.ADJUST, pal) { tool = if (tool == Tool.ADJUST) Tool.NONE else Tool.ADJUST }
        }
    }

    if (discardOpen) AppDialog({ discardOpen = false }, tr("Buang perubahan?", "Discard changes?"),
        content = {
            Text(tr("Perubahan yang belum disimpan akan hilang.", "Unsaved changes will be lost."),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), fontSize = 14.sp)
        },
        actions = {
            DialogAction(tr("Lanjut mengedit", "Keep editing"), MaterialTheme.colorScheme.onSurface.copy(alpha = .7f)) { discardOpen = false }
            DialogAction(tr("Buang", "Discard"), Color(0xFFFF6B6B), bold = true) { discardOpen = false; onClose() }
        })

    if (customOpen) {
        var cw by remember { mutableStateOf("5") }
        var ch by remember { mutableStateOf("7") }
        AppDialog({ customOpen = false }, tr("Rasio kustom", "Custom ratio"),
            content = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(cw, { cw = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = { Text(tr("Lebar", "Width")) }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Text(":", fontWeight = FontWeight.Bold)
                    OutlinedTextField(ch, { ch = it.filter { c -> c.isDigit() || c == '.' } }, singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = { Text(tr("Tinggi", "Height")) }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            },
            actions = {
                DialogAction(tr("Batal", "Cancel"), MaterialTheme.colorScheme.onSurface.copy(alpha = .7f)) { customOpen = false }
                DialogAction("OK", bold = true) {
                    val a = cw.toFloatOrNull()
                    val b = ch.toFloatOrNull()
                    if (a != null && b != null && a > 0f && b > 0f) { setRatio(7, a / b); customOpen = false }
                }
            })
    }
}
