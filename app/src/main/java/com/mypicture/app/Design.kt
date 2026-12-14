package com.mypicture.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun cleanAlbumName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "").trim()

/** Dialog sederhana & ringan: kartu kecil, judul, isi, tombol teks di kanan bawah. */
@Composable
fun AppDialog(onDismiss: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit,
              actions: @Composable RowScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val a by animateFloatAsState(if (shown) 1f else 0f, tween(160), label = "dlg")
        Box(Modifier.fillMaxWidth().padding(horizontal = 36.dp), Alignment.Center) {
            Column(Modifier.widthIn(max = 330.dp).fillMaxWidth()
                .graphicsLayer { val s = .94f + .06f * a; scaleX = s; scaleY = s; alpha = a }
                .clip(RoundedCornerShape(20.dp)).background(cs.surface)
                .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 6.dp)) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.fillMaxWidth().padding(end = 8.dp)) { content() }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) { actions() }
            }
        }
    }
}

@Composable
fun DialogAction(text: String, tint: Color = MaterialTheme.colorScheme.primary, bold: Boolean = false, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(text, color = tint, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, fontSize = 13.sp, color = cs.onSurface.copy(alpha = .55f), modifier = Modifier.width(78.dp))
        Text(value, fontSize = 13.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
    }
}

@Composable
fun InfoDialog(m: Media, onDismiss: () -> Unit) {
    val ext = m.name.substringAfterLast('.', "").uppercase().ifEmpty { m.mime.substringAfter('/').uppercase() }
    val res = if (m.w > 0 && m.h > 0) "${m.w} × ${m.h}" +
        (if (!m.video) " (%.1f MP)".format(m.w.toDouble() * m.h / 1_000_000.0) else "") else "-"
    val date = SimpleDateFormat("d MMM yyyy, HH:mm", if (Lang.en) Locale.ENGLISH else Locale("id", "ID")).format(Date(m.date))
    AppDialog(onDismiss, "Info",
        content = {
            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                InfoRow(tr("Nama", "Name"), m.name)
                InfoRow("Format", ext)
                InfoRow(tr("Resolusi", "Resolution"), res)
                InfoRow(tr("Ukuran", "Size"), fmtSize(m.size))
                if (m.video && m.dur > 0) InfoRow(tr("Durasi", "Duration"), fmtDur(m.dur))
                InfoRow("Album", m.album)
                InfoRow(tr("Tanggal", "Date"), date)
            }
        },
        actions = { DialogAction(tr("Tutup", "Close"), bold = true, onClick = onDismiss) })
}

@Composable
fun MoveDialog(albums: List<String>, pal: Pal, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var newName by remember { mutableStateOf("") }
    val clean = cleanAlbumName(newName)
    AppDialog(onDismiss, tr("Pindahkan ke album", "Move to album"),
        content = {
            OutlinedTextField(newName, { newName = it }, singleLine = true, shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(tr("Album baru", "New album")) },
                trailingIcon = {
                    if (clean.isNotEmpty()) IconButton(onClick = { onPick(clean) }) {
                        Icon(Icons.Rounded.Check, tr("Buat & pindahkan", "Create & move"), tint = pal.accent)
                    }
                })
            Spacer(Modifier.height(4.dp))
            Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                albums.forEach { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(a) }
                        .padding(horizontal = 6.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, null, tint = pal.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(a, color = pal.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        actions = { DialogAction(tr("Batal", "Cancel"), MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), onClick = onDismiss) })
}

@Composable
fun RenameDialog(m: Media, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(m.name.substringBeforeLast('.')) }
    AppDialog(onDismiss, tr("Ubah nama", "Rename"),
        content = {
            OutlinedTextField(name, { name = it }, singleLine = true, shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth())
        },
        actions = {
            DialogAction(tr("Batal", "Cancel"), MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), onClick = onDismiss)
            DialogAction(tr("Simpan", "Save"), bold = true, onClick = { onConfirm(name) })
        })
}

/** Tombol Simpan di editor: pill gradasi dengan cahaya lembut dan efek membal saat ditekan. */
@Composable
fun SaveButton(pal: Pal, saving: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val on = if (pal.dark) Color.Black else Color.White
    val a by animateFloatAsState(if (enabled) 1f else .4f, label = "saveA")
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) .92f else 1f, spring(dampingRatio = .5f, stiffness = 400f), label = "saveS")
    Row(Modifier.graphicsLayer { scaleX = sc; scaleY = sc; alpha = a }
        .shadow(if (enabled) 10.dp else 0.dp, shape, ambientColor = pal.accent, spotColor = pal.accent)
        .clip(shape)
        .background(Brush.horizontalGradient(listOf(pal.accent, lerp(pal.accent, Color.White, .4f))))
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (saving) CircularProgressIndicator(Modifier.size(16.dp), color = on, strokeWidth = 2.dp)
        else Icon(Icons.Rounded.Check, null, tint = on, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (saving) tr("Menyimpan…", "Saving…") else tr("Simpan", "Save"),
            color = on, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

/**
 * Menu bawah melayang bergaya 3D minimalis: badan menu punya cahaya dari atas (atas lebih terang, bawah lebih gelap),
 * tepi berkilau di atas, bayangan berlapis supaya terlihat mengambang, dan tombol aktif timbul seperti tombol sungguhan
 * yang ikut "tenggelam" saat ditekan.
 */
@Composable
fun FloatingNav(page: Int, pal: Pal, modifier: Modifier, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    val base by animateColorAsState(lerp(pal.surface, pal.accent, if (pal.dark) .14f else .16f), label = "navbg0")
    val top = lerp(base, Color.White, if (pal.dark) .10f else .55f)
    val bottom = lerp(base, Color.Black, if (pal.dark) .24f else .10f)
    val rim = Brush.verticalGradient(listOf(
        Color.White.copy(alpha = if (pal.dark) .38f else .95f),
        pal.accent.copy(alpha = .22f),
        Color.Black.copy(alpha = if (pal.dark) .50f else .16f)))
    Row(modifier
        .shadow(24.dp, shape, ambientColor = pal.accent.copy(alpha = .55f),
            spotColor = if (pal.dark) Color.Black else lerp(pal.accent, Color.Black, .55f))
        .clip(shape)
        .background(Brush.verticalGradient(listOf(top, base, bottom)))
        .drawBehind {
            // kilau lembut di separuh atas, seperti permukaan yang menangkap cahaya
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (pal.dark) .10f else .30f), Color.Transparent),
                endY = size.height * .55f))
        }
        .border(1.2.dp, rim, shape).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        NavItem(IconPhotoOff, IconPhotoOn, tr("Foto", "Photos"), page == 0, pal) { onSelect(0) }
        NavItem(IconAlbumOff, IconAlbumOn, "Album", page == 1, pal) { onSelect(1) }
    }
}

@Composable
private fun NavItem(off: ImageVector, on: ImageVector, label: String, sel: Boolean, pal: Pal, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val a by animateFloatAsState(if (sel) 1f else 0f, tween(220), label = "navsel")
    val elev by animateDpAsState(if (sel && !pressed) 9.dp else if (sel) 3.dp else 0.dp, label = "navelev")
    val press by animateFloatAsState(if (pressed) .93f else 1f, spring(dampingRatio = .5f, stiffness = 500f), label = "navpress")
    // teks/ikon di atas tombol aktif: pilih gelap atau putih mana yang kontrasnya lebih tinggi terhadap warna aksen
    val onAccent = if (pal.accent.luminance() > .19f) Color(0xFF0B1220) else Color.White
    val fg by animateColorAsState(if (sel) onAccent else pal.text.copy(alpha = .7f), label = "navfg")
    val sc by animateFloatAsState(if (sel) 1.12f else 1f, spring(dampingRatio = .4f, stiffness = 350f), label = "navsc")
    val shape = RoundedCornerShape(24.dp)
    val lit = lerp(pal.accent, Color.White, .30f)
    val shade = lerp(pal.accent, Color.Black, .22f)
    Row(Modifier.graphicsLayer(scaleX = press, scaleY = press)
        .shadow(elev, shape, clip = false, ambientColor = pal.accent, spotColor = pal.accent)
        .clip(shape)
        .drawBehind {
            if (a > 0f) {
                drawRect(Brush.verticalGradient(listOf(lit, pal.accent, shade)), alpha = a)
                // kilau di atas tombol dan garis terang tipis di tepi atas
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .28f), Color.Transparent), endY = size.height * .5f),
                    alpha = a)
                drawLine(Color.White.copy(alpha = .55f * a), Offset(size.height * .35f, 1.2f),
                    Offset(size.width - size.height * .35f, 1.2f), 1.6f)
            }
        }
        .clickable(interactionSource = src, indication = null, onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 10.dp).animateContentSize(),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (sel) on else off, label, tint = fg,
            modifier = Modifier.size(22.dp).graphicsLayer { scaleX = sc; scaleY = sc })
        if (sel) {
            Spacer(Modifier.width(8.dp))
            Text(label, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

/** Menahan sentuhan supaya tidak tembus ke layar di belakangnya. */
fun Modifier.blockTouches(): Modifier = composed {
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
}

/** Layar saat izin foto belum diberikan; ada jalan pintas ke pengaturan kalau izin sudah ditolak permanen. */
@Composable
fun PermissionNeeded(pal: Pal, onGrant: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Lock, null, tint = pal.accent.copy(alpha = .8f), modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(tr("Izin akses foto diperlukan.", "Photo access is required."),
            color = pal.text.copy(alpha = .8f), textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onGrant) { Text(tr("Beri izin", "Grant permission")) }
        TextButton(onClick = {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", ctx.packageName, null)))
            }
        }) { Text(tr("Buka pengaturan aplikasi", "Open app settings"), color = pal.accent) }
        Spacer(Modifier.height(4.dp))
        Text(tr("Kalau tombol di atas tidak memunculkan dialog, izinkan lewat pengaturan aplikasi.",
            "If the button shows no dialog, allow it in app settings."),
            color = pal.text.copy(alpha = .5f), fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

// ---- Ikon menu bawah buatan sendiri: bingkai foto (Foto) dan tumpukan bingkai (Album) ----
private const val PHOTO_FRAME = "M7 4H17a4 4 0 0 1 4 4V16a4 4 0 0 1 -4 4H7a4 4 0 0 1 -4 -4V8a4 4 0 0 1 4 -4Z"
private val PHOTO_REST = listOf("M6 17L10.5 12L13.5 15L16 12.5L19 17", "M14.9 8.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0")
private const val ALBUM_FRAME = "M6.5 8.5H17.5a3.5 3.5 0 0 1 3.5 3.5V17.5a3.5 3.5 0 0 1 -3.5 3.5H6.5a3.5 3.5 0 0 1 -3.5 -3.5V12a3.5 3.5 0 0 1 3.5 -3.5Z"
private val ALBUM_REST = listOf("M6 3.2H18M4.5 5.8H19.5", "M6.5 17.5L10 14L13 16.5L15.2 14.5L17.5 17.5")

private fun lineIcon(name: String, on: Boolean, frame: String, rest: List<String>): ImageVector {
    val w = if (on) 1.9f else 1.7f
    return ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        if (on) addPath(PathParser().parsePathString(frame).toNodes(), fill = SolidColor(Color.Black), fillAlpha = .22f)
        for (d in listOf(frame) + rest) {
            addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = w,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
    }.build()
}

private val IconPhotoOff: ImageVector by lazy { lineIcon("photoOff", false, PHOTO_FRAME, PHOTO_REST) }
private val IconPhotoOn: ImageVector by lazy { lineIcon("photoOn", true, PHOTO_FRAME, PHOTO_REST) }
private val IconAlbumOff: ImageVector by lazy { lineIcon("albumOff", false, ALBUM_FRAME, ALBUM_REST) }
private val IconAlbumOn: ImageVector by lazy { lineIcon("albumOn", true, ALBUM_FRAME, ALBUM_REST) }
