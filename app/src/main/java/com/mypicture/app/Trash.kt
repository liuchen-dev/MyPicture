package com.mypicture.app

import android.app.Activity
import android.content.Context
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val DANGER = Color(0xFFFF6B6B)

/** permanent = false: pindah ke tempat sampah Android. true: hapus selamanya. */
fun launchRemoval(ctx: Context, launcher: ActivityResultLauncher<IntentSenderRequest>, list: List<Media>, permanent: Boolean) {
    if (list.isEmpty()) return
    runCatching {
        val uris = list.map { it.uri }
        val pi = if (permanent) MediaStore.createDeleteRequest(ctx.contentResolver, uris)
        else MediaStore.createTrashRequest(ctx.contentResolver, uris, true)
        launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
    }.onFailure {
        Toast.makeText(ctx, tr("Berkas ini tidak bisa dihapus dari sini", "This file can't be deleted from here"),
            Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun DeleteDialog(count: Int, onDismiss: () -> Unit, onTrash: () -> Unit, onDelete: () -> Unit) {
    AppDialog(onDismiss, Icons.Rounded.Delete, DANGER, tr("Hapus $count item?", "Delete $count item(s)?"),
        content = {
            Choice(Icons.Rounded.Delete, tr("Pindahkan ke tempat sampah", "Move to trash"),
                tr("Masih bisa dipulihkan", "Can be restored"), MaterialTheme.colorScheme.primary, onTrash)
            Spacer(Modifier.height(10.dp))
            Choice(Icons.Rounded.DeleteForever, tr("Hapus permanen", "Delete permanently"),
                tr("Tidak bisa dikembalikan", "Can't be undone"), DANGER, onDelete)
        },
        actions = { DialogButton(text = tr("Batal", "Cancel"), tint = MaterialTheme.colorScheme.onSurface, filled = false, onClick = onDismiss) })
}

@Composable
private fun Choice(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, tint: Color,
                   onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(tint.copy(alpha = .10f))
        .border(1.dp, tint.copy(alpha = .35f), shape)
        .clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(sub, fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = .65f))
        }
        Icon(Icons.Rounded.KeyboardArrowRight, null, tint = tint.copy(alpha = .7f))
    }
}

@Composable
fun TrashRow(pal: Pal, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(pal.surface)
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Delete, null, tint = pal.accent)
        Spacer(Modifier.width(12.dp))
        Text(tr("Tempat sampah", "Trash"), color = pal.text, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.KeyboardArrowRight, null, tint = pal.text.copy(alpha = .7f))
    }
}

@Composable
fun TrashScreen(pal: Pal, reload: Int, onChanged: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var media by remember { mutableStateOf<List<Media>?>(null) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    LaunchedEffect(reload) {
        val list = withContext(Dispatchers.IO) { loadMedia(ctx, trashedOnly = true) }
        media = list
        selected = selected.intersect(list.map { it.id }.toSet())
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) { selected = emptySet(); onChanged() }
    }
    BackHandler { if (selected.isNotEmpty()) selected = emptySet() else onBack() }
    val list = media.orEmpty()
    val chosen = list.filter { it.id in selected }
    fun toggle(m: Media) { selected = if (m.id in selected) selected - m.id else selected + m.id }

    // clickable kosong: supaya sentuhan tidak tembus ke layar di belakangnya
    Column(Modifier.fillMaxSize().background(pal.bg)
        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null) {}
        .statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Kembali", "Back"), tint = pal.text)
            }
            Text(if (selected.isEmpty()) tr("Tempat sampah", "Trash") else "${selected.size} " + tr("dipilih", "selected"),
                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = pal.text, modifier = Modifier.weight(1f))
            if (list.isNotEmpty()) TextButton(onClick = {
                selected = if (chosen.size == list.size) emptySet() else list.map { it.id }.toSet()
            }) {
                Text(if (chosen.size == list.size) tr("Batal semua", "Deselect all") else tr("Pilih semua", "Select all"),
                    color = pal.accent)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (media != null && list.isEmpty()) Center(Icons.Rounded.Delete,
                tr("Tempat sampah kosong.", "Trash is empty."), pal) {}
            else LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(list, key = { it.id }) { m ->
                    Thumb(m, Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable { toggle(m) },
                        selected.isNotEmpty(), m.id in selected)
                }
            }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(tr("Ketuk foto untuk memilih. Android menghapus isi sampah otomatis setelah sekitar 30 hari.",
                "Tap to select. Android empties trashed items automatically after about 30 days."),
                color = pal.text.copy(alpha = .55f), fontSize = 12.sp)
            if (chosen.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = {
                    val pi = MediaStore.createTrashRequest(ctx.contentResolver, chosen.map { it.uri }, false)
                    launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                }, modifier = Modifier.weight(1f)) { Text(tr("Pulihkan", "Restore")) }
                Button(onClick = { launchRemoval(ctx, launcher, chosen, permanent = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = DANGER, contentColor = Color.Black),
                    modifier = Modifier.weight(1f)) { Text(tr("Hapus permanen", "Delete forever")) }
            }
        }
    }
}
