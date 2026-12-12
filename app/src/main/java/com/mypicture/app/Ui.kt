package com.mypicture.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App(incoming: Intent?, onConsumed: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("mypicture", 0) }
    var themeIdx by remember { mutableIntStateOf(prefs.getInt("theme", 0).coerceIn(0, THEMES.lastIndex)) }
    var fx by remember { mutableStateOf(runCatching { Fx.valueOf(prefs.getString("fx", "STARS")!!) }.getOrDefault(Fx.STARS)) }
    val pal = THEMES[themeIdx].pal

    val view = LocalView.current
    SideEffect {
        val w = (view.context as Activity).window
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !pal.dark
            isAppearanceLightNavigationBars = !pal.dark
        }
    }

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

    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var album by remember { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<Pair<List<Media>, Int>?>(null) }
    var lastV by remember { mutableStateOf<Pair<List<Media>, Int>>(emptyList<Media>() to 0) }
    viewer?.let { lastV = it }
    var editing by remember { mutableStateOf<Media?>(null) }
    var ext by remember { mutableStateOf<Media?>(null) }
    var settings by remember { mutableStateOf(false) }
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
    val filtered = remember(items, q, Lang.en) {
        if (q.isEmpty()) items else items.filter {
            it.name.lowercase().contains(q) || it.album.lowercase().contains(q) ||
                dayLabel(it.date).lowercase().contains(q) || isoDay(it.date).contains(q)
        }
    }
    val albumItems = remember(filtered, album) { if (album == null) emptyList() else filtered.filter { it.album == album } }

    BackHandler(enabled = album != null && pager.currentPage == 1) { album = null }
    BackHandler(enabled = album == null && pager.currentPage == 1) { scope.launch { pager.animateScrollToPage(0) } }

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
                    Header(
                        title = if (pager.currentPage == 1 && album != null) album!! else "MyPicture",
                        showBack = pager.currentPage == 1 && album != null, pal = pal,
                        searchOpen = searchOpen, query = query, onQuery = { query = it },
                        onBack = { album = null },
                        onSearch = { searchOpen = !searchOpen; if (!searchOpen) query = "" },
                        onSettings = { settings = true })
                    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                        when {
                            !granted -> Center(Icons.Rounded.Lock,
                                tr("Izin akses foto diperlukan.\nKetuk untuk memberi izin.",
                                    "Photo access is required.\nTap to grant permission."), pal) { permLauncher.launch(perms) }
                            filtered.isEmpty() -> Center(Icons.Rounded.PhotoLibrary,
                                tr("Tidak ada foto atau video.", "No photos or videos."), pal) {}
                            page == 0 -> PhotoGrid(filtered, pal, NAV_SPACE) { viewer = filtered to it }
                            album != null -> PhotoGrid(albumItems, pal, NAV_SPACE) { viewer = albumItems to it }
                            else -> AlbumGrid(filtered, pal, NAV_SPACE) { album = it }
                        }
                    }
                }
                FloatingNav(pager.currentPage, pal,
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)) { i ->
                    if (i == 1 && pager.currentPage == 1) album = null
                    scope.launch { pager.animateScrollToPage(i) }
                }
                AnimatedVisibility(settings,
                    enter = slideInHorizontally { it } + fadeIn(),
                    exit = slideOutHorizontally { it } + fadeOut()) {
                    SettingsScreen(pal, themeIdx,
                        onTheme = { themeIdx = it; prefs.edit().putInt("theme", it).apply() },
                        fx = fx, onFx = { fx = it; prefs.edit().putString("fx", it.name).apply() },
                        onLang = { Lang.en = it; prefs.edit().putInt("lang", if (it) 1 else 0).apply() },
                        onBack = { settings = false })
                }
                EffectLayer(fx, pal, touch)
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
                    Editor(it, pal, onClose = { editing = null },
                        onSaved = { editing = null; viewer = null; ext = null; reload++ })
                }
            }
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
fun FloatingNav(page: Int, pal: Pal, modifier: Modifier, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Row(modifier.shadow(12.dp, shape).clip(shape).background(pal.surface.copy(alpha = .95f)).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        NavItem(Icons.Rounded.Image, tr("Foto", "Photos"), page == 0, pal) { onSelect(0) }
        NavItem(Icons.Rounded.Collections, "Album", page == 1, pal) { onSelect(1) }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, sel: Boolean, pal: Pal, onClick: () -> Unit) {
    val bg by animateColorAsState(if (sel) pal.accent else Color.Transparent, label = "navbg")
    val fg by animateColorAsState(
        if (sel) (if (pal.dark) Color.Black else Color.White) else pal.text.copy(alpha = .7f), label = "navfg")
    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(bg).clickable(onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 10.dp).animateContentSize(),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, tint = fg, modifier = Modifier.size(22.dp))
        if (sel) {
            Spacer(Modifier.width(8.dp))
            Text(label, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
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
fun Thumb(m: Media, mod: Modifier) {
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
    }
}

@Composable
fun PhotoGrid(list: List<Media>, pal: Pal, bottom: Dp, onOpen: (Int) -> Unit) {
    val groups = remember(list, Lang.en) { list.withIndex().groupBy { dayLabel(it.value.date) } }
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        groups.forEach { (label, g) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "h$label") {
                Text(label, color = pal.text.copy(alpha = .65f), fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 4.dp))
            }
            items(g, key = { it.value.id }) { iv ->
                Thumb(iv.value, Modifier.aspectRatio(1f).popIn().clip(RoundedCornerShape(12.dp))
                    .pressScale { onOpen(iv.index) })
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(pal: Pal, themeIdx: Int, onTheme: (Int) -> Unit, fx: Fx, onFx: (Fx) -> Unit,
                   onLang: (Boolean) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(pal.bg).statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Kembali", "Back"), tint = pal.text)
            }
            Text(tr("Pengaturan", "Settings"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = pal.text)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .navigationBarsPadding()) {
            SectionTitle(tr("Tema", "Theme"), pal)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                THEMES.forEachIndexed { i, t -> ThemeCard(t, i == themeIdx, pal) { onTheme(i) } }
            }
            SectionTitle(tr("Bahasa", "Language"), pal)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Bahasa Indonesia", !Lang.en, pal) { onLang(false) }
                Pill("English", Lang.en, pal) { onLang(true) }
            }
            SectionTitle(tr("Efek latar", "Background effect"), pal)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Fx.values().forEach { f -> Pill(f.icon + "  " + tr(f.id, f.en), fx == f, pal) { onFx(f) } }
            }
            Text(tr("Sentuh layar untuk berinteraksi dengan efeknya.", "Touch the screen to interact with the effect."),
                color = pal.text.copy(alpha = .55f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(32.dp))
            Text("MyPicture 1.1", color = pal.text.copy(alpha = .4f), fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String, pal: Pal) {
    Text(text, color = pal.accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
        modifier = Modifier.padding(top = 26.dp, bottom = 12.dp))
}

@Composable
private fun ThemeCard(t: ThemeDef, selected: Boolean, pal: Pal, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val tp = t.pal
    Column(Modifier.width(104.dp).clip(shape).background(tp.bg)
        .border(if (selected) 2.dp else 1.dp, if (selected) tp.accent else pal.text.copy(alpha = .18f), shape)
        .pressScale(onClick).padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(tp.accent))
            Box(Modifier.size(20.dp).clip(CircleShape).background(tp.surface).border(1.dp, tp.text.copy(alpha = .2f), CircleShape))
        }
        Spacer(Modifier.height(10.dp))
        Text(tr(t.nameId, t.nameEn), color = tp.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2)
    }
}
