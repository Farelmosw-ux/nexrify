package id.nexrify.music.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import id.nexrify.music.data.account.AccountError
import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.chat.ChatManager
import id.nexrify.music.data.mubar.MubarListing
import id.nexrify.music.data.mubar.MubarManager
import id.nexrify.music.data.mubar.MubarMember
import id.nexrify.music.data.mubar.MubarMsg
import id.nexrify.music.data.mubar.MubarRoom
import id.nexrify.music.data.mubar.MubarTrack
import id.nexrify.music.i18n.S
import id.nexrify.music.i18n.currentStrings
import id.nexrify.music.ui.components.*
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.icons.SkipNextIcon
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.util.QrCode
import id.nexrify.music.viewmodel.MusicViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun tt(id: String, en: String): String = if (S.english) en else id

private fun now(id: String, en: String) = if (currentStrings().english) en else id

/** Kode gabung: 8 karakter (tanpa 0/O/1/I). Bentuk tampilan "63VE VK85". */
private val JOIN_RE = Regex("^[A-HJ-NP-Z2-9]{8}$")
private val LINK_RE = Regex("^https?://(www\\.)?nexrify\\.biz\\.id/mubar/([A-Za-z0-9 -]{8,12})/?(\\?.*)?$", RegexOption.IGNORE_CASE)

/**
 * Mengenali masukan pengguna atau isi QR: kode (boleh berspasi/strip) atau tautan resmi nexrify.biz.id/mubar/KODE.
 * Tautan lain DITOLAK (tidak pernah dibuka); validasi final tetap di server.
 */
internal fun parseJoinInput(raw: String?): String? {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty() || s.length > 200) return null
    val fromLink = LINK_RE.find(s)?.groupValues?.get(2)
    if (fromLink == null && s.contains("://")) return null
    val code = (fromLink ?: s).uppercase().replace(Regex("[\\s-]"), "")
    return code.takeIf { JOIN_RE.matches(it) }
}

private fun prettyCode(jc: String) = if (jc.length == 8) jc.substring(0, 4) + " " + jc.substring(4) else jc
private fun roomLink(jc: String) = "https://nexrify.biz.id/mubar/$jc"

private fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

private fun errText(e: Throwable): String {
    val code = (e as? AccountError)?.code
    return when (code) {
        "not_found" -> now("Ruang tidak ditemukan atau sudah berakhir", "Room not found or already ended")
        "invalid" -> now("Kode tidak valid", "Invalid code")
        "in_room" -> now("Keluar dulu dari ruang yang sekarang", "Leave your current room first")
        "full" -> now("Ruang sudah penuh", "The room is full")
        "banned" -> now("Kamu dikeluarkan dari ruang ini", "You were removed from this room")
        "rate_limited" -> now("Terlalu sering, coba lagi sebentar", "Too many attempts, try again shortly")
        "forbidden", "not_host" -> now("Hanya host yang bisa melakukan ini", "Only the host can do this")
        "queue_full" -> now("Antrean sudah penuh", "The queue is full")
        else -> if (e is AccountError) now("Terjadi kesalahan di server", "Something went wrong on the server") else now("Tidak ada koneksi. Coba lagi.", "No connection. Try again.")
    }
}

/* ============================================================
 * Layar utama Dengar Bersama
 * ============================================================ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DengarBersamaScreen(viewModel: MusicViewModel, onBack: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val ctx = LocalContext.current
    val mgr = remember { MubarManager.getInstance() }
    val room by mgr.room.collectAsState()
    val rooms by mgr.rooms.collectAsState()
    val roomsLoaded by mgr.roomsLoaded.collectAsState()
    val roomsError by mgr.roomsError.collectAsState()
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf(0) }
    var showRoom by remember { mutableStateOf(mgr.room.value != null) }
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        mgr.setScreenOpen(true)
        onDispose { mgr.setScreenOpen(false) }
    }
    LaunchedEffect(room == null) { if (room == null) showRoom = false }
    // Daftar Ruang aktif dimuat saat tab Ruang terlihat dan disegarkan berkala.
    LaunchedEffect(tab, showRoom) {
        if (tab == 0 && !showRoom) {
            while (true) {
                runCatching { mgr.loadRooms() }
                delay(10_000L)
            }
        }
    }

    fun joinWith(input: String?, onDone: () -> Unit = {}) {
        val code = parseJoinInput(input)
        if (code == null) { NexNotifier.warning(now("Kode atau QR bukan undangan Nexrify", "That code or QR isn't a Nexrify invite"), currentStrings().mubarTitle); return }
        if (busy) return
        busy = true
        scope.launch {
            try { mgr.join(code); showRoom = true; onDone() }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { NexNotifier.warning(errText(e), currentStrings().mubarTitle) }
            finally { busy = false }
        }
    }

    BackHandler(enabled = showRoom) { showRoom = false }

    Box(Modifier.fillMaxSize()) {
        val r = room
        if (showRoom && r != null) {
            RoomPage(viewModel = viewModel, room = r, onBack = { showRoom = false }, onLeft = { showRoom = false })
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                        Icon(NexIcons.ArrowBack, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
                    }
                    Text(tt("Dengar Bersama", "Listen Together"), style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
                }
                // Tab Ruang / Obrolan Umum (Global Chat)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(colors.card).padding(3.dp)
                ) {
                    listOf(tt("Ruang", "Rooms"), S.chatTitle).forEachIndexed { i, label ->
                        val sel = tab == i
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (sel) colors.textPrimary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { tab = i }.padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(label, color = if (sel) colors.textPrimary else colors.textMuted, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, style = Typography.bodyMedium) }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (tab == 1) {
                        // Obrolan Umum (global) — terpisah dari chat di dalam ruang.
                        ChatScreen(viewModel = viewModel, highlightSeq = 0L, onBack = { tab = 0 }, embedded = true)
                    } else {
                        RoomsTab(
                            rooms = rooms, loaded = roomsLoaded, error = roomsError, onRetry = { scope.launch { runCatching { mgr.loadRooms() } } }, myRoom = room, busy = busy,
                            onOpenMine = { showRoom = true },
                            onCreate = { showCreate = true }, onJoinCode = { showJoin = true },
                            onJoinListing = { l -> if (l.mine) showRoom = true else joinWith(l.joinCode) }
                        )
                    }
                }
            }
        }

        // Umpan balik instan saat membuat / bergabung ke ruang (server butuh beberapa saat).
        if (busy) LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).statusBarsPadding(),
            color = colors.textPrimary, trackColor = Color.Transparent
        )
        if (showCreate) CreateRoomSheet(
            onDismiss = { showCreate = false },
            onCreate = { name, desc, max, listed, ctl, req ->
                showCreate = false
                busy = true
                scope.launch {
                    try {
                        mgr.create(name, listed, ctl, req, null, desc, max)
                        showRoom = mgr.room.value != null
                    } catch (e: CancellationException) { throw e }
                    catch (e: Throwable) { NexNotifier.warning(errText(e), currentStrings().mubarTitle) }
                    finally { busy = false }
                }
            }
        )
        if (showJoin) JoinDialog(
            onDismiss = { showJoin = false },
            onJoin = { input -> showJoin = false; joinWith(input) }
        )
    }
}

/* ---------------- tab Ruang ---------------- */

@Composable
private fun RoomsTab(
    rooms: List<MubarListing>, loaded: Boolean, error: Boolean, onRetry: () -> Unit, myRoom: MubarRoom?, busy: Boolean,
    onOpenMine: () -> Unit, onCreate: () -> Unit, onJoinCode: () -> Unit, onJoinListing: (MubarListing) -> Unit
) {
    val colors = NexrifyAppTheme.colors
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 140.dp)) {
        if (myRoom != null) item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.card).clickable(onClick = onOpenMine).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(NexIcons.Headphones, null, tint = colors.textMuted, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(tt("Ruang kamu", "Your room"), color = colors.textMuted, fontSize = 12.sp)
                    Text(myRoom.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(tt("${myRoom.members.size} pendengar", "${myRoom.members.size} listening"), color = colors.textMuted, fontSize = 12.sp)
                Spacer(Modifier.width(6.dp))
                Icon(NexIcons.ChevronRight, null, tint = colors.textMuted, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(12.dp))
        }
        item {
            NexGlassButton(tt("Buat ruang", "Create room"), onCreate, Modifier.fillMaxWidth(), primary = true, height = 54.dp)
            Spacer(Modifier.height(10.dp))
            NexGlassButton(tt("Gabung dengan kode", "Join with code"), onJoinCode, Modifier.fillMaxWidth(), primary = false, height = 54.dp)
            Spacer(Modifier.height(22.dp))
            Text(tt("Ruang aktif", "Active rooms"), color = colors.textMuted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
        }
        if (error && rooms.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tt("Daftar ruang aktif gagal dimuat. Periksa koneksi, atau server belum mendukung Dengar Bersama versi terbaru.", "Couldn't load active rooms. Check your connection, or the server may not support the latest Listen Together yet."),
                    color = colors.textMuted, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                NexGlassButton(tt("Coba lagi", "Retry"), onRetry, Modifier.fillMaxWidth(0.6f), primary = false, height = 44.dp)
            }
        } else if (!loaded) item {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.textMuted, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            }
        } else if (rooms.isEmpty()) item {
            Text(
                tt("Belum ada ruang aktif. Buat ruangmu sendiri atau gabung dengan kode.", "No active rooms yet. Create your own or join with a code."),
                color = colors.textMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp)
            )
        }
        items(rooms, key = { it.joinCode }) { l ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy) { onJoinListing(l) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)).background(colors.card), contentAlignment = Alignment.Center) {
                    if (l.thumb.isNotBlank()) AsyncImage(l.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(NexIcons.Headphones, null, tint = colors.textMuted)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(l.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val cap = if (l.maxMembers in 2..49) "/${l.maxMembers}" else ""
                    Text("@${l.hostUsername} · ${l.listeners}$cap ${tt("pendengar", "listening")}", color = colors.textMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (l.desc.isNotBlank()) Text(l.desc, color = colors.textMuted.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/* ---------------- buat ruang ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateRoomSheet(onDismiss: () -> Unit, onCreate: (String, String, Int, Boolean, Boolean, Boolean) -> Unit) {
    val colors = NexrifyAppTheme.colors
    val me = AccountManager.getInstance().user.collectAsState().value
    val defaultName = tt("Ruang ${me?.display?.takeIf { it.isNotBlank() } ?: me?.username ?: ""}", "${me?.display?.takeIf { it.isNotBlank() } ?: me?.username ?: ""}'s room")
    var name by remember { mutableStateOf(defaultName) }
    var desc by remember { mutableStateOf("") }
    var max by remember { mutableStateOf(50) }
    var listed by remember { mutableStateOf(false) }
    var ctl by remember { mutableStateOf(false) }
    var req by remember { mutableStateOf(true) }
    NexModalSheet(onDismissRequest = onDismiss, containerColor = colors.background, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScrollCompat().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(tt("Buat ruang", "Create room"), color = colors.textPrimary, style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(14.dp))
            LabeledField(tt("Nama ruang", "Room name"), name, 40) { name = it }
            Spacer(Modifier.height(10.dp))
            LabeledField(tt("Deskripsi (opsional)", "Description (optional)"), desc, 120) { desc = it }
            Spacer(Modifier.height(8.dp))
            ToggleRow(tt("Tampilkan di Ruang aktif", "Show in Active rooms"), listed) { listed = it }
            Text(
                if (listed) tt("Siapa pun bisa menemukan dan bergabung.", "Anyone can find and join.") else tt("Privat: hanya bisa dimasuki lewat kode, tautan, atau QR.", "Private: join only by code, link, or QR."),
                color = colors.textMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp)
            )
            ToggleRow(tt("Semua boleh mengatur musik", "Everyone can control music"), ctl) { ctl = it }
            ToggleRow(tt("Anggota boleh minta lagu", "Members can request songs"), req) { req = it }
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tt("Batas anggota", "Member limit"), color = colors.textPrimary, modifier = Modifier.weight(1f), fontSize = 15.sp)
                StepButton("−") { max = (max - 5).coerceAtLeast(2).let { if (max == 50) 45 else it } }
                Text("$max", color = colors.textPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp), textAlign = TextAlign.Center)
                StepButton("+") { max = (max + 5).coerceAtMost(50) }
            }
            Spacer(Modifier.height(8.dp))
            NexGlassButton(tt("Buat", "Create"), { onCreate(name.trim(), desc.trim(), max, listed, ctl, req) }, Modifier.fillMaxWidth(), primary = true, height = 54.dp)
        }
    }
}

@Composable
private fun Modifier.verticalScrollCompat(): Modifier = this.then(Modifier.verticalScroll(rememberScrollState()))

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Box(Modifier.size(36.dp).clip(CircleShape).background(colors.card).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LabeledField(label: String, value: String, maxLen: Int, onChange: (String) -> Unit) {
    val colors = NexrifyAppTheme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.card).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(label, color = colors.textMuted, fontSize = 12.sp)
        BasicTextField(
            value = value, onValueChange = { onChange(it.take(maxLen)) }, singleLine = true,
            textStyle = TextStyle(color = colors.textPrimary, fontSize = 16.sp), cursorBrush = SolidColor(colors.textPrimary),
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp)
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = NexrifyAppTheme.colors
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.textPrimary, modifier = Modifier.weight(1f), fontSize = 15.sp)
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = colors.background, checkedTrackColor = colors.textPrimary, uncheckedThumbColor = colors.textMuted, uncheckedTrackColor = colors.card)
        )
    }
}

/* ---------------- gabung: kode / tautan / QR ---------------- */

@Composable
private fun JoinDialog(onDismiss: () -> Unit, onJoin: (String) -> Unit) {
    val colors = NexrifyAppTheme.colors
    val ctx = LocalContext.current
    var input by remember { mutableStateOf("") }
    NexDialogCard(icon = NexIcons.QrCode, title = tt("Gabung dengan kode", "Join with code"), onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.card).padding(horizontal = 14.dp, vertical = 12.dp)) {
            BasicTextField(
                value = input, onValueChange = { input = it.take(120) }, singleLine = true,
                textStyle = TextStyle(color = colors.textPrimary, fontSize = 16.sp), cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
                decorationBox = { inner -> Box { if (input.isEmpty()) Text(tt("Kode atau tautan", "Code or link"), color = colors.textMuted); inner() } },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                // Pemindai QR bawaan Google: tidak butuh izin kamera, dan hasilnya divalidasi sebelum dipakai.
                runCatching {
                    val opts = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                    GmsBarcodeScanning.getClient(ctx, opts).startScan()
                        .addOnSuccessListener { b ->
                            val code = parseJoinInput(b.rawValue)
                            if (code != null) onJoin(code)
                            else NexNotifier.warning(now("QR ini bukan undangan ruang Nexrify", "This QR isn't a Nexrify room invite"), currentStrings().mubarTitle)
                        }
                        .addOnFailureListener { NexNotifier.warning(now("Pemindai QR tidak tersedia di perangkat ini", "QR scanner isn't available on this device"), currentStrings().mubarTitle) }
                }.onFailure { NexNotifier.warning(now("Pemindai QR tidak tersedia di perangkat ini", "QR scanner isn't available on this device"), currentStrings().mubarTitle) }
            }.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(NexIcons.QrCode, null, tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(tt("Pindai QR", "Scan QR"), color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexGlassButton(tt("Batal", "Cancel"), onDismiss, Modifier.weight(1f), primary = false, height = 46.dp)
            NexGlassButton(tt("Gabung", "Join"), {
                if (parseJoinInput(input) == null) NexNotifier.warning(now("Kode atau tautan bukan undangan Nexrify", "That code or link isn't a Nexrify invite"), currentStrings().mubarTitle)
                else onJoin(input)
            }, Modifier.weight(1f), primary = true, height = 46.dp)
        }
    }
}

/* ============================================================
 * Halaman ruang
 * ============================================================ */

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun RoomPage(viewModel: MusicViewModel, room: MubarRoom, onBack: () -> Unit, onLeft: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val mgr = remember { MubarManager.getInstance() }
    val messages by mgr.messages.collectAsState()
    val scope = rememberCoroutineScope()
    val myUid = AccountManager.getInstance().user.collectAsState().value?.id.orEmpty()
    val isHost = room.hostUid == myUid
    val canControl = isHost || room.everyoneControls
    val host = room.members.firstOrNull { it.uid == room.hostUid }

    var menuOpen by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var showRequests by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var kickPick by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf(false) }
    var editDesc by remember { mutableStateOf(false) }
    var editMax by remember { mutableStateOf(false) }
    var profileUser by remember { mutableStateOf<String?>(null) }
    var chatOpen by remember { mutableStateOf(true) }

    // Posisi lagu berjalan dari waktu server, diperbarui tiap 0,5 detik.
    var tick by remember { mutableStateOf(mgr.serverNowMs()) }
    LaunchedEffect(room.track?.id, room.startedAt, room.paused) {
        while (true) { tick = mgr.serverNowMs(); delay(500L) }
    }
    val dur = (room.track?.durationSec ?: 0) * 1000L
    val pos = room.positionAt(tick).coerceIn(0L, dur.coerceAtLeast(0L))

    fun act(block: suspend () -> Unit) {
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { NexNotifier.warning(errText(e), currentStrings().mubarTitle) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Header
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(NexIcons.ArrowBack, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(room.name, style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (room.desc.isNotBlank()) Text(room.desc, color = colors.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                Box(Modifier.size(42.dp).clip(CircleShape).clickable { menuOpen = true }, contentAlignment = Alignment.Center) {
                    Icon(NexIcons.MoreHoriz, null, tint = colors.textPrimary, modifier = Modifier.size(24.dp))
                }
                NexTransparentDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    GlassDropdownContainer(modifier = Modifier.width(270.dp)) {
                        Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState())) {
                            if (isHost) {
                                NexMenuRow(NexIcons.Edit, tt("Nama ruang", "Room name"), { menuOpen = false; editName = true })
                                NexMenuRow(NexIcons.Edit, tt("Deskripsi", "Description"), { menuOpen = false; editDesc = true })
                                NexMenuRow(NexIcons.Group, tt("Batas anggota", "Member limit"), { menuOpen = false; editMax = true }, value = "${room.maxMembers}")
                                HorizontalDivider(color = colors.border.copy(alpha = 0.4f))
                                NexMenuRow(NexIcons.Headphones, tt("Tampilkan di Ruang aktif", "Show in Active rooms"), { act { mgr.updateSettings(listed = !room.listed) } }, checked = room.listed)
                                NexMenuRow(NexIcons.PlayArrow, tt("Semua boleh mengatur musik", "Everyone can control music"), { act { mgr.updateSettings(everyoneControls = !room.everyoneControls) } }, checked = room.everyoneControls)
                                NexMenuRow(NexIcons.Download, tt("Anggota boleh minta lagu", "Members can request songs"), { act { mgr.updateSettings(allowRequests = !room.allowRequests) } }, checked = room.allowRequests)
                                HorizontalDivider(color = colors.border.copy(alpha = 0.4f))
                                NexMenuRow(NexIcons.Person, tt("Keluarkan anggota", "Remove members"), { menuOpen = false; kickPick = true }, enabled = room.members.size > 1)
                                NexMenuRow(NexIcons.QrCode, tt("Ganti kode", "Change code"), {
                                    menuOpen = false
                                    act { mgr.newCode(); NexNotifier.success(now("Kode baru dibuat. Kode lama tidak berlaku lagi.", "New code created. The old one no longer works."), currentStrings().mubarTitle) }
                                })
                                HorizontalDivider(color = colors.border.copy(alpha = 0.4f))
                                NexMenuRow(NexIcons.Close, tt("Akhiri ruang", "End room"), { menuOpen = false; confirmEnd = true }, danger = true)
                            }
                            NexMenuRow(NexIcons.Logout, tt("Keluar", "Leave"), { menuOpen = false; confirmLeave = true }, danger = true)
                        }
                    }
                }
            }
        }

        // Sedang diputar
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(104.dp).clip(RoundedCornerShape(10.dp)).background(colors.card), contentAlignment = Alignment.Center) {
                val th = room.track?.thumb.orEmpty()
                if (th.isNotBlank()) AsyncImage(th, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(NexIcons.Headphones, null, tint = colors.textMuted, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(room.track?.title ?: tt("Belum ada lagu", "No song yet"), color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(room.track?.artist ?: if (canControl) tt("Tambah lagu untuk mulai", "Add a song to start") else tt("Menunggu host memilih lagu", "Waiting for the host to pick a song"), color = colors.textMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (room.track != null) {
                    Spacer(Modifier.height(10.dp))
                    if (canControl) {
                        var drag by remember { mutableStateOf<Float?>(null) }
                        Slider(
                            value = drag ?: if (dur > 0) pos.toFloat() / dur else 0f,
                            onValueChange = { drag = it },
                            onValueChangeFinished = { drag?.let { f -> act { mgr.seek((f * dur).toLong()) } }; drag = null },
                            colors = SliderDefaults.colors(thumbColor = colors.textPrimary, activeTrackColor = colors.textPrimary, inactiveTrackColor = colors.textPrimary.copy(alpha = 0.15f)),
                            modifier = Modifier.height(24.dp)
                        )
                    } else {
                        LinearProgressIndicator(progress = if (dur > 0) pos.toFloat() / dur else 0f, color = colors.textPrimary, trackColor = colors.textPrimary.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)))
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text(fmtTime(pos), color = colors.textMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(fmtTime(dur), color = colors.textMuted, fontSize = 12.sp)
                    }
                }
            }
            if (canControl && room.track != null) {
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(colors.textPrimary).clickable { act { if (room.paused) mgr.play() else mgr.pause() } }, contentAlignment = Alignment.Center) {
                        Icon(if (room.paused) NexIcons.PlayArrow else NexIcons.Pause, null, tint = colors.background, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.size(40.dp).clip(CircleShape).background(colors.card).clickable { act { mgr.next() } }, contentAlignment = Alignment.Center) {
                        Icon(SkipNextIcon, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }

        val controlLine = when {
            isHost -> tt("Kamu yang mengatur musik", "You control the music")
            room.everyoneControls -> tt("Semua anggota bisa mengatur musik", "Everyone can control the music")
            else -> tt("@${host?.username ?: ""} yang mengatur musik", "@${host?.username ?: ""} controls the music")
        }
        Text(controlLine, color = colors.textMuted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))

        // Anggota
        Text(tt("${room.members.size}/${room.maxMembers} pendengar", "${room.members.size}/${room.maxMembers} listening"), color = colors.textMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(room.members, key = { it.uid }) { m -> MemberChip(m, m.uid == room.hostUid, m.uid == myUid) { profileUser = m.username } }
        }

        // Aksi
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            item { ActionCircle(NexIcons.QueueMusic, tt("Berikutnya", "Up next"), if (room.queue.isNotEmpty()) room.queue.size else 0) { showQueue = true } }
            if (canControl || room.allowRequests) item {
                ActionCircle(NexIcons.Add, tt("Tambah lagu", "Add song")) { showPicker = true }
            }
            if (canControl && room.allowRequests) item { ActionCircle(NexIcons.Download, tt("Permintaan", "Requests"), room.requestCount) { showRequests = true } }
            item { ActionCircle(NexIcons.Share, tt("Undang", "Invite")) { showInvite = true } }
            item { ActionCircle(NexIcons.Group, tt("Anggota", "Members")) { showMembers = true } }
            item { ActionCircle(NexIcons.History, tt("Riwayat", "History")) { showHistory = true } }
        }
        HorizontalDivider(color = colors.border.copy(alpha = 0.5f), modifier = Modifier.padding(top = 10.dp))

        // Chat ruang (hanya anggota ruang ini; terpisah dari Obrolan Umum)
        Row(Modifier.fillMaxWidth().clickable { chatOpen = !chatOpen }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tt("Obrolan ruang", "Room chat"), color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(if (chatOpen) NexIcons.KeyboardArrowDown else NexIcons.KeyboardArrowUp, null, tint = colors.textMuted)
        }
        if (chatOpen) RoomChat(room = room, messages = messages, myUid = myUid, isHost = isHost, modifier = Modifier.weight(1f).fillMaxWidth())
        else Spacer(Modifier.weight(1f))
    }

    // ---- sheet & dialog ----
    if (showQueue) QueueSheet(room, canControl, onDismiss = { showQueue = false },
        onPlay = { q -> act { mgr.queuePlay(q.qid) } }, onRemove = { q -> act { mgr.queueRemove(q.qid) } })
    if (showPicker) MubarPickerSheet(viewModel, onDismiss = { showPicker = false }, onPick = { t ->
        showPicker = false
        act {
            if (canControl) { if (room.track == null) mgr.pick(t) else mgr.queueAdd(t); NexNotifier.success(now("Ditambahkan: ${t.title}", "Added: ${t.title}"), currentStrings().mubarTitle) }
            else { mgr.requestSong(t); NexNotifier.success(now("Permintaan terkirim ke host", "Request sent to the host"), currentStrings().mubarTitle) }
        }
    })
    if (showRequests) RequestsSheet(room, onDismiss = { showRequests = false }, onResolve = { id, mode -> act { mgr.resolveRequest(id, mode) } })
    if (showInvite) InviteSheet(room, onDismiss = { showInvite = false })
    if (showMembers) MembersSheet(room, myUid, isHost, onDismiss = { showMembers = false }, onProfile = { profileUser = it }, onKick = { uid -> act { mgr.kick(uid) } })
    if (showHistory) HistorySheet(room, canControl, onDismiss = { showHistory = false }, onReplay = { t ->
        showHistory = false
        act { if (room.track == null) mgr.pick(t.toTrack()) else mgr.queueAdd(t.toTrack()) }
    })
    if (kickPick) MembersSheet(room, myUid, true, onDismiss = { kickPick = false }, onProfile = { profileUser = it }, onKick = { uid -> kickPick = false; act { mgr.kick(uid) } }, kickMode = true)
    if (editName) TextEditDialog(tt("Nama ruang", "Room name"), room.name, 40, onDismiss = { editName = false }) { v -> editName = false; if (v.isNotBlank()) act { mgr.updateSettings(name = v) } }
    if (editDesc) TextEditDialog(tt("Deskripsi", "Description"), room.desc, 120, onDismiss = { editDesc = false }) { v -> editDesc = false; act { mgr.updateSettings(desc = v) } }
    if (editMax) TextEditDialog(tt("Batas anggota (2–50)", "Member limit (2–50)"), room.maxMembers.toString(), 2, numeric = true, onDismiss = { editMax = false }) { v ->
        editMax = false
        val n = v.toIntOrNull()
        if (n == null || n !in 2..50) NexNotifier.warning(now("Isi angka 2 sampai 50", "Enter a number from 2 to 50"), currentStrings().mubarTitle)
        else act { mgr.updateSettings(maxMembers = n) }
    }
    if (confirmEnd) NexConfirmDialog(
        title = tt("Akhiri ruang?", "End room?"),
        text = tt("Ruang ditutup untuk semua anggota. Aksi ini tidak bisa dibatalkan.", "The room closes for everyone. This can't be undone."),
        confirmText = tt("Akhiri", "End"), danger = true, icon = NexIcons.Close,
        onConfirm = { confirmEnd = false; act { mgr.endRoom(); onLeft() } }, onDismiss = { confirmEnd = false }
    )
    if (confirmLeave) NexConfirmDialog(
        title = tt("Keluar dari ruang?", "Leave the room?"),
        text = if (isHost && room.members.size > 1) tt("Kamu host. Host akan berpindah ke anggota lain.", "You're the host. Hosting passes to another member.") else tt("Kamu bisa bergabung lagi dengan kode atau QR.", "You can rejoin with the code or QR."),
        confirmText = tt("Keluar", "Leave"), danger = true, icon = NexIcons.Logout,
        onConfirm = { confirmLeave = false; act { mgr.leave(); onLeft() } }, onDismiss = { confirmLeave = false }
    )
    profileUser?.let { u ->
        ChatProfileSheet(username = u, isMe = false, isMuted = false, onMention = {}, onToggleMute = {}, onDismiss = { profileUser = null }, showActions = false, showMention = false)
    }
}

private fun MubarTrack.toTrackLocal() = toTrack()

@Composable
private fun MemberChip(m: MubarMember, isHost: Boolean, isMe: Boolean, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val name = m.display.ifBlank { m.username }
    Column(Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.TopEnd) {
            ChatAvatar(m.uid, m.av, name, 56.dp)
            if (isHost) Box(Modifier.size(20.dp).clip(CircleShape).background(Color(0xFF1B1B1B)), contentAlignment = Alignment.Center) {
                Icon(NexIcons.Crown, null, tint = Color(0xFFF7B733), modifier = Modifier.size(12.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(if (isMe) tt("Kamu", "You") else name, color = colors.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ActionCircle(icon: ImageVector, label: String, badge: Int = 0, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Column(Modifier.width(76.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(colors.card), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = colors.textPrimary, modifier = Modifier.size(26.dp))
            }
            if (badge > 0) Box(Modifier.size(20.dp).clip(CircleShape).background(colors.textPrimary), contentAlignment = Alignment.Center) {
                Text(if (badge > 9) "9+" else "$badge", color = colors.background, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = colors.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/* ---------------- chat ruang ---------------- */

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoomChat(room: MubarRoom, messages: List<MubarMsg>, myUid: String, isHost: Boolean, modifier: Modifier) {
    val colors = NexrifyAppTheme.colors
    val mgr = remember { MubarManager.getInstance() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<MubarMsg?>(null) }
    var menuMsg by remember { mutableStateOf<MubarMsg?>(null) }

    LaunchedEffect(messages.lastOrNull()?.seq) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex) }

    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                Text(tt("Belum ada pesan.", "No messages yet."), color = colors.textMuted, modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(messages, key = { it.seq }) { m ->
                        if (m.system.isNotEmpty()) {
                            val who = m.display.ifBlank { m.username }
                            val line = when (m.system) {
                                "join" -> tt("$who bergabung", "$who joined")
                                "left" -> tt("$who keluar", "$who left")
                                "kick" -> tt("$who mengeluarkan ${m.target}", "$who removed ${m.target}")
                                "pick" -> tt("$who memutar ${m.text}", "$who played ${m.text}")
                                "add" -> tt("$who menambahkan ${m.text}", "$who added ${m.text}")
                                "host" -> tt("${m.target.ifBlank { who }} sekarang host", "${m.target.ifBlank { who }} is now the host")
                                else -> ""
                            }
                            if (line.isNotBlank()) Text(line, color = colors.textMuted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        } else {
                            val mine = m.uid == myUid
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                                if (!mine) { ChatAvatar(m.uid, m.av, m.display.ifBlank { m.username }, 30.dp); Spacer(Modifier.width(8.dp)) }
                                Column(
                                    Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(14.dp)).background(if (mine) colors.textPrimary.copy(alpha = 0.16f) else colors.card)
                                        .combinedClickable(onClick = {}, onLongClick = { if (!m.deleted) menuMsg = m }).padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    if (!mine) Text(m.display.ifBlank { m.username }, color = colors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    m.reply?.let { r -> Text("↩ ${if (r.deleted) tt("Pesan dihapus", "Deleted message") else "@${r.username}: ${r.text}"}", color = colors.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    Text(if (m.deleted) tt("Pesan ini telah dihapus", "This message was deleted") else m.text, color = if (m.deleted) colors.textMuted else colors.textPrimary, fontSize = 14.sp)
                                    if (m.reactions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                                        m.reactions.forEach { (e, u) -> Text("$e ${u.size}", fontSize = 12.sp, color = colors.textPrimary) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        replyTo?.let { r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("↩ @${r.username}: ${r.text}", color = colors.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(NexIcons.Close, null, tint = colors.textMuted, modifier = Modifier.size(18.dp).clickable { replyTo = null })
            }
        }
        Row(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(colors.card).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = input, onValueChange = { input = it.take(300) }, textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp), cursorBrush = SolidColor(colors.textPrimary),
                    maxLines = 3, modifier = Modifier.weight(1f),
                    decorationBox = { inner -> Box { if (input.isEmpty()) Text(tt("Tulis pesan", "Write a message"), color = colors.textMuted); inner() } }
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (input.isBlank()) colors.card else colors.textPrimary).clickable(enabled = input.isNotBlank()) {
                    val text = input.trim(); val rt = replyTo
                    input = ""; replyTo = null
                    scope.launch { runCatching { mgr.send(text, rt?.seq) }.onFailure { NexNotifier.warning(now("Pesan gagal terkirim", "Message failed to send"), currentStrings().mubarTitle) } }
                },
                contentAlignment = Alignment.Center
            ) { Icon(NexIcons.Send, null, tint = if (input.isBlank()) colors.textMuted else colors.background, modifier = Modifier.size(20.dp)) }
        }
    }

    menuMsg?.let { m ->
        NexDialogCard(icon = NexIcons.ChatBubbleOutline, title = tt("Pesan", "Message"), onDismiss = { menuMsg = null }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                id.nexrify.music.data.chat.CHAT_EMOJIS_QUICK.forEach { e ->
                    Text(e, fontSize = 24.sp, modifier = Modifier.clip(CircleShape).clickable { menuMsg = null; scope.launch { runCatching { mgr.react(m.seq, e) } } }.padding(4.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            SheetRow(NexIcons.Reply, tt("Balas", "Reply")) { replyTo = m; menuMsg = null }
            SheetRow(NexIcons.Copy, tt("Salin", "Copy")) { clipboard.setText(AnnotatedString(m.text)); menuMsg = null }
            if (m.uid == myUid || isHost) SheetRow(NexIcons.Trash, tt("Hapus", "Delete"), danger = true) { menuMsg = null; scope.launch { runCatching { mgr.delete(m.seq) } } }
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val c = if (danger) Color(0xFFFF5A5F) else colors.textPrimary
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = c, fontSize = 15.sp)
    }
}

/* ---------------- sheet: antrean, permintaan, anggota, riwayat, undang ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackRow(t: MubarTrack, trailing: @Composable RowScope.() -> Unit) {
    val colors = NexrifyAppTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(colors.card)) {
            if (t.thumb.isNotBlank()) AsyncImage(t.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = colors.textMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(room: MubarRoom, canControl: Boolean, onDismiss: () -> Unit, onPlay: (MubarTrack) -> Unit, onRemove: (MubarTrack) -> Unit) {
    val colors = NexrifyAppTheme.colors
    NexModalSheet(onDismissRequest = onDismiss, containerColor = colors.background, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(tt("Berikutnya", "Up next"), color = colors.textPrimary, style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(10.dp))
            if (room.queue.isEmpty()) Text(tt("Antrean kosong.", "The queue is empty."), color = colors.textMuted, modifier = Modifier.padding(vertical = 20.dp))
            LazyColumn {
                items(room.queue, key = { it.qid }) { q ->
                    TrackRow(q) {
                        if (canControl) {
                            Icon(NexIcons.PlayArrow, null, tint = colors.textPrimary, modifier = Modifier.size(28.dp).clip(CircleShape).clickable { onPlay(q) }.padding(2.dp))
                            Spacer(Modifier.width(8.dp))
                            Icon(NexIcons.Trash, null, tint = colors.textMuted, modifier = Modifier.size(24.dp).clip(CircleShape).clickable { onRemove(q) }.padding(2.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RequestsSheet(room: MubarRoom, onDismiss: () -> Unit, onResolve: (String, String) -> Unit) {
    val colors = NexrifyAppTheme.colors
    NexModalSheet(onDismissRequest = onDismiss, containerColor = colors.background, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(tt("Permintaan lagu", "Song requests"), color = colors.textPrimary, style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(10.dp))
            if (room.requests.isEmpty()) Text(tt("Belum ada permintaan.", "No requests yet."), color = colors.textMuted, modifier = Modifier.padding(vertical = 20.dp))
            LazyColumn {
                items(room.requests, key = { it.id }) { r ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        TrackRow(r.track) {}
                        Text(tt("Diminta @${r.username}", "Requested by @${r.username}"), color = colors.textMuted, fontSize = 12.sp)
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NexGlassButton(tt("Putar", "Play"), { onResolve(r.id, "now") }, Modifier.weight(1f), primary = true, height = 40.dp)
                            NexGlassButton(tt("Antrean", "Queue"), { onResolve(r.id, "queue") }, Modifier.weight(1f), primary = false, height = 40.dp)
                            NexGlassButton(tt("Tolak", "Decline"), { onResolve(r.id, "reject") }, Modifier.weight(1f), primary = false, height = 40.dp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MembersSheet(room: MubarRoom, myUid: String, isHost: Boolean, onDismiss: () -> Unit, onProfile: (String) -> Unit, onKick: (String) -> Unit, kickMode: Boolean = false) {
    val colors = NexrifyAppTheme.colors
    var confirm by remember { mutableStateOf<MubarMember?>(null) }
    NexModalSheet(onDismissRequest = onDismiss, containerColor = colors.background, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(
                if (kickMode) tt("Keluarkan anggota", "Remove members") else tt("Anggota (${room.members.size}/${room.maxMembers})", "Members (${room.members.size}/${room.maxMembers})"),
                color = colors.textPrimary, style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn {
                items(room.members, key = { it.uid }) { m ->
                    val name = m.display.ifBlank { m.username }
                    val host = m.uid == room.hostUid
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { if (kickMode && m.uid != myUid) confirm = m else onProfile(m.username) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ChatAvatar(m.uid, m.av, name, 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (m.uid == myUid) "$name (${tt("Kamu", "You")})" else name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@${m.username}", color = colors.textMuted, fontSize = 12.sp)
                        }
                        if (host) Icon(NexIcons.Crown, null, tint = Color(0xFFF7B733), modifier = Modifier.size(18.dp))
                        else if (isHost && m.uid != myUid) Text(tt("Keluarkan", "Remove"), color = Color(0xFFFF5A5F), fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { confirm = m }.padding(8.dp))
                    }
                }
            }
        }
    }
    confirm?.let { m ->
        NexConfirmDialog(
            title = tt("Keluarkan ${m.display.ifBlank { m.username }}?", "Remove ${m.display.ifBlank { m.username }}?"),
            text = tt("Anggota ini tidak bisa masuk lagi dengan kode yang sama. Ganti kode kalau perlu.", "They can't rejoin with the same code. Change the code if needed."),
            confirmText = tt("Keluarkan", "Remove"), danger = true, icon = NexIcons.Person,
            onConfirm = { confirm = null; onKick(m.uid) }, onDismiss = { confirm = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistorySheet(room: MubarRoom, canControl: Boolean, onDismiss: () -> Unit, onReplay: (MubarTrack) -> Unit) {
    val colors = NexrifyAppTheme.colors
    NexModalSheet(onDismissRequest = onDismiss, containerColor = colors.background, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(tt("Riwayat lagu", "Song history"), color = colors.textPrimary, style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(10.dp))
            if (room.history.isEmpty()) Text(tt("Belum ada lagu yang selesai diputar.", "No songs have played yet."), color = colors.textMuted, modifier = Modifier.padding(vertical = 20.dp))
            LazyColumn {
                items(room.history.size) { i ->
                    val t = room.history[i]
                    TrackRow(t) {
                        if (canControl) Icon(NexIcons.Add, null, tint = colors.textPrimary, modifier = Modifier.size(28.dp).clip(CircleShape).clickable { onReplay(t) }.padding(3.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InviteSheet(room: MubarRoom, onDismiss: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val link = roomLink(room.joinCode)
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    val qr = remember(room.joinCode) { QrCode.bitmap(link, 640) }
    NexModalSheet(onDismissRequest = onDismiss, containerColor = colors.background, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScrollCompat().padding(horizontal = 20.dp).padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tt("Undang ke ruang", "Invite to room"), color = colors.textPrimary, style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(12.dp))
            Text(prettyCode(room.joinCode), color = colors.textPrimary, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.size(220.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(10.dp), contentAlignment = Alignment.Center) {
                if (qr != null) Image(qr.asImageBitmap(), tt("QR undangan ruang", "Room invite QR"), Modifier.fillMaxSize())
            }
            if (!room.listed) Text(tt("Ruang privat: hanya yang punya kode atau QR ini yang bisa masuk.", "Private room: only people with this code or QR can join."), color = colors.textMuted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(18.dp))
            NexGlassButton(tt("Bagikan tautan", "Share link"), {
                val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, tt0("Gabung ruang Dengar Bersama \"${room.name}\" di Nexrify: $link\nKode: ${prettyCode(room.joinCode)}", "Join the Listen Together room \"${room.name}\" on Nexrify: $link\nCode: ${prettyCode(room.joinCode)}")) }
                ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, Modifier.fillMaxWidth(), primary = true, height = 52.dp)
            Spacer(Modifier.height(10.dp))
            NexGlassButton(tt("Salin kode", "Copy code"), {
                clipboard.setText(AnnotatedString(room.joinCode)); NexNotifier.success(currentStrings().mubarCodeCopied, currentStrings().mubarTitle)
            }, Modifier.fillMaxWidth(), primary = false, height = 52.dp)
            Spacer(Modifier.height(10.dp))
            NexGlassButton(tt("Kirim ke Obrolan Umum", "Send to Global Chat"), {
                if (!sharing) {
                    sharing = true
                    scope.launch {
                        try {
                            ChatManager.getInstance().shareRoom()
                            NexNotifier.success(now("Kartu ruang dikirim ke Obrolan Umum", "Room card sent to Global Chat"), currentStrings().mubarTitle)
                            onDismiss()
                        } catch (e: CancellationException) { throw e }
                        catch (e: Throwable) {
                            val code = (e as? AccountError)?.code
                            NexNotifier.warning(
                                when (code) {
                                    "forbidden" -> now("Hanya host yang bisa membagikan ruang privat", "Only the host can share a private room")
                                    "chat_banned" -> now("Kamu dibatasi mengirim di Obrolan Umum", "You're restricted from posting in Global Chat")
                                    "rate_limited" -> now("Terlalu sering, coba lagi sebentar", "Too many attempts, try again shortly")
                                    else -> now("Gagal membagikan ruang. Coba lagi.", "Couldn't share the room. Try again.")
                                }, currentStrings().mubarTitle
                            )
                        } finally { sharing = false }
                    }
                }
            }, Modifier.fillMaxWidth(), primary = false, height = 52.dp)
        }
    }
}

private fun tt0(id: String, en: String) = now(id, en)

@Composable
private fun TextEditDialog(title: String, initial: String, maxLen: Int, numeric: Boolean = false, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val colors = NexrifyAppTheme.colors
    var v by remember { mutableStateOf(initial) }
    NexDialogCard(icon = NexIcons.Edit, title = title, onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.card).padding(horizontal = 14.dp, vertical = 12.dp)) {
            BasicTextField(
                value = v, onValueChange = { v = it.take(maxLen) }, singleLine = true,
                textStyle = TextStyle(color = colors.textPrimary, fontSize = 16.sp), cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) androidx.compose.ui.text.input.KeyboardType.Number else androidx.compose.ui.text.input.KeyboardType.Text),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexGlassButton(tt("Batal", "Cancel"), onDismiss, Modifier.weight(1f), primary = false, height = 46.dp)
            NexGlassButton(tt("Simpan", "Save"), { onSave(v.trim()) }, Modifier.weight(1f), primary = true, height = 46.dp)
        }
    }
}
