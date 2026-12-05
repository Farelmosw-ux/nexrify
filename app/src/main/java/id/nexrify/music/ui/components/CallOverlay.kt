package id.nexrify.music.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import id.nexrify.music.ui.theme.NexrifyAppTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.rememberCoroutineScope
import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.call.CallMember
import id.nexrify.music.data.call.CallPeer
import id.nexrify.music.data.chat.ChatManager
import id.nexrify.music.data.call.CallNav
import id.nexrify.music.data.call.CallManager
import id.nexrify.music.data.call.CallPhase
import id.nexrify.music.i18n.S
import id.nexrify.music.i18n.currentStrings
import id.nexrify.music.ui.icons.NexIcons

private val CALL_BG = Color(0xFF0E0E10)
private val CALL_GREEN = Color(0xFF16A34A)
private val CALL_RED = Color(0xFFE5484D)
private val CALL_BTN = Color(0xFF2A2A2E)

/** Teks keterangan untuk kode galat/hasil panggilan dari [CallManager.errors] atau server. */
fun callErrText(code: String): String {
    val s = currentStrings()
    return when (code) {
        "call_busy" -> s.callErrBusy
        "call_busy_me" -> s.callErrBusyMe
        "call_not_allowed" -> s.callErrNotAllowed
        "dm_blocked" -> s.dmErrBlocked
        "call_declined" -> s.callDeclined
        "call_unanswered" -> s.callUnanswered
        "call_failed" -> s.callErrFailed
        "call_noaudio" -> s.callErrNoAudio
        "call_add_wait" -> s.callAddWait
        "call_full" -> s.callFull
        "call_server" -> s.callErrServer
        "network" -> s.dmNoNetworkErr
        "rate_limited" -> s.dmSlowDown
        "chat_banned" -> s.dmBannedErr
        else -> s.dmGenericErr
    }
}

/**
 * Mengembalikan fungsi yang memastikan izin mikrofon sebelum menjalankan [onGranted]: langsung kalau sudah diizinkan,
 * kalau belum meminta izin dulu.
 */
@Composable
fun rememberMicPermission(onGranted: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onGranted)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) latest() else NexNotifier.warning(currentStrings().callMicNeeded, currentStrings().callTitle)
    }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) latest()
        else launcher.launch(Manifest.permission.RECORD_AUDIO)
    }
}

private fun clock(sec: Int): String =
    if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, (sec % 3600) / 60, sec % 60) else "%02d:%02d".format(sec / 60, sec % 60)

@Composable
private fun memberStatus(st: String): String = when (st) {
    "calling" -> S.callOutgoing
    "ringing" -> S.callRinging
    "busy" -> S.callBusyStatus
    "connecting" -> S.callConnecting
    else -> ""
}

/** Tampilan panggilan: layar penuh (dialog) saat masuk, keluar, dan berlangsung; bisa diperkecil menjadi bilah hijau di atas. */
@Composable
fun CallOverlay() {
    val cm = remember { CallManager.getInstance() }
    val phase by cm.phase.collectAsState()
    val peer by cm.peer.collectAsState()
    val members by cm.members.collectAsState()
    val muted by cm.muted.collectAsState()
    val speaker by cm.speaker.collectAsState()
    val seconds by cm.seconds.collectAsState()
    val answerReq by CallNav.answerRequested.collectAsState()
    val inPip by id.nexrify.music.data.call.CallPip.inPip.collectAsState()
    val ctx = LocalContext.current
    var askPip by remember { mutableStateOf(false) }
    var minimized by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val answer = rememberMicPermission { cm.accept() }

    LaunchedEffect(phase) { if (phase == CallPhase.IDLE || phase == CallPhase.INCOMING) minimized = false; if (phase == CallPhase.IDLE) showAdd = false }
    // Tombol Jawab di notifikasi: jawab otomatis begitu panggilan masuk sudah terbaca (atau batalkan permintaan kalau tak kunjung datang).
    LaunchedEffect(answerReq, phase) {
        if (!answerReq) return@LaunchedEffect
        if (phase == CallPhase.INCOMING) {
            CallNav.answerRequested.value = false
            answer()
        } else {
            kotlinx.coroutines.delay(20_000L)
            CallNav.answerRequested.value = false
        }
    }
    LaunchedEffect(Unit) { cm.errors.collect { code ->
        val d = cm.lastDetail.take(120)
        NexNotifier.warning(callErrText(code) + if (d.isNotBlank() && code != "call_busy" && code != "call_add_wait" && code != "call_full") "\n($d)" else "", currentStrings().callTitle)
    } }

    val p = peer
    // Panggilan sudah berakhir tetapi jendela mini (PiP) belum tertutup: tutupi dengan latar polos, jangan tampilkan obrolan.
    if ((phase == CallPhase.IDLE || p == null) && inPip) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) { Box(Modifier.fillMaxSize().background(Color(0xFF0F161B))) }
        return
    }
    if (phase == CallPhase.IDLE || p == null) return

    // Minta izin PiP sekali, begitu telepon tersambung dan izinnya belum aktif.
    LaunchedEffect(phase) {
        if (phase != CallPhase.ACTIVE) return@LaunchedEffect
        val prefs = ctx.getSharedPreferences("nex_call", android.content.Context.MODE_PRIVATE)
        if (!id.nexrify.music.data.call.CallPip.allowed(ctx) && !prefs.getBoolean("pip_asked", false)) {
            prefs.edit().putBoolean("pip_asked", true).apply()
            askPip = true
        }
    }
    if (askPip) {
        val en = currentStrings().english
        NexAlertDialog(
            onDismissRequest = { askPip = false },
            title = { Text(if (en) "Allow picture-in-picture" else "Izinkan picture-in-picture") },
            text = { Text(if (en) "So the call keeps showing in a small window when you leave the app." else "Biar telepon tetap tampil di jendela kecil waktu kamu keluar dari aplikasi.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    askPip = false
                    val pkg = android.net.Uri.parse("package:" + ctx.packageName)
                    runCatching {
                        ctx.startActivity(android.content.Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", pkg).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.recoverCatching {
                        ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text(if (en) "Open settings" else "Buka pengaturan") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { askPip = false }) { Text(if (en) "Later" else "Nanti") } }
        )
    }

    // Jendela kecil PiP: foto lawan bicara di tengah, foto sendiri kecil di pojok kanan bawah.
    if (inPip) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            PipCallView(uid = p.uid, av = p.av, name = p.display.ifBlank { p.username })
        }
        return
    }
    val group = members.size > 1
    val title = if (group) members.joinToString(", ") { it.peer.display.ifBlank { it.peer.username } } else p.display.ifBlank { p.username }
    val primaryState = members.firstOrNull { it.peer.uid == p.uid }?.state ?: "calling"
    val status = when (phase) {
        CallPhase.INCOMING -> S.callIncoming
        CallPhase.ACTIVE -> if (group) clock(seconds) + "  ·  " + S.callParticipants(members.size + 1) else clock(seconds)
        else -> memberStatus(primaryState).ifBlank { S.callConnecting }
    }

    if (minimized && phase != CallPhase.INCOMING) {
        Row(
            Modifier.fillMaxWidth().background(CALL_GREEN).statusBarsPadding().clickable { minimized = false }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(NexIcons.Phone, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("$title  ·  $status", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).clickable { cm.hangup() }, contentAlignment = Alignment.Center) {
                Icon(NexIcons.PhoneOff, S.callHangup, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    } else {
        Dialog(
            onDismissRequest = { if (phase != CallPhase.INCOMING) minimized = true },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            CallScreen(
                phase = phase, name = title, status = status, uid = p.uid, av = p.av, members = members,
                muted = muted, speaker = speaker,
                onMinimize = { minimized = true },
                onMute = { cm.toggleMute() },
                onSpeaker = { cm.toggleSpeaker() },
                onAdd = { showAdd = true },
                onHangup = { cm.hangup() },
                onDecline = { cm.decline() },
                onAnswer = { answer() }
            )
            if (showAdd) AddToCallDialog(
                existing = members.map { it.peer.uid }.toSet(),
                onPick = { picked -> showAdd = false; cm.addParticipant(picked) },
                onDismiss = { showAdd = false }
            )
        }
    }
}

@Composable
private fun CallScreen(
    phase: CallPhase, name: String, status: String, uid: String, av: String, members: List<CallMember>,
    muted: Boolean, speaker: Boolean,
    onMinimize: () -> Unit, onMute: () -> Unit, onSpeaker: () -> Unit, onAdd: () -> Unit,
    onHangup: () -> Unit, onDecline: () -> Unit, onAnswer: () -> Unit
) {
    val ringing = phase == CallPhase.OUTGOING || phase == CallPhase.INCOMING || phase == CallPhase.CONNECTING
    val incoming = phase == CallPhase.INCOMING
    val group = members.size > 1
    val inf = rememberInfiniteTransition(label = "call")
    // Tiga cincin yang melebar bergantian di belakang foto; lebih lambat dan tipis saat sudah tersambung.
    val period = if (ringing) 2400 else 4200
    val r1 by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart), label = "r1")
    val r2 by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(period, delayMillis = period / 3, easing = LinearEasing), RepeatMode.Restart), label = "r2")
    val r3 by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(period, delayMillis = period * 2 / 3, easing = LinearEasing), RepeatMode.Restart), label = "r3")
    val blink by inf.animateFloat(0.45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "blink")
    val breathe by inf.animateFloat(0.97f, 1.03f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "breathe")

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF1B1B20), CALL_BG, Color(0xFF050506)))
        )
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // bar atas ala WhatsApp: perkecil di kiri, tambah peserta di kanan
            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                if (!incoming) {
                    Box(
                        Modifier.align(Alignment.CenterStart).size(44.dp).clip(CircleShape).clickable(onClick = onMinimize),
                        contentAlignment = Alignment.Center
                    ) { Icon(NexIcons.ArrowBack, S.callMinimize, tint = Color.White, modifier = Modifier.size(22.dp)) }
                }
                Text(
                    "Nexrify · " + (if (group) currentStrings().callGroupTitle else currentStrings().callTitle),
                    color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1
                )
                if (phase == CallPhase.ACTIVE) {
                    Box(
                        Modifier.align(Alignment.CenterEnd).size(44.dp).clip(CircleShape).clickable(onClick = onAdd),
                        contentAlignment = Alignment.Center
                    ) { Icon(NexIcons.Group, S.callAdd, tint = Color.White, modifier = Modifier.size(24.dp)) }
                }
            }

            Spacer(Modifier.height(18.dp))
            // nama dan status di atas, seperti WhatsApp
            Text(name, color = Color.White, fontSize = if (group) 22.sp else 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                status,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = if (phase == CallPhase.ACTIVE) 18.sp else 16.sp,
                fontWeight = if (phase == CallPhase.ACTIVE) FontWeight.Medium else FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(if (phase == CallPhase.ACTIVE) 1f else blink)
            )

            if (group) {
                Spacer(Modifier.height(20.dp))
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    members.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { m -> MemberTile(m, Modifier.weight(1f)) }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(0.6f))
                // foto dengan cincin denyut
                Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                    listOf(r1, r2, r3).forEach { t ->
                        Box(
                            Modifier.size(150.dp).scale(1f + t * 0.75f).alpha((1f - t) * (if (ringing) 0.40f else 0.16f))
                                .border(2.dp, Color.White, CircleShape)
                        )
                    }
                    Box(
                        Modifier.size(156.dp).scale(if (ringing) 1f else breathe).clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f)).border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) { ChatAvatar(uid, av, name, 148.dp) }
                }
                Spacer(Modifier.weight(1f))
            }

            if (incoming) {
                Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    RoundCallButton(NexIcons.PhoneOff, S.callDecline, CALL_RED, size = 76.dp) { onDecline() }
                    RoundCallButton(NexIcons.Phone, S.callAnswer, CALL_GREEN, size = 76.dp, pulse = blink) { onAnswer() }
                }
            } else {
                // panel kontrol
                val panel = RoundedCornerShape(36.dp)
                Column(
                    Modifier.fillMaxWidth().clip(panel).background(Color.White.copy(alpha = 0.07f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), panel).padding(horizontal = 12.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RoundCallButton(NexIcons.VolumeUp, S.callSpeaker, if (speaker) Color.White else CALL_BTN, dark = speaker, size = 60.dp) { onSpeaker() }
                        RoundCallButton(NexIcons.Group, S.callAdd, CALL_BTN, size = 60.dp, enabled = phase == CallPhase.ACTIVE) { onAdd() }
                        RoundCallButton(NexIcons.Mic, if (muted) S.callUnmute else S.callMute, if (muted) Color.White else CALL_BTN, dark = muted, size = 60.dp) { onMute() }
                        RoundCallButton(NexIcons.PhoneOff, S.callHangup, CALL_RED, size = 60.dp) { onHangup() }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun MemberTile(m: CallMember, modifier: Modifier = Modifier) {
    val name = m.peer.display.ifBlank { m.peer.username }
    val st = memberStatus(m.state)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(84.dp).clip(CircleShape).border(2.dp, if (m.state == "connected") CALL_GREEN else Color.White.copy(alpha = 0.18f), CircleShape).padding(3.dp),
            contentAlignment = Alignment.Center
        ) { ChatAvatar(m.peer.uid, m.peer.av, name, 78.dp) }
        Spacer(Modifier.height(6.dp))
        Text(name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (st.isNotBlank()) Text(st, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
    }
}

/** Pilih teman atau cari lewat username untuk ditambahkan ke panggilan. Username tidak ada → "Pengguna tidak ditemukan". */
@Composable
private fun AddToCallDialog(existing: Set<String>, onPick: (CallPeer) -> Unit, onDismiss: () -> Unit) {
    val chat = remember { ChatManager.getInstance() }
    val me = AccountManager.getInstance().user.value
    var query by remember { mutableStateOf("") }
    var friends by remember { mutableStateOf<List<CallPeer>>(emptyList()) }
    var results by remember { mutableStateOf<List<CallPeer>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val page = runCatching { chat.followPage(me?.username.orEmpty(), "friends", 0) }.getOrNull()
        friends = page?.items.orEmpty().map { CallPeer(it.uid, it.username, it.display, it.av) }
    }
    LaunchedEffect(query) {
        val q = query.trim().removePrefix("@")
        if (q.length < 2) { results = emptyList(); searched = false; loading = false; return@LaunchedEffect }
        loading = true
        kotlinx.coroutines.delay(300)
        results = runCatching { chat.searchUsers(q) }.getOrDefault(emptyList())
            .filter { !it.username.equals(me?.username, true) }
            .map { CallPeer(it.uid, it.username, it.display, "") }
        searched = true
        loading = false
    }
    val list = (if (query.trim().length >= 2) results else friends).filter { it.uid !in existing && it.uid != me?.id }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF17171A))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp)).padding(18.dp)
        ) {
            Text(S.callAddTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (query.isEmpty()) Text(S.dmUsernameHint, color = Color.White.copy(alpha = 0.45f), fontSize = 14.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it.take(24) }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(10.dp))
            when {
                loading -> Text("…", color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(12.dp))
                searched && list.isEmpty() -> Text(S.dmUserNotFound, color = Color(0xFFFF8A8A), fontSize = 14.sp, modifier = Modifier.padding(12.dp))
                else -> LazyColumn(Modifier.fillMaxWidth().height(300.dp)) {
                    items(list, key = { it.uid }) { u ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(u) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ChatAvatar(u.uid, u.av, u.display.ifBlank { u.username }, 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(u.display.ifBlank { u.username }, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text("@${u.username}", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundCallButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, bg: Color,
    dark: Boolean = false, size: androidx.compose.ui.unit.Dp = 68.dp, pulse: Float = 1f, enabled: Boolean = true, onClick: () -> Unit
) {
    val color by animateColorAsState(bg, label = "btn")
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.alpha(if (enabled) 1f else 0.4f)) {
        Box(contentAlignment = Alignment.Center) {
            if (pulse < 1f) Box(Modifier.size(size + 14.dp).scale(1f + (1f - pulse) * 0.3f).alpha(pulse * 0.35f).clip(CircleShape).background(color))
            Box(Modifier.size(size).clip(CircleShape).background(color).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
                Icon(icon, label, tint = if (dark) Color.Black else Color.White, modifier = Modifier.size(size * 0.41f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = Color.White.copy(alpha = 0.82f), fontSize = 12.sp, maxLines = 1)
    }
}


@Composable
private fun PipCallView(uid: String, av: String, name: String) {
    val me by AccountManager.getInstance().user.collectAsState()
    val meBitmap = remember(me?.avatar) { decodeAvatar(me?.avatar) }
    val colors = NexrifyAppTheme.colors
    // Gaya WhatsApp: latar gelap, foto lawan bicara bulat besar di tengah, foto sendiri kecil di pojok kanan bawah.
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xFF11181C)),
        contentAlignment = Alignment.Center
    ) {
        val big = minOf(maxWidth, maxHeight) * 0.72f
        Box(
            Modifier.size(big).clip(CircleShape).background(Color(0xFF26292D)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name.trim().take(1).uppercase().ifEmpty { "?" },
                color = colors.textPrimary,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                fontSize = (big.value * 0.42f).sp
            )
            if (av.isNotEmpty() && uid.isNotEmpty() && uid != "sys") {
                coil.compose.AsyncImage(
                    model = id.nexrify.music.data.chat.ChatApi.avatarUrl(uid, av),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        val smallW = maxWidth * 0.30f
        val smallH = smallW * 1.35f
        Box(
            Modifier.align(Alignment.BottomEnd).padding(8.dp).size(smallW, smallH)
                .clip(RoundedCornerShape(8.dp)).background(Color(0xFF2B3136)),
            contentAlignment = Alignment.Center
        ) {
            if (meBitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = meBitmap,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                id.nexrify.music.ui.components.NexAvatar(me, smallW * 0.7f, showRole = false)
            }
        }
    }
}

/** Avatar persegi (sudut membulat) untuk jendela mini telepon; huruf pertama nama jadi cadangan bila belum ada foto. */
@Composable
private fun SquareAvatar(uid: String, av: String, name: String, size: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp) {
    val colors = NexrifyAppTheme.colors
    Box(
        Modifier.size(size).clip(RoundedCornerShape(corner)).background(colors.card),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.trim().take(1).uppercase().ifEmpty { "?" },
            color = colors.textPrimary,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            fontSize = (size.value * 0.42f).sp
        )
        if (av.isNotEmpty() && uid.isNotEmpty() && uid != "sys") {
            coil.compose.AsyncImage(
                model = id.nexrify.music.data.chat.ChatApi.avatarUrl(uid, av),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        }
    }
}
