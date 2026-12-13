package com.mypicture.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.ExperimentalFoundationApi
import android.os.Build
import android.graphics.drawable.ColorDrawable
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val NAV_SPACE = 96.dp

/** Muncul dengan efek fade + zoom halus saat pertama tampil. */
fun Modifier.popIn(): Modifier = composed {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { on = true }
    val a by animateFloatAsState(if (on) 1f else 0f, tween(380), label = "pop")
    graphicsLayer(alpha = a, scaleX = .88f + .12f * a, scaleY = .88f + .12f * a)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun App(incoming: Intent?, onConsumed: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("mypicture", 0) }
    var themeIdx by remember { mutableIntStateOf(prefs.getInt("theme", 0).coerceIn(0, THEMES.lastIndex)) }
    // bawaan: tanpa efek. lastFx = efek terakhir yang dipilih, dipakai saat tombol efek dinyalakan lagi.
    var fx by remember { mutableStateOf(runCatching { Fx.valueOf(prefs.getString("fx", "NONE")!!) }.getOrDefault(Fx.NONE)) }
    var lastFx by remember {
        mutableStateOf(runCatching { Fx.valueOf(prefs.getString("fx_last", "STARS")!!) }.getOrDefault(Fx.STARS)
            .let { if (it == Fx.NONE) Fx.STARS else it })
    }
    // lokasi simpan hasil edit: 0 = folder MyPicture, 1 = folder yang sama dengan foto asli
    var allFiles by remember { mutableStateOf(hasAllFiles()) }
    var askAllFiles by remember { mutableStateOf(false) }
    var saveLoc by remember { mutableIntStateOf(prefs.getInt("save_loc", 0).coerceIn(0, 1)) }
    val pal = THEMES[themeIdx].pal

    val view = LocalView.current

    val perms = if (Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    fun has() = perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(has()) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = has() }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(perms) }

    // pertama kali dibuka (setelah izin foto beres): tawarkan izin "Akses semua file" satu kali
    LaunchedEffect(granted, allFiles) {
        if (granted && !allFiles && !prefs.getBoolean("allfiles_asked", false)) {
            askAllFiles = true
            prefs.edit().putBoolean("allfiles_asked", true).apply()
        }
    }

    var reload by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(emptyList<Media>()) }
    LaunchedEffect(granted, reload) { if (granted) items = withContext(Dispatchers.IO) { loadMedia(ctx) } }

    // Muat ulang otomatis: saat aplikasi dibuka kembali + saat ada foto/video baru di penyimpanan
    val activity = ctx as ComponentActivity
    DisposableEffect(activity) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { granted = has(); allFiles = hasAllFiles(); reload++ }
        }
        activity.lifecycle.addObserver(obs)
        onDispose { activity.lifecycle.removeObserver(obs) }
    }
    DisposableEffect(granted) {
        if (!granted) return@DisposableEffect onDispose { }
        val handler = Handler(Looper.getMainLooper())
        val run = Runnable { reload++ }
        val obs = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                // di latar belakang tidak perlu muat ulang; saat aplikasi dibuka lagi (ON_RESUME) galeri dimuat ulang
                if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
                handler.removeCallbacks(run)
                handler.postDelayed(run, 700)
            }
        }
        ctx.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, obs)
        ctx.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, obs)
        onDispose {
            handler.removeCallbacks(run)
            ctx.contentResolver.unregisterContentObserver(obs)
        }
    }

    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var album by remember { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<Pair<List<Media>, Int>?>(null) }
    var lastV by remember { mutableStateOf<Pair<List<Media>, Int>>(emptyList<Media>() to 0) }
    viewer?.let { lastV = it }
    var editing by remember { mutableStateOf<Media?>(null) }
    var ext by remember { mutableStateOf<Media?>(null) }

    // Bilah sistem (atas & bawah) mengikuti tema: transparan sehingga warna tema terlihat,
    // tanpa lapisan abu-abu bawaan sistem. Di penampil foto (latar hitam) ikon bilah dibuat terang.
    LaunchedEffect(themeIdx) {
        val w = (view.context as Activity).window
        w.setBackgroundDrawable(ColorDrawable(pal.bg.toArgb()))
        w.statusBarColor = android.graphics.Color.TRANSPARENT
        w.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
    }
    val darkBars = pal.dark || viewer != null || ext != null
    SideEffect {
        val w = (view.context as Activity).window
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !darkBars
            isAppearanceLightNavigationBars = !darkBars
        }
    }
    var settings by remember { mutableStateOf(false) }
    var trashOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    LaunchedEffect(incoming) {
        val uri = incoming?.data
        if (incoming != null && incoming.action == Intent.ACTION_VIEW && uri != null) {
            ext = withContext(Dispatchers.IO) { resolveExternal(ctx, uri, incoming.type) }
            onConsumed()
        }
    }

    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val touch = remember { mutableStateOf<Offset?>(null) }
    val loader = remember { ImageLoader.Builder(ctx).components { add(VideoFrameDecoder.Factory()) }.crossfade(true).build() }

    val q = query.trim().lowercase()
    // teks pencarian per item dihitung sekali (bukan di tiap ketikan) supaya tidak lag di galeri besar
    val keys = remember(items, Lang.en) {
        items.map { (it.name + "\n" + it.album + "\n" + dayLabel(it.date) + "\n" + isoDay(it.date)).lowercase() }
    }
    val filtered = remember(items, keys, q) {
        if (q.isEmpty()) items else items.filterIndexed { i, _ -> keys[i].contains(q) }
    }
    val albumItems = remember(filtered, album) { if (album == null) emptyList() else filtered.filter { it.album == album } }
    val visibleList = if (pager.currentPage == 1 && album != null) albumItems else filtered

    // ---- mode pilih ----
    var selected by remember { mutableStateOf(setOf<Long>()) }
    val selecting = selected.isNotEmpty()
    val selItems = items.filter { it.id in selected }
    var moveOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Media?>(null) }
    var infoTarget by remember { mutableStateOf<Media?>(null) }
    var pendingWrite by remember { mutableStateOf<(() -> Unit)?>(null) }
    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) pendingWrite?.invoke()
        pendingWrite = null
    }
    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) { selected = emptySet(); reload++ }
    }
    fun toggle(m: Media) { selected = if (m.id in selected) selected - m.id else selected + m.id }
    fun requestWrite(list: List<Media>, then: () -> Unit) {
        pendingWrite = then
        val sender = MediaStore.createWriteRequest(ctx.contentResolver, list.map { it.uri }).intentSender
        writeLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    BackHandler(enabled = album != null && pager.currentPage == 1) { album = null }
    BackHandler(enabled = album == null && pager.currentPage == 1) { scope.launch { pager.animateScrollToPage(0) } }
    BackHandler(enabled = selecting) { selected = emptySet() }

    val scheme = if (pal.dark) darkColorScheme(primary = pal.accent, background = pal.bg, surface = pal.surface,
        onBackground = pal.text, onSurface = pal.text)
    else lightColorScheme(primary = pal.accent, background = pal.bg, surface = pal.surface,
        onBackground = pal.text, onSurface = pal.text)

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalLoader provides loader) {
            Box(Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(pal.bg, lerp(pal.bg, pal.surface, .6f))))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            touch.value = e.changes.firstOrNull { it.pressed }?.position
                        }
                    }
                }) {
                Column(Modifier.fillMaxSize()) {
                    if (selecting) SelectionHeader(selected.size,
                        visibleList.isNotEmpty() && visibleList.all { it.id in selected }, pal,
                        onClose = { selected = emptySet() },
                        onAll = {
                            selected = if (visibleList.all { it.id in selected }) emptySet()
                            else selected + visibleList.map { it.id }
                        })
                    else Header(
                        title = if (pager.currentPage == 1 && album != null) album!! else "MyPicture",
                        showBack = pager.currentPage == 1 && album != null, pal = pal,
                        searchOpen = searchOpen, query = query, onQuery = { query = it },
                        onBack = { album = null },
                        onSearch = { searchOpen = !searchOpen; if (!searchOpen) query = "" },
                        onSettings = { settings = true })
                    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = !selecting) { page ->
                        when {
                            !granted -> PermissionNeeded(pal) { permLauncher.launch(perms) }
                            filtered.isEmpty() -> Center(Icons.Rounded.PhotoLibrary,
                                tr("Tidak ada foto atau video.", "No photos or videos."), pal) {}
                            page == 0 -> PhotoGrid(filtered, pal, NAV_SPACE, selected, { toggle(it) }) { viewer = filtered to it }
                            album != null -> PhotoGrid(albumItems, pal, NAV_SPACE, selected, { toggle(it) }) { viewer = albumItems to it }
                            else -> AlbumGrid(filtered, pal, NAV_SPACE) { album = it }
                        }
                    }
                }
                AnimatedVisibility(!selecting, Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
                    FloatingNav(pager.currentPage, pal,
                        Modifier.navigationBarsPadding().padding(bottom = 16.dp)) { i ->
                        if (i == 1 && pager.currentPage == 1) album = null
                        scope.launch { pager.animateScrollToPage(i) }
                    }
                }
                AnimatedVisibility(selecting, Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
                    SelectionBar(selItems.size == 1, pal, Modifier.navigationBarsPadding().padding(bottom = 16.dp),
                        onShare = { shareMedia(ctx, selItems) },
                        onMove = { moveOpen = true },
                        onRename = { renameTarget = selItems.firstOrNull() },
                        onInfo = { infoTarget = selItems.firstOrNull() },
                        onDelete = { deleteOpen = true })
                }
                AnimatedVisibility(settings,
                    enter = slideInHorizontally { it } + fadeIn(),
                    exit = slideOutHorizontally { it } + fadeOut()) {
                    SettingsScreen(pal, themeIdx,
                        onTheme = { themeIdx = it; prefs.edit().putInt("theme", it).apply() },
                        fx = fx,
                        onFx = {
                            fx = it; prefs.edit().putString("fx", it.name).apply()
                            if (it != Fx.NONE) { lastFx = it; prefs.edit().putString("fx_last", it.name).apply() }
                        },
                        onFxToggle = { on ->
                            val n = if (on) lastFx else Fx.NONE
                            fx = n; prefs.edit().putString("fx", n.name).apply()
                        },
                        onLang = { Lang.en = it; prefs.edit().putInt("lang", if (it) 1 else 0).apply() },
                        allFiles = allFiles,
                        onAllFiles = { openAllFilesSettings(ctx) },
                        saveLoc = saveLoc,
                        onSaveLoc = { saveLoc = it; prefs.edit().putInt("save_loc", it).apply() },
                        onTrash = { trashOpen = true },
                        onBack = { settings = false })
                }
                AnimatedVisibility(trashOpen,
                    enter = slideInHorizontally { it } + fadeIn(),
                    exit = slideOutHorizontally { it } + fadeOut()) {
                    TrashScreen(pal, reload, onChanged = { reload++ }, onBack = { trashOpen = false })
                }
                EffectLayer(fx, pal, touch, active = viewer == null && ext == null && editing == null && !settings && !trashOpen)
                AnimatedVisibility(viewer != null,
                    enter = fadeIn() + scaleIn(initialScale = 0.92f),
                    exit = fadeOut() + scaleOut(targetScale = 0.92f)) {
                    Viewer(lastV.first, lastV.second, pal, onClose = { viewer = null },
                        onTrashed = { viewer = null; reload++ }, onEdit = { editing = it })
                }
                ext?.let { m ->
                    Viewer(listOf(m), 0, pal, onClose = { ext = null }, onTrashed = { ext = null; reload++ },
                        onEdit = { editing = it })
                }
                editing?.let {
                    Editor(it, pal, sameFolder = saveLoc == 1, onClose = { editing = null },
                        onSaved = { editing = null; viewer = null; ext = null; reload++ })
                }
            }

            if (askAllFiles) AppDialog({ askAllFiles = false }, tr("Izinkan akses semua file", "Allow all files access"),
                content = {
                    Text(tr("Supaya hasil edit foto bisa disimpan di folder yang sama dengan foto aslinya, di folder mana pun. MyPicture tidak memakai internet. Kamu bisa mengubahnya kapan saja di Pengaturan.",
                        "So edited photos can be saved in the same folder as the original, wherever it is. MyPicture doesn't use the internet. You can change this anytime in Settings."),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f), fontSize = 14.sp)
                },
                actions = {
                    DialogAction(tr("Nanti", "Later"), MaterialTheme.colorScheme.onSurface.copy(alpha = .7f)) { askAllFiles = false }
                    DialogAction(tr("Buka pengaturan", "Open settings"), bold = true) { askAllFiles = false; openAllFilesSettings(ctx) }
                })
            if (deleteOpen) DeleteDialog(selItems.size, onDismiss = { deleteOpen = false },
                onTrash = { deleteOpen = false; launchRemoval(ctx, trashLauncher, selItems, permanent = false) },
                onDelete = { deleteOpen = false; launchRemoval(ctx, trashLauncher, selItems, permanent = true) })
            if (moveOpen) MoveDialog(items.map { it.album }.distinct().sortedBy { it.lowercase() }, pal,
                onDismiss = { moveOpen = false }) { name ->
                moveOpen = false
                val list = selItems
                val all = items
                requestWrite(list) {
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { moveMedia(ctx, list, name, all) }
                        Toast.makeText(ctx, if (n == list.size) tr("Dipindahkan ke $name", "Moved to $name")
                        else tr("$n dari ${list.size} berhasil dipindahkan", "$n of ${list.size} moved"), Toast.LENGTH_SHORT).show()
                        selected = emptySet(); reload++
                    }
                }
            }
            renameTarget?.let { m ->
                RenameDialog(m, onDismiss = { renameTarget = null }) { newName ->
                    renameTarget = null
                    requestWrite(listOf(m)) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { renameMedia(ctx, m, newName) }
                            Toast.makeText(ctx, if (ok) tr("Nama diubah", "Renamed") else tr("Gagal mengubah nama", "Rename failed"),
                                Toast.LENGTH_SHORT).show()
                            selected = emptySet(); reload++
                        }
                    }
                }
            }
            infoTarget?.let { m -> InfoDialog(m) { infoTarget = null } }
        }
    }
}

@Composable
fun Header(title: String, showBack: Boolean, pal: Pal, searchOpen: Boolean, query: String,
           onQuery: (String) -> Unit, onBack: () -> Unit, onSearch: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showBack) IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Kembali", "Back"), tint = pal.text)
            }
            Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.text, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = if (showBack) 0.dp else 8.dp))
            IconButton(onClick = onSearch) {
                Icon(if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                    tr("Cari", "Search"), tint = pal.text)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Rounded.Tune, tr("Pengaturan", "Settings"), tint = pal.accent)
            }
        }
        AnimatedVisibility(searchOpen, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            TextField(value = query, onValueChange = onQuery, singleLine = true,
                placeholder = { Text(tr("Cari nama, album, atau tanggal", "Search name, album, or date")) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                shape = RoundedCornerShape(20.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = pal.surface, unfocusedContainerColor = pal.surface,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp))
        }
    }
}

@Composable
fun Center(icon: ImageVector, msg: String, pal: Pal, onClick: () -> Unit) {
    Column(Modifier.fillMaxSize().clickable { onClick() }, Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(icon, null, tint = pal.accent.copy(alpha = .8f), modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(msg, color = pal.text.copy(alpha = .7f), textAlign = TextAlign.Center)
    }
}

@Composable
fun Thumb(m: Media, mod: Modifier, selecting: Boolean = false, selected: Boolean = false) {
    val ctx = LocalContext.current
    Box(mod) {
        AsyncImage(ImageRequest.Builder(ctx).data(m.uri).size(300).build(), m.name,
            imageLoader = LocalLoader.current, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (m.video) Row(Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(8.dp))
            .background(Color(0x99000000)).padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(12.dp))
            if (m.dur > 0) Text(fmtDur(m.dur), color = Color.White, fontSize = 10.sp)
        }
        if (selected) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = .28f)))
        if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).background(Color.White, CircleShape))
        else if (selecting) Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp))
    }
}

@Composable
fun PhotoGrid(list: List<Media>, pal: Pal, bottom: Dp, selected: Set<Long>, onToggle: (Media) -> Unit, onOpen: (Int) -> Unit) {
    val groups = remember(list, Lang.en) { list.withIndex().groupBy { dayLabel(it.value.date) } }
    val selecting = selected.isNotEmpty()
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        groups.forEach { (label, g) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "h$label") {
                Text(label, color = pal.text.copy(alpha = .65f), fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 4.dp))
            }
            items(g, key = { it.value.id }) { iv ->
                val isSel = iv.value.id in selected
                val sc by animateFloatAsState(if (isSel) .88f else 1f, label = "sel")
                Thumb(iv.value, Modifier.aspectRatio(1f).popIn().graphicsLayer(scaleX = sc, scaleY = sc)
                    .clip(RoundedCornerShape(12.dp))
                    .pressScale(onLong = { onToggle(iv.value) }) {
                        if (selecting) onToggle(iv.value) else onOpen(iv.index)
                    }, selecting, isSel)
            }
        }
    }
}

@Composable
fun AlbumGrid(list: List<Media>, pal: Pal, bottom: Dp, onOpen: (String) -> Unit) {
    val albums = remember(list) { list.groupBy { it.album }.entries.sortedBy { it.key.lowercase() } }
    LazyVerticalGrid(GridCells.Fixed(2),
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(albums, key = { it.key }) { (name, ms) ->
            Box(Modifier.aspectRatio(1f).popIn().clip(RoundedCornerShape(22.dp)).background(pal.surface)
                .pressScale { onOpen(name) }) {
                Thumb(ms.first(), Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent, 1f to Color(0xCC000000))))
                Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                    Text(name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Text("${ms.size} " + tr("item", "items"), color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(pal: Pal, themeIdx: Int, onTheme: (Int) -> Unit, fx: Fx, onFx: (Fx) -> Unit, onFxToggle: (Boolean) -> Unit,
                   onLang: (Boolean) -> Unit, allFiles: Boolean, onAllFiles: () -> Unit, saveLoc: Int, onSaveLoc: (Int) -> Unit,
                   onTrash: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(pal.bg).blockTouches().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Kembali", "Back"), tint = pal.text)
            }
            Text(tr("Pengaturan", "Settings"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = pal.text)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
            .navigationBarsPadding()) {
            DropdownSetting(tr("Tema", "Theme"), THEMES.map { tr(it.nameId, it.nameEn) },
                THEMES.map { it.swatch }, themeIdx, pal, onPick = onTheme)
            DropdownSetting(tr("Bahasa", "Language"), listOf("Bahasa Indonesia", "English"), null,
                if (Lang.en) 1 else 0, pal) { onLang(it == 1) }
            DropdownSetting(tr("Simpan hasil edit di", "Save edited photos in"),
                listOf(tr("Folder MyPicture", "MyPicture folder"),
                    tr("Folder yang sama dengan foto asli", "Same folder as the original")),
                null, saveLoc, pal) { onSaveLoc(it) }
            Text(tr("Folder di luar DCIM/Pictures butuh izin Akses semua file (di bawah). Kalau folder asli tidak bisa dipakai, hasil edit disimpan di folder MyPicture.",
                "Folders outside DCIM/Pictures need All files access (below). If the original folder can't be used, the edit is saved in the MyPicture folder."),
                color = pal.text.copy(alpha = .55f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 12.dp))
            AllFilesRow(pal, allFiles, onAllFiles)
            Spacer(Modifier.height(18.dp))
            DropdownSetting(tr("Efek latar", "Background effect"),
                Fx.values().map { it.icon + "  " + tr(it.id, it.en) }, null, fx.ordinal, pal,
                trailing = {
                    Switch(checked = fx != Fx.NONE, onCheckedChange = onFxToggle,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = pal.accent,
                            checkedThumbColor = if (pal.dark) Color.Black else Color.White,
                            uncheckedTrackColor = pal.surface,
                            uncheckedBorderColor = pal.text.copy(alpha = .4f),
                            uncheckedThumbColor = pal.text.copy(alpha = .6f)))
                }) { onFx(Fx.values()[it]) }
            Text(tr("Sentuh layar untuk berinteraksi dengan efeknya.", "Touch the screen to interact with the effect."),
                color = pal.text.copy(alpha = .55f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(18.dp))
            TrashRow(pal, onTrash)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun AllFilesRow(pal: Pal, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(pal.surface)
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.FolderOpen, null, tint = pal.accent)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tr("Akses semua file", "All files access"), color = pal.text)
            Text(if (on) tr("Aktif", "On") else tr("Belum aktif, ketuk untuk mengizinkan", "Off, tap to allow"),
                color = pal.text.copy(alpha = .6f), fontSize = 12.sp)
        }
        Icon(Icons.Rounded.KeyboardArrowRight, null, tint = pal.text.copy(alpha = .7f))
    }
}

@Composable
fun DropdownSetting(title: String, options: List<String>, dots: List<Color>?, selected: Int, pal: Pal,
                    trailing: (@Composable () -> Unit)? = null, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = if (trailing == null) 8.dp else 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = pal.accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        Box {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(pal.surface)
                .clickable { open = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (dots != null) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(dots[selected]).border(1.dp, pal.text.copy(alpha = .35f), CircleShape))
                    Spacer(Modifier.width(12.dp))
                }
                Text(options[selected], color = pal.text, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.KeyboardArrowDown, null, tint = pal.text.copy(alpha = .7f))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEachIndexed { i, o ->
                    val lead: (@Composable () -> Unit)? = if (dots != null) {
                        { Box(Modifier.size(16.dp).clip(CircleShape).background(dots[i]).border(1.dp, Color.Gray.copy(alpha = .6f), CircleShape)) }
                    } else null
                    val trail: (@Composable () -> Unit)? = if (i == selected) {
                        { Icon(Icons.Rounded.Check, null) }
                    } else null
                    DropdownMenuItem(text = { Text(o) }, leadingIcon = lead, trailingIcon = trail,
                        onClick = { onPick(i); open = false })
                }
            }
        }
    }
}
