package com.mypicture.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.outlined.Photo as PhotoOutlined
import androidx.compose.material.icons.outlined.PhotoLibrary as PhotoLibraryOutlined
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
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

/** Kerangka dialog modern: kartu membulat, ikon bercahaya, muncul dengan animasi membal. */
@Composable
fun AppDialog(onDismiss: () -> Unit, icon: ImageVector, tint: Color, title: String,
              content: @Composable ColumnScope.() -> Unit, actions: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val a by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 380f), label = "dlg")
        val shape = RoundedCornerShape(28.dp)
        Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp), Alignment.Center) {
            Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()
                .graphicsLayer { val s = 0.88f + 0.12f * a; scaleX = s; scaleY = s; alpha = a.coerceIn(0f, 1f) }
                .shadow(24.dp, shape, ambientColor = tint, spotColor = tint)
                .clip(shape).background(cs.surface).border(1.dp, tint.copy(alpha = .35f), shape)
                .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(60.dp).clip(CircleShape).background(tint.copy(alpha = .16f))
                    .border(1.dp, tint.copy(alpha = .4f), CircleShape), Alignment.Center) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = cs.onSurface, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                content()
                Spacer(Modifier.height(16.dp))
                actions()
            }
        }
    }
}

@Composable
fun DialogButton(text: String, tint: Color, filled: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val fg = if (filled) (if (tint.luminance() > 0.5f) Color.Black else Color.White) else tint
    Box(modifier.height(46.dp).clip(shape)
        .background(if (filled) tint else tint.copy(alpha = .12f))
        .clickable(onClick = onClick), Alignment.Center) {
        Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

@Composable
private fun InfoRow(icon: ImageVector, label: String, value: String, tint: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = .14f)), Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun InfoDialog(m: Media, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ext = m.name.substringAfterLast('.', "").uppercase().ifEmpty { m.mime.substringAfter('/').uppercase() }
    val res = if (m.w > 0 && m.h > 0) "${m.w} × ${m.h} px" +
        (if (!m.video) " (%.1f MP)".format(m.w.toDouble() * m.h / 1_000_000.0) else "") else "-"
    val date = SimpleDateFormat("d MMMM yyyy, HH:mm", if (Lang.en) Locale.ENGLISH else Locale("id", "ID")).format(Date(m.date))
    AppDialog(onDismiss, Icons.Rounded.Info, cs.primary,
        if (m.video) tr("Detail video", "Video details") else tr("Detail foto", "Photo details"),
        content = {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                InfoRow(Icons.Rounded.Description, tr("Nama", "Name"), m.name, cs.primary)
                InfoRow(Icons.Rounded.Tag, tr("Format", "Format"), ext + (if (m.mime.isNotEmpty()) " (${m.mime})" else ""), cs.primary)
                InfoRow(Icons.Rounded.AspectRatio, tr("Resolusi", "Resolution"), res, cs.primary)
                InfoRow(Icons.Rounded.Storage, tr("Ukuran", "Size"), fmtSize(m.size), cs.primary)
                if (m.video && m.dur > 0) InfoRow(Icons.Rounded.Timer, tr("Durasi", "Duration"), fmtDur(m.dur), cs.primary)
                InfoRow(Icons.Rounded.Folder, "Album", m.album, cs.primary)
                InfoRow(Icons.Rounded.CalendarToday, tr("Tanggal", "Date"), date, cs.primary)
            }
        },
        actions = { DialogButton(text = tr("Tutup", "Close"), tint = cs.primary, filled = true, onClick = onDismiss) })
}

@Composable
fun MoveDialog(albums: List<String>, pal: Pal, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var newName by remember { mutableStateOf("") }
    val clean = cleanAlbumName(newName)
    AppDialog(onDismiss, Icons.Rounded.PhotoLibrary, pal.accent, tr("Pindahkan ke album", "Move to album"),
        content = {
            OutlinedTextField(newName, { newName = it }, singleLine = true, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                label = { Text(tr("Album baru", "New album")) },
                trailingIcon = {
                    if (clean.isNotEmpty()) IconButton(onClick = { onPick(clean) }) {
                        Icon(Icons.Rounded.Check, tr("Buat & pindahkan", "Create & move"), tint = pal.accent)
                    }
                })
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                albums.forEach { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(pal.accent.copy(alpha = .09f))
                        .clickable { onPick(a) }.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, null, tint = pal.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(a, color = pal.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.KeyboardArrowRight, null, tint = pal.text.copy(alpha = .5f))
                    }
                }
            }
        },
        actions = { DialogButton(text = tr("Batal", "Cancel"), tint = MaterialTheme.colorScheme.onSurface, filled = false, onClick = onDismiss) })
}

@Composable
fun RenameDialog(m: Media, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(m.name.substringBeforeLast('.')) }
    val cs = MaterialTheme.colorScheme
    AppDialog(onDismiss, Icons.Rounded.Edit, cs.primary, tr("Ubah nama", "Rename"),
        content = {
            OutlinedTextField(name, { name = it }, singleLine = true, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth())
        },
        actions = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogButton(text = tr("Batal", "Cancel"), tint = cs.onSurface, filled = false,
                    modifier = Modifier.weight(1f), onClick = onDismiss)
                DialogButton(text = tr("Simpan", "Save"), tint = cs.primary, filled = true,
                    modifier = Modifier.weight(1f), onClick = { onConfirm(name) })
            }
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

/** Menu bawah melayang: ikon garis (outline) saat tidak aktif, terisi + membal saat aktif. */
@Composable
fun FloatingNav(page: Int, pal: Pal, modifier: Modifier, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Row(modifier.shadow(14.dp, shape, ambientColor = pal.accent, spotColor = pal.accent)
        .clip(shape).background(pal.surface.copy(alpha = .94f))
        .border(1.dp, pal.accent.copy(alpha = .25f), shape).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        NavItem(Icons.Outlined.PhotoOutlined, Icons.Rounded.Photo, tr("Foto", "Photos"), page == 0, pal) { onSelect(0) }
        NavItem(Icons.Outlined.PhotoLibraryOutlined, Icons.Rounded.PhotoLibrary, "Album", page == 1, pal) { onSelect(1) }
    }
}

@Composable
private fun NavItem(off: ImageVector, on: ImageVector, label: String, sel: Boolean, pal: Pal, onClick: () -> Unit) {
    val bg by animateColorAsState(if (sel) pal.accent.copy(alpha = .18f) else Color.Transparent, label = "navbg")
    val fg by animateColorAsState(if (sel) pal.accent else pal.text.copy(alpha = .65f), label = "navfg")
    val sc by animateFloatAsState(if (sel) 1.12f else 1f, spring(dampingRatio = .4f, stiffness = 350f), label = "navsc")
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.clip(shape).background(bg)
        .then(if (sel) Modifier.border(1.dp, pal.accent.copy(alpha = .5f), shape) else Modifier)
        .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp).animateContentSize(),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (sel) on else off, label, tint = fg,
            modifier = Modifier.size(22.dp).graphicsLayer { scaleX = sc; scaleY = sc })
        if (sel) {
            Spacer(Modifier.width(8.dp))
            Text(label, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}
