package com.mypicture.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background

private fun cleanName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "").trim()

fun shareMedia(ctx: Context, list: List<Media>) {
    if (list.isEmpty()) return
    val type = when {
        list.all { it.video } -> "video/*"
        list.none { it.video } -> "image/*"
        else -> "*/*"
    }
    val i = if (list.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, list[0].uri)
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(list.map { it.uri }))
    i.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, tr("Bagikan", "Share")))
}

private fun defaultPath(album: String, video: Boolean) =
    (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/" + cleanName(album) + "/"

/** Memindahkan berkas = mengubah folder (RELATIVE_PATH) di MediaStore. Butuh izin tulis dari sistem. */
fun moveMedia(c: Context, list: List<Media>, album: String, all: List<Media>): Int {
    var ok = 0
    for (m in list) {
        val existing = all.firstOrNull { it.album == album && it.video == m.video && it.rel.isNotEmpty() }?.rel
        val tries = listOfNotNull(existing, defaultPath(album, m.video)).distinct()
        for (path in tries) {
            val cv = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, path) }
            val n = runCatching { c.contentResolver.update(m.uri, cv, null, null) }.getOrDefault(0)
            if (n > 0) { ok++; break }
        }
    }
    return ok
}

fun renameMedia(c: Context, m: Media, newBase: String): Boolean {
    val base = cleanName(newBase)
    if (base.isEmpty()) return false
    val ext = m.name.substringAfterLast('.', "")
    val cv = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, if (ext.isEmpty()) base else "$base.$ext")
    }
    return runCatching { c.contentResolver.update(m.uri, cv, null, null) > 0 }.getOrDefault(false)
}

@Composable
fun SelectionHeader(count: Int, allSelected: Boolean, pal: Pal, onClose: () -> Unit, onAll: () -> Unit) {
    Row(Modifier.statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, tr("Batal", "Cancel"), tint = pal.text) }
        Text("$count " + tr("dipilih", "selected"), fontSize = 20.sp, fontWeight = FontWeight.Bold,
            color = pal.text, modifier = Modifier.weight(1f))
        TextButton(onClick = onAll) {
            Text(if (allSelected) tr("Batal semua", "Deselect all") else tr("Pilih semua", "Select all"),
                color = pal.accent, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun SelectionBar(single: Boolean, pal: Pal, modifier: Modifier, onShare: () -> Unit, onMove: () -> Unit,
                 onRename: () -> Unit, onInfo: () -> Unit, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Row(modifier.shadow(12.dp, shape).clip(shape).background(pal.surface.copy(alpha = .97f))
        .padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Act(Icons.Rounded.IosShare, tr("Bagikan", "Share"), pal.text, onShare)
        Act(Icons.Rounded.FolderOpen, tr("Pindah", "Move"), pal.text, onMove)
        if (single) {
            Act(Icons.Rounded.DriveFileRenameOutline, tr("Nama", "Rename"), pal.text, onRename)
            Act(Icons.Rounded.Info, "Info", pal.text, onInfo)
        }
        Act(Icons.Rounded.Delete, tr("Hapus", "Delete"), Color(0xFFFF6B6B), onDelete)
    }
}

@Composable
private fun Act(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
        .widthIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, color = tint.copy(alpha = .85f), fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
fun MoveDialog(albums: List<String>, pal: Pal, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(tr("Pindahkan ke album", "Move to album")) },
        text = {
            Column {
                OutlinedTextField(newName, { newName = it }, singleLine = true,
                    label = { Text(tr("Album baru", "New album")) },
                    trailingIcon = {
                        if (cleanName(newName).isNotEmpty()) IconButton(onClick = { onPick(cleanName(newName)) }) {
                            Icon(Icons.Rounded.Check, tr("Buat & pindahkan", "Create & move"), tint = pal.accent)
                        }
                    })
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    albums.forEach { a ->
                        Text(a, color = pal.text, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(a) }.padding(horizontal = 8.dp, vertical = 12.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Batal", "Cancel")) } })
}

@Composable
fun RenameDialog(m: Media, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(m.name.substringBeforeLast('.')) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(tr("Ubah nama", "Rename")) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onConfirm(name) }) { Text(tr("Simpan", "Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Batal", "Cancel")) } })
}
