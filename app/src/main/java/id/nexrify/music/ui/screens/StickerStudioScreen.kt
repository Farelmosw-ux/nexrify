package id.nexrify.music.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.poster.BackgroundRemover
import id.nexrify.music.data.sticker.*
import id.nexrify.music.i18n.S
import id.nexrify.music.i18n.currentStrings
import id.nexrify.music.ui.components.*
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private const val TAB_STUDIO = 0
private const val TAB_EXPLORE = 1
private const val TAB_MINE = 2
private const val TAB_SAVED = 3
private const val TAB_PACKS = 4
private const val TAB_FAV = 5
private const val TAB_RECENT = 6

private fun tx(id: String, en: String) = if (currentStrings().english) en else id

private fun errText(code: String): String = when (code) {
    "unavailable" -> tx(
        "Komunitas sticker belum aktif di server nexrify.biz.id (endpoint /api/stickers belum tersedia). Sticker buatanmu tetap tersimpan di perangkat.",
        "The sticker community is not enabled on nexrify.biz.id yet (/api/stickers endpoint is missing). Your stickers stay saved on this device."
    )
    "network" -> tx("Tidak ada koneksi ke server. Coba lagi.", "Can't reach the server. Try again.")
    "auth" -> tx("Sesi habis. Masuk ulang ke akun Nexrify.", "Session expired. Please sign in again.")
    "too_large" -> tx("Berkas sticker terlalu besar.", "The sticker file is too large.")
    else -> tx("Terjadi kesalahan di server. Coba lagi.", "Something went wrong on the server. Try again.")
}

private suspend fun loadBmp(ctx: Context, data: Any, size: Int): Bitmap? = runCatching {
    val req = ImageRequest.Builder(ctx).data(data).size(size).allowHardware(false).build()
    (ctx.imageLoader.execute(req) as? SuccessResult)?.drawable?.toBitmap()
}.getOrNull()

private fun shareSticker(ctx: Context, f: File) {
    runCatching {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val out = File(dir, "sticker_" + f.name)
        f.copyTo(out, overwrite = true)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", out)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = if (f.extension == "webp") "image/webp" else "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.clip(shape)
            .then(
                if (selected) Modifier.background(Brush.linearGradient(listOf(colors.accent, colors.accentAlt)))
                else Modifier.nexGlass(shape, GlassLevel.Thin)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text, color = if (selected) colors.background else colors.textPrimary, fontWeight = FontWeight.SemiBold, style = Typography.bodyMedium, maxLines = 1)
    }
}

@Composable
private fun InfoPanel(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, action: String? = null, onAction: () -> Unit = {}) {
    val colors = NexrifyAppTheme.colors
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = colors.textMuted, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text(text, color = colors.textMuted, style = Typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            NexGlassButton(action, onAction, Modifier.fillMaxWidth(0.6f), primary = false, height = 44.dp)
        }
    }
}

@Composable
private fun StickerCell(model: Any?, favorite: Boolean, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Box(
        Modifier.aspectRatio(1f).clip(RoundedCornerShape(18.dp)).nexGlass(RoundedCornerShape(18.dp), GlassLevel.Thin).clickable(onClick = onClick).padding(8.dp)
    ) {
        AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        if (favorite) Icon(NexIcons.Favorite, null, tint = colors.accent, modifier = Modifier.align(Alignment.TopEnd).size(16.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickerStudioScreen(onBack: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { StickerStore.get(ctx) }
    val lib by store.library.collectAsState()
    val user by AccountManager.getInstance().user.collectAsState()
    val fmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }

    var tab by remember { mutableStateOf(TAB_STUDIO) }
    var creating by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Sticker?>(null) }
    var remoteDetail by remember { mutableStateOf<RemoteSticker?>(null) }
    var openPackId by remember { mutableStateOf<String?>(null) }
    var newPackDialog by remember { mutableStateOf(false) }

    LaunchedEffect(user?.id) { store.ensureLoaded() }
    BackHandler(enabled = creating || openPackId != null) { if (creating) creating = false else openPackId = null }

    // ---- Explore (komunitas, data nyata dari server) ----
    var exItems by remember { mutableStateOf<List<RemoteSticker>>(emptyList()) }
    var exNext by remember { mutableStateOf("") }
    var exLoading by remember { mutableStateOf(false) }
    var exError by remember { mutableStateOf<String?>(null) }
    var exLoaded by remember { mutableStateOf(false) }
    var exCat by remember { mutableStateOf("Popular") }
    var exInput by remember { mutableStateOf("") }
    var exQuery by remember { mutableStateOf("") }
    var exJob by remember { mutableStateOf<Job?>(null) }

    fun loadExplore(reset: Boolean) {
        if (!reset && exLoading) return
        exJob?.cancel()
        val cat = exCat; val q = exQuery; val cursor = if (reset) "" else exNext
        if (reset) { exItems = emptyList(); exNext = ""; exLoaded = false }
        exLoading = true; exError = null
        exJob = scope.launch {
            try {
                val pg = StickerApi.list(AccountManager.getInstance().token(), cat, q, cursor)
                exItems = if (reset) pg.items else exItems + pg.items
                exNext = pg.next; exLoaded = true
            } catch (e: CancellationException) { throw e }
            catch (e: StickerError) { exError = e.code }
            catch (e: Throwable) { exError = "server" }
            finally { exLoading = false }
        }
    }
    LaunchedEffect(tab, exCat, exQuery) { if (tab == TAB_EXPLORE) loadExplore(true) }

    val byId = remember(lib) { lib.stickers.associateBy { it.id } }
    val mine = remember(lib, user?.id) { lib.stickers.filter { it.authorId == user?.id } }
    val saved = remember(lib, user?.id) { lib.stickers.filter { it.authorId != user?.id } }
    val myPacks = remember(lib, user?.id) { lib.packs.filter { it.ownerId == user?.id } }

    Box(Modifier.fillMaxSize()) {
        if (creating) {
            StickerCreator(
                store = store, packs = myPacks,
                onClose = { creating = false },
                onCreated = { creating = false; tab = TAB_MINE; NexNotifier.success(tx("Sticker tersimpan", "Sticker saved")) }
            )
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClick = { if (openPackId != null) openPackId = null else onBack() }), contentAlignment = Alignment.Center) {
                        Icon(NexIcons.ArrowBack, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
                    }
                    Text("Sticker Studio", style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
                    NexGlassIconButton(NexIcons.Add, tx("Buat sticker", "Create sticker"), { creating = true }, size = 40.dp, iconSize = 20.dp)
                    Spacer(Modifier.width(6.dp))
                }
                val tabs = listOf(
                    "Sticker Studio", "Explore Stickers", "My Stickers", "Saved Stickers", "My Sticker Packs", "Favorites", "Recently Used"
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tabs.size) { i -> Chip(tabs[i], tab == i) { tab = i; openPackId = null } }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        TAB_STUDIO -> StudioHome(
                            mineCount = mine.size, savedCount = saved.size, packCount = myPacks.size,
                            onCreate = { creating = true }, onGo = { tab = it }
                        )

                        TAB_EXPLORE -> Column(Modifier.fillMaxSize()) {
                            OutlinedTextField(
                                value = exInput, onValueChange = { exInput = it.take(60) }, singleLine = true,
                                placeholder = { Text(tx("Cari sticker", "Search stickers")) },
                                leadingIcon = { Icon(NexIcons.Search, null) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { exQuery = exInput.trim() }),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(STICKER_CATEGORIES) { c -> Chip(c, exCat == c) { exCat = c } }
                            }
                            if (exItems.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    when {
                                        exLoading -> CircularProgressIndicator(color = colors.textPrimary, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                                        exError != null -> InfoPanel(NexIcons.Info, errText(exError!!), tx("Coba lagi", "Retry")) { loadExplore(true) }
                                        exLoaded -> InfoPanel(NexIcons.Search, tx("Belum ada sticker di kategori ini.", "No stickers in this category yet."))
                                    }
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(exItems, key = { it.sticker.id }) { r -> StickerCell(r.thumbUrl, false) { remoteDetail = r } }
                                    if (exNext.isNotBlank() || exError != null || exLoading) {
                                        item(span = { GridItemSpan(maxLineSpan) }) {
                                            LaunchedEffect(exNext) { if (exNext.isNotBlank() && !exLoading && exError == null) loadExplore(false) }
                                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                                if (exError != null) InfoPanel(NexIcons.Info, errText(exError!!), tx("Coba lagi", "Retry")) { exError = null; loadExplore(false) }
                                                else CircularProgressIndicator(color = colors.textPrimary, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        TAB_MINE -> LocalGrid(mine, lib, store, tx("Kamu belum membuat sticker.", "You haven't made any stickers yet."), tx("Buat sticker", "Create sticker"), { creating = true }) { detail = it }
                        TAB_SAVED -> LocalGrid(saved, lib, store, tx("Belum ada sticker orang lain yang kamu simpan. Cari di Explore.", "No saved stickers from others yet. Browse Explore."), null, {}) { detail = it }
                        TAB_FAV -> LocalGrid(lib.favorites.mapNotNull { byId[it] }, lib, store, tx("Belum ada favorit.", "No favorites yet."), null, {}) { detail = it }
                        TAB_RECENT -> LocalGrid(lib.recent.mapNotNull { byId[it] }, lib, store, tx("Belum ada sticker yang dipakai.", "Nothing used recently."), null, {}) { detail = it }
                        TAB_PACKS -> {
                            val open = lib.packs.firstOrNull { it.id == openPackId }
                            if (open == null) {
                                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    item { NexGlassButton(tx("Buat pack baru", "New pack"), { newPackDialog = true }, Modifier.fillMaxWidth(), primary = false, height = 46.dp) }
                                    if (myPacks.isEmpty()) item { InfoPanel(NexIcons.Group, tx("Belum ada sticker pack.", "No sticker packs yet.")) }
                                    items(myPacks, key = { it.id }) { p ->
                                        Row(
                                            Modifier.fillMaxWidth().nexGlass(RoundedCornerShape(20.dp), GlassLevel.Thin).clickable { openPackId = p.id }.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val cover = p.stickerIds.firstNotNullOfOrNull { byId[it] }?.let { store.fileOf(it) }
                                            Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(colors.card), contentAlignment = Alignment.Center) {
                                                if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize().padding(4.dp)) else Icon(NexIcons.Group, null, tint = colors.textMuted)
                                            }
                                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                                Text(p.name, color = colors.textPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${p.stickerIds.size} sticker • @${p.ownerUsername}", color = colors.textMuted, style = Typography.bodyMedium)
                                            }
                                            Icon(NexIcons.ChevronRight, null, tint = colors.textMuted)
                                        }
                                    }
                                }
                            } else {
                                PackDetail(open, lib, store, onDeleted = { openPackId = null }) { detail = it }
                            }
                        }
                    }
                }
            }
        }

        detail?.let { s ->
            val current = byId[s.id]
            if (current == null) detail = null else StickerDetailDialog(
                sticker = current, store = store, lib = lib, packs = myPacks, fmt = fmt, onDismiss = { detail = null }
            )
        }
        remoteDetail?.let { r ->
            RemoteDetailDialog(r = r, store = store, fmt = fmt, onDismiss = { remoteDetail = null }, onSaved = { s -> remoteDetail = null; detail = s })
        }
        if (newPackDialog) NewPackDialog(onDismiss = { newPackDialog = false }) { name ->
            newPackDialog = false
            scope.launch { runCatching { store.createPack(name) }.onSuccess { openPackId = it.id } }
        }
    }
}

@Composable
private fun StudioHome(mineCount: Int, savedCount: Int, packCount: Int, onCreate: () -> Unit, onGo: (Int) -> Unit) {
    val colors = NexrifyAppTheme.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth().nexGlass(RoundedCornerShape(24.dp), GlassLevel.Regular).padding(20.dp)) {
            Text(tx("Buat sticker langsung di Nexrify", "Make stickers right in Nexrify"), color = colors.textPrimary, style = Typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                tx(
                    "Pilih foto, atur posisi, tambah teks, lalu simpan. Setiap sticker membawa nama dan @username pembuat serta watermark Nexrify.",
                    "Pick a photo, adjust it, add text, then save. Every sticker carries its creator's name, @username and the Nexrify watermark."
                ), color = colors.textMuted, style = Typography.bodyMedium
            )
            Spacer(Modifier.height(16.dp))
            NexGlassButton(tx("Buat sticker", "Create sticker"), onCreate, Modifier.fillMaxWidth())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("My Stickers", mineCount, Modifier.weight(1f)) { onGo(TAB_MINE) }
            StatCard("Saved", savedCount, Modifier.weight(1f)) { onGo(TAB_SAVED) }
            StatCard("Packs", packCount, Modifier.weight(1f)) { onGo(TAB_PACKS) }
        }
        NexGlassButton(tx("Jelajahi komunitas", "Browse community"), { onGo(TAB_EXPLORE) }, Modifier.fillMaxWidth(), primary = false)
    }
}

@Composable
private fun StatCard(label: String, n: Int, modifier: Modifier, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Column(modifier.nexGlass(RoundedCornerShape(20.dp), GlassLevel.Thin).clickable(onClick = onClick).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", color = colors.textPrimary, style = Typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, color = colors.textMuted, style = Typography.bodyMedium, maxLines = 1)
    }
}

@Composable
private fun LocalGrid(
    list: List<Sticker>, lib: StickerLibrary, store: StickerStore, empty: String, action: String?, onAction: () -> Unit, onOpen: (Sticker) -> Unit
) {
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InfoPanel(NexIcons.ImageFrame, empty, action, onAction) }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(list, key = { it.id }) { s -> StickerCell(store.fileOf(s), s.id in lib.favorites) { onOpen(s) } }
    }
}

@Composable
private fun PackDetail(pack: StickerPack, lib: StickerLibrary, store: StickerStore, onDeleted: () -> Unit, onOpen: (Sticker) -> Unit) {
    val colors = NexrifyAppTheme.colors
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    val stickers = pack.stickerIds.mapNotNull { id -> lib.stickers.firstOrNull { it.id == id } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(pack.name, color = colors.textPrimary, style = Typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${stickers.size} sticker • @${pack.ownerUsername}", color = colors.textMuted, style = Typography.bodyMedium)
            }
            NexGlassIconButton(NexIcons.Trash, tx("Hapus pack", "Delete pack"), { confirm = true }, size = 40.dp, iconSize = 20.dp)
        }
        Box(Modifier.weight(1f)) {
            LocalGrid(stickers, lib, store, tx("Pack kosong. Buka sticker lalu pilih Tambah ke pack.", "Empty pack. Open a sticker and choose Add to pack."), null, {}, onOpen)
        }
    }
    if (confirm) NexConfirmDialog(
        title = tx("Hapus pack?", "Delete pack?"),
        text = tx("Pack dihapus, sticker di dalamnya tetap ada di pustakamu.", "The pack is removed; its stickers stay in your library."),
        confirmText = tx("Hapus", "Delete"), danger = true, icon = NexIcons.Trash,
        onConfirm = { confirm = false; scope.launch { if (store.deletePack(pack.id)) onDeleted() } },
        onDismiss = { confirm = false }
    )
}

@Composable
private fun NewPackDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    NexDialogCard(icon = NexIcons.Group, title = tx("Pack baru", "New pack"), onDismiss = onDismiss) {
        OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text(tx("Nama pack", "Pack name")) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        NexGlassButton(tx("Buat", "Create"), { if (name.isNotBlank()) onCreate(name) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AuthorBlock(s: Sticker, fmt: DateFormat, onProfile: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(s.name, color = colors.textPrimary, fontWeight = FontWeight.Bold, style = Typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("Author: ${s.authorName}", color = colors.textSecondary, style = Typography.bodyMedium)
        Text(
            "Username: @${s.authorUsername}", color = colors.accent, style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(enabled = s.authorUsername.isNotBlank(), onClick = onProfile)
        )
        if (s.pack.isNotBlank()) Text("Sticker Pack: ${s.pack}", color = colors.textSecondary, style = Typography.bodyMedium)
        Text("${tx("Dibuat", "Created")}: ${fmt.format(Date(s.createdAt))}", color = colors.textMuted, style = Typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StickerDetailDialog(sticker: Sticker, store: StickerStore, lib: StickerLibrary, packs: List<StickerPack>, fmt: DateFormat, onDismiss: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = AccountManager.getInstance().user.value
    val isMine = sticker.authorId.isNotBlank() && sticker.authorId == me?.id
    val file = store.fileOf(sticker)
    var confirmDelete by remember { mutableStateOf(false) }
    var showPacks by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var showReport by remember { mutableStateOf(false) }

    NexDialogCard(icon = NexIcons.ImageFrame, title = "Sticker", onDismiss = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(20.dp)).background(colors.card), contentAlignment = Alignment.Center) {
                AsyncImage(file, null, Modifier.fillMaxSize().padding(10.dp), contentScale = ContentScale.Fit)
            }
            Spacer(Modifier.height(12.dp))
            AuthorBlock(sticker, fmt) { showProfile = true }
            Spacer(Modifier.height(14.dp))
            progress?.let {
                LinearProgressIndicator(progress = it, modifier = Modifier.fillMaxWidth(), color = colors.accent)
                Text("${(it * 100).toInt()}%", color = colors.textMuted, style = Typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (sticker.id in lib.favorites) tx("Hapus favorit", "Unfavorite") else "Favorites", sticker.id in lib.favorites) {
                    scope.launch { store.toggleFavorite(sticker.id) }
                }
                if (isMine || packs.isNotEmpty()) Chip(tx("Tambah ke pack", "Add to pack"), false) { showPacks = true }
                Chip(tx("Bagikan", "Share"), false) { file?.let { shareSticker(ctx, it); scope.launch { store.markUsed(sticker.id) } } }
                if (isMine && sticker.remoteId.isBlank()) Chip(tx("Publikasikan", "Publish"), false) {
                    if (progress != null || file == null) return@Chip
                    val token = AccountManager.getInstance().token()
                    if (token.isNullOrBlank()) { NexNotifier.warning(errText("auth")); return@Chip }
                    progress = 0f
                    scope.launch {
                        try {
                            val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                            val r = StickerApi.publish(token, sticker, bytes, file.extension) { p -> progress = p }
                            store.markPublished(sticker.id, r.sticker.remoteId)
                            NexNotifier.success(tx("Sticker dipublikasikan ke komunitas", "Sticker published to the community"))
                        } catch (e: CancellationException) { throw e }
                        catch (e: StickerError) { NexNotifier.warning(errText(e.code)) }
                        catch (e: Throwable) { NexNotifier.warning(errText("server")) }
                        finally { progress = null }
                    }
                }
                if (!isMine && sticker.remoteId.isNotBlank()) Chip(tx("Laporkan", "Report"), false) { showReport = true }
                Chip(if (isMine) tx("Hapus", "Delete") else tx("Lepas dari simpanan", "Remove"), false) { confirmDelete = true }
            }
        }
    }
    if (showPacks) PackPickerDialog(packs, sticker, store, onDismiss = { showPacks = false })
    if (showProfile) ChatProfileSheet(
        username = sticker.authorUsername, isMe = sticker.authorId == me?.id, isMuted = false,
        onMention = {}, onToggleMute = {}, onDismiss = { showProfile = false }, showActions = false, showMention = false
    )
    if (showReport) ReportDialog(onDismiss = { showReport = false }) { reason ->
        showReport = false
        val token = AccountManager.getInstance().token()
        scope.launch {
            try { StickerApi.report(token.orEmpty(), sticker.remoteId, reason); NexNotifier.success(tx("Laporan terkirim", "Report sent")) }
            catch (e: CancellationException) { throw e }
            catch (e: StickerError) { NexNotifier.warning(errText(e.code)) }
            catch (e: Throwable) { NexNotifier.warning(errText("server")) }
        }
    }
    if (confirmDelete) NexConfirmDialog(
        title = if (isMine) tx("Hapus sticker?", "Delete sticker?") else tx("Lepas sticker?", "Remove sticker?"),
        text = if (isMine) tx("Sticker buatanmu dihapus dari perangkat ini.", "Your sticker will be deleted from this device.")
        else tx("Sticker hanya dilepas dari simpananmu. Milik pembuat aslinya tidak berubah.", "It is only removed from your saved items. The original creator's sticker is untouched."),
        confirmText = tx("Ya", "Yes"), danger = true, icon = NexIcons.Trash,
        onConfirm = { confirmDelete = false; scope.launch { store.remove(sticker.id); onDismiss() } },
        onDismiss = { confirmDelete = false }
    )
}

@Composable
private fun PackPickerDialog(packs: List<StickerPack>, sticker: Sticker, store: StickerStore, onDismiss: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val scope = rememberCoroutineScope()
    NexDialogCard(icon = NexIcons.Group, title = tx("Tambah ke pack", "Add to pack"), onDismiss = onDismiss) {
        if (packs.isEmpty()) Text(tx("Belum ada pack. Buat di tab My Sticker Packs.", "No packs yet. Create one in My Sticker Packs."), color = colors.textMuted)
        packs.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                    scope.launch {
                        if (store.addToPack(p.id, sticker.id)) NexNotifier.success(tx("Ditambahkan ke ${p.name}", "Added to ${p.name}"))
                        onDismiss()
                    }
                }.padding(vertical = 12.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Text(p.name, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${p.stickerIds.size}", color = colors.textMuted)
            }
        }
    }
}

@Composable
private fun ReportDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val colors = NexrifyAppTheme.colors
    NexDialogCard(icon = NexIcons.Flag, title = tx("Laporkan sticker", "Report sticker"), onDismiss = onDismiss) {
        listOf("spam" to tx("Spam", "Spam"), "inappropriate" to tx("Tidak pantas", "Inappropriate"), "copyright" to tx("Pelanggaran hak cipta", "Copyright"), "other" to tx("Lainnya", "Other")).forEach { (k, label) ->
            Text(label, color = colors.textPrimary, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onPick(k) }.padding(vertical = 12.dp, horizontal = 6.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteDetailDialog(r: RemoteSticker, store: StickerStore, fmt: DateFormat, onDismiss: () -> Unit, onSaved: (Sticker) -> Unit) {
    val colors = NexrifyAppTheme.colors
    val scope = rememberCoroutineScope()
    val me = AccountManager.getInstance().user.value
    var busy by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }

    fun save(favorite: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val bytes = StickerApi.download(r.url)
                val ext = if (r.url.substringBefore('?').endsWith(".webp", true)) "webp" else "png"
                // Pembuat asli (r.sticker) dipertahankan apa adanya; hanya berkas yang disalin ke akun ini.
                val s = store.saveForeign(r.sticker, bytes, ext)
                if (favorite) store.toggleFavorite(s.id)
                NexNotifier.success(tx("Sticker disimpan", "Sticker saved"))
                onSaved(s)
            } catch (e: CancellationException) { throw e }
            catch (e: StickerError) { NexNotifier.warning(errText(e.code)) }
            catch (e: Throwable) { NexNotifier.warning(errText("server")) }
            finally { busy = false }
        }
    }

    NexDialogCard(icon = NexIcons.ImageFrame, title = "Sticker", onDismiss = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(20.dp)).background(colors.card), contentAlignment = Alignment.Center) {
                AsyncImage(r.url, null, Modifier.fillMaxSize().padding(10.dp), contentScale = ContentScale.Fit)
            }
            Spacer(Modifier.height(12.dp))
            AuthorBlock(r.sticker, fmt) { showProfile = true }
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (busy) "..." else tx("Simpan", "Save"), false) { save(false) }
                Chip("Favorites", false) { save(true) }
                if (r.sticker.authorId != me?.id) Chip(tx("Laporkan", "Report"), false) { showReport = true }
            }
        }
    }
    if (showProfile) ChatProfileSheet(
        username = r.sticker.authorUsername, isMe = r.sticker.authorId == me?.id, isMuted = false,
        onMention = {}, onToggleMute = {}, onDismiss = { showProfile = false }, showActions = false, showMention = false
    )
    if (showReport) ReportDialog(onDismiss = { showReport = false }) { reason ->
        showReport = false
        scope.launch {
            try { StickerApi.report(AccountManager.getInstance().token().orEmpty(), r.sticker.remoteId, reason); NexNotifier.success(tx("Laporan terkirim", "Report sent")) }
            catch (e: CancellationException) { throw e }
            catch (e: StickerError) { NexNotifier.warning(errText(e.code)) }
            catch (e: Throwable) { NexNotifier.warning(errText("server")) }
        }
    }
}

/* ---------------- Sticker Creator ---------------- */

private val TEXT_COLORS = listOf(0xFFFFFFFF, 0xFF111111, 0xFFFFD84D, 0xFFFF6FA0, 0xFF5BD6FF).map { it.toInt() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StickerCreator(store: StickerStore, packs: List<StickerPack>, onClose: () -> Unit, onCreated: (Sticker) -> Unit) {
    val colors = NexrifyAppTheme.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = AccountManager.getInstance().user.value
    val fmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }

    var original by remember { mutableStateOf<Bitmap?>(null) }
    var cutout by remember { mutableStateOf<Bitmap?>(null) }
    var useCut by remember { mutableStateOf(false) }
    var cutting by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(StickerEdit()) }
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Custom") }
    var packId by remember { mutableStateOf<String?>(null) }
    var newPack by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    val base = if (useCut && cutout != null) cutout else original
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val b = loadBmp(ctx, uri, 1024)
            if (b == null) { NexNotifier.warning(tx("Gambar tidak bisa dibuka", "Couldn't open that image")); return@launch }
            original = StickerRenderer.limit(b); cutout = null; useCut = false; edit = StickerEdit()
        }
    }
    val preview by produceState<Bitmap?>(null, base, edit) {
        val b = base
        value = if (b == null) null else withContext(Dispatchers.Default) { StickerRenderer.render(b, edit, StickerRenderer.SIZE) }
    }

    fun removeBackground() {
        val o = original ?: return
        if (cutting) return
        if (cutout != null) { useCut = !useCut; return }
        cutting = true
        scope.launch {
            val r = try { BackgroundRemover.cut(o) } catch (e: CancellationException) { throw e } catch (e: Throwable) { null }
            cutting = false
            if (r == null) NexNotifier.warning(tx("Latar tidak bisa dihapus untuk gambar ini. Fitur ini paling cocok untuk foto orang.", "Couldn't remove the background. This works best on photos of people."))
            else { cutout = r; useCut = true }
        }
    }

    fun save() {
        val b = base ?: return
        if (saving) return
        saving = true
        scope.launch {
            try {
                val (bytes, ext) = withContext(Dispatchers.Default) { StickerRenderer.encode(StickerRenderer.render(b, edit, StickerRenderer.SIZE)) }
                val targetPack: StickerPack? = when {
                    newPack.isNotBlank() -> store.createPack(newPack)
                    packId != null -> packs.firstOrNull { it.id == packId }
                    else -> null
                }
                val s = store.addCreated(bytes, ext, name.trim().ifBlank { "Sticker" }, targetPack?.name.orEmpty(), category)
                if (targetPack != null) store.addToPack(targetPack.id, s.id)
                onCreated(s)
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) { NexNotifier.error(tx("Gagal menyimpan sticker", "Couldn't save the sticker")) }
            finally { saving = false }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Icon(NexIcons.Close, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
            }
            Text("Sticker Creator", style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Pratinjau 512x512 persis seperti hasil simpan (termasuk watermark). Seret = geser, cubit = ukuran.
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(colors.card)
                    .pointerInput(base) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            edit = edit.copy(
                                zoom = (edit.zoom * zoom).coerceIn(0.3f, 5f),
                                panX = (edit.panX + pan.x / size.width).coerceIn(-1f, 1f),
                                panY = (edit.panY + pan.y / size.height).coerceIn(-1f, 1f)
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val p = preview
                if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.padding(24.dp)) {
                    Icon(NexIcons.ImagePick, null, tint = colors.textMuted, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(tx("Pilih foto dari Galeri", "Pick a photo from Gallery"), color = colors.textMuted)
                }
                if (cutting) CircularProgressIndicator(color = colors.textPrimary, strokeWidth = 2.dp, modifier = Modifier.size(30.dp))
            }
            Text(tx("Seret untuk menggeser, cubit untuk mengubah ukuran. Watermark \"Nexrify\" ikut tersimpan di pojok kanan bawah.", "Drag to move, pinch to resize. The \"Nexrify\" watermark is saved at the bottom-right."), color = colors.textMuted, style = Typography.bodyMedium)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (original == null) tx("Pilih foto", "Pick photo") else tx("Ganti foto", "Change photo"), false) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                if (original != null) {
                    Chip(if (cutting) "..." else if (useCut) tx("Latar asli", "Original background") else tx("Hapus latar (orang)", "Remove background (people)"), useCut) { removeBackground() }
                    Chip(tx("Reset posisi", "Reset"), false) { edit = edit.copy(zoom = 1f, panX = 0f, panY = 0f) }
                }
            }

            if (original != null) {
                Text("${tx("Ukuran", "Size")}", color = colors.textSecondary, style = Typography.bodyMedium)
                Slider(value = edit.zoom, onValueChange = { edit = edit.copy(zoom = it) }, valueRange = 0.3f..4f)
                OutlinedTextField(
                    value = edit.text, onValueChange = { edit = edit.copy(text = it.take(40)) }, singleLine = true,
                    label = { Text(tx("Teks pada sticker (opsional)", "Sticker text (optional)")) }, modifier = Modifier.fillMaxWidth()
                )
                if (edit.text.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TEXT_COLORS.forEach { c ->
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                                    .then(if (edit.textColor == c) Modifier.nexGlass(CircleShape, GlassLevel.Thick) else Modifier)
                                    .clickable { edit = edit.copy(textColor = c) }
                            )
                        }
                    }
                    Text(tx("Ukuran teks", "Text size"), color = colors.textSecondary, style = Typography.bodyMedium)
                    Slider(value = edit.textSize, onValueChange = { edit = edit.copy(textSize = it) }, valueRange = 0.06f..0.26f)
                    Text(tx("Posisi teks", "Text position"), color = colors.textSecondary, style = Typography.bodyMedium)
                    Slider(value = edit.textY, onValueChange = { edit = edit.copy(textY = it) }, valueRange = 0.15f..0.95f)
                }

                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(40) }, singleLine = true,
                    label = { Text("Sticker Name") }, modifier = Modifier.fillMaxWidth()
                )
                Text(tx("Kategori", "Category"), color = colors.textSecondary, style = Typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    STICKER_CREATE_CATEGORIES.forEach { c -> Chip(c, category == c) { category = c } }
                }
                Text("Sticker Pack", color = colors.textSecondary, style = Typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(tx("Tanpa pack", "No pack"), packId == null && newPack.isBlank()) { packId = null; newPack = "" }
                    packs.forEach { p -> Chip(p.name, packId == p.id && newPack.isBlank()) { packId = p.id; newPack = "" } }
                }
                OutlinedTextField(
                    value = newPack, onValueChange = { newPack = it.take(40) }, singleLine = true,
                    label = { Text(tx("Atau buat pack baru", "Or create a new pack")) }, modifier = Modifier.fillMaxWidth()
                )

                // Identitas pembuat diambil dari akun yang sedang masuk, tidak bisa diketik.
                Column(Modifier.fillMaxWidth().nexGlass(RoundedCornerShape(18.dp), GlassLevel.Thin).padding(14.dp)) {
                    Text("Author: ${(user?.display?.takeIf { it.isNotBlank() } ?: user?.username) ?: "-"}", color = colors.textPrimary, style = Typography.bodyMedium)
                    Text("Username: @${user?.username ?: "-"}", color = colors.accent, style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("${tx("Tanggal", "Date")}: ${fmt.format(Date())}", color = colors.textMuted, style = Typography.bodyMedium)
                }
                NexGlassButton(if (saving) "..." else tx("Simpan sticker", "Save sticker"), { save() }, Modifier.fillMaxWidth())
            }
        }
    }
}
