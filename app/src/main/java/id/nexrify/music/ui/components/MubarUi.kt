package id.nexrify.music.ui.components

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import id.nexrify.music.data.chat.ChatMessage
import id.nexrify.music.data.chat.ChatProfile
import id.nexrify.music.data.chat.ChatReply
import id.nexrify.music.data.mubar.MubarEvent
import id.nexrify.music.data.account.AccountError
import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.chat.CHAT_EMOJIS_QUICK
import id.nexrify.music.data.chat.ChatManager
import id.nexrify.music.data.chat.FollowUser
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.mubar.MubarManager
import id.nexrify.music.data.mubar.MubarMember
import id.nexrify.music.data.mubar.MubarMsg
import id.nexrify.music.data.mubar.MubarTrack
import id.nexrify.music.i18n.S
import id.nexrify.music.i18n.currentStrings
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.viewmodel.MusicViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

internal fun MubarTrack.toTrack() = Track(
    id = id,
    url = url.ifBlank { "https://music.youtube.com/watch?v=$id" },
    title = title,
    artist = artist,
    thumbnailUrl = thumb,
    durationSeconds = durationSec.toLong()
)

private fun tr(id: String, en: String) = if (currentStrings().english) en else id

/**
 * Host: dipasang sekali di root app. Menjaga sinkronisasi lagu bersama (lagu, play/pause, posisi),
 * dan memberi tahu saat ruang berakhir atau anggota keluar-masuk. Layar ruangnya sendiri ada di DengarBersamaScreen.
 */
@Composable
fun MubarHost(viewModel: MusicViewModel) {
    val mgr = remember { MubarManager.getInstance() }
    val room by mgr.room.collectAsState()
    var wasIn by remember { mutableStateOf(false) }

    // Kontrol pemutar lokal dikunci selama di ruang (host / pengontrol mengatur lewat layar ruang); keluar menghentikan lagu bersama.
    LaunchedEffect(room != null) {
        viewModel.setMubarLocked(room != null)
        if (wasIn && room == null) viewModel.mubarStop()
        // Baru masuk ruang: lagu lokal yang masih jalan dihentikan supaya tidak "tembus" ke dalam ruang.
        if (!wasIn && room != null) viewModel.mubarPause()
        wasIn = room != null
    }

    LaunchedEffect(Unit) {
        mgr.ended.collect { why ->
            val st = currentStrings()
            NexNotifier.info(
                when (why) {
                    "host_left", "host_gone" -> st.mubarEndedHost
                    "timeout" -> st.mubarEndedTimeout
                    "kicked" -> st.mubarEndedKicked
                    else -> st.mubarEndedGeneric
                },
                st.mubarTitle
            )
        }
    }

    // Lagu / status berubah di server: semua anggota langsung mengikuti (putar di posisi bersama, atau tahan saat dijeda).
    val trackId = room?.track?.id
    val startedAt = room?.startedAt ?: 0L
    val paused = room?.paused ?: false
    val posMs = room?.posMs ?: 0L
    LaunchedEffect(trackId, startedAt, paused) {
        val r = mgr.room.value ?: return@LaunchedEffect
        val t = r.track ?: return@LaunchedEffect
        if (r.paused) {
            viewModel.mubarHoldAt(t.toTrack(), r.posMs)
        } else {
            val elapsed = (mgr.serverNowMs() - r.startedAt).coerceAtLeast(0L)
            if (elapsed < t.durationSec * 1000L) viewModel.playTrack(t.toTrack(), startPositionMs = elapsed, fromMubar = true)
        }
    }

    // Lagu dihentikan / antrean habis: semua anggota ikut berhenti.
    var hadTrack by remember { mutableStateOf(false) }
    LaunchedEffect(trackId, room != null) {
        if (trackId != null) hadTrack = true
        else if (hadTrack && room != null) { hadTrack = false; viewModel.mubarPause() }
        if (room == null) hadTrack = false
    }

    // Koreksi selisih posisi tiap beberapa detik (jaringan lambat, buffering, terputus lalu tersambung lagi).
    LaunchedEffect(Unit) {
        while (true) {
            delay(4_000L)
            val r = mgr.room.value ?: continue
            val t = r.track ?: continue
            if (r.paused) {
                if (viewModel.isPlaying.value) viewModel.mubarPause()
                continue
            }
            val expected = mgr.serverNowMs() - r.startedAt
            if (expected < 0 || expected >= t.durationSec * 1000L) continue
            val cur = viewModel.currentTrack.value
            if (cur?.id != t.id) {
                viewModel.playTrack(t.toTrack(), startPositionMs = expected, fromMubar = true)
            } else if (viewModel.isPlaying.value && abs(viewModel.playbackPosition.value - expected) > 3_500L) {
                viewModel.mubarSeek(expected)
            }
        }
    }

    MubarBlockedBubble()

    // Pemberitahuan anggota: gabung, keluar, jadi host baru.
    LaunchedEffect(Unit) {
        mgr.events.collect { e ->
            val st = currentStrings()
            when (e.kind) {
                "joined" -> NexNotifier.success(st.mubarMemberJoined(e.display), st.mubarTitle)
                "left" -> NexNotifier.info(st.mubarMemberLeft(e.display), st.mubarTitle)
                "host_me" -> NexNotifier.success(tr("Kamu sekarang host ruang ini", "You are now the host of this room"), st.mubarTitle)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareChoiceSheet(onShareLink: () -> Unit, onDismiss: () -> Unit, onFriend: (() -> Unit)? = null, onTogether: (() -> Unit)? = null) {
    val colors = NexrifyAppTheme.colors
    NexModalSheet(onDismissRequest = onDismiss, containerColor = colors.background, dragHandle = { MubarHandle() }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text(S.mubarShareTitle, style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
            Spacer(Modifier.height(12.dp))
            if (onTogether != null) {
                ChoiceRow(NexIcons.Group, S.mubarShareTogether, S.mubarShareTogetherSub, onTogether)
                Spacer(Modifier.height(8.dp))
            }
            ChoiceRow(NexIcons.Share, S.mubarShareLink, S.mubarShareLinkSub, onShareLink)
            if (onFriend != null) {
                Spacer(Modifier.height(8.dp))
                ChoiceRow(NexIcons.Send, S.dmShareToFriend, S.dmShareToFriendSub, onFriend)
            }
        }
    }
}

@Composable
private fun ChoiceRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(colors.card).border(1.dp, colors.border, shape).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(colors.textPrimary.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Text(sub, fontSize = 12.sp, color = colors.textMuted, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun MubarHandle() {
    val colors = NexrifyAppTheme.colors
    Box(Modifier.padding(vertical = 10.dp).width(36.dp).height(4.dp).clip(CircleShape).background(colors.border))
}


/* ---------------- pemilih lagu ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MubarPickerSheet(viewModel: MusicViewModel, onDismiss: () -> Unit, onPick: (Track) -> Unit) {
    val colors = NexrifyAppTheme.colors
    val primaryResults by viewModel.searchResults.collectAsState()
    val otherResults by viewModel.searchOthers.collectAsState()
    // Pemilih Mubar menampilkan semuanya, tapi sudah berurutan: versi terbaik dulu, versi lain di bawahnya.
    val results = remember(primaryResults, otherResults) { primaryResults + otherResults }
    var query by remember { mutableStateOf("") }
    NexModalSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.background,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { MubarHandle() }
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f).imePadding().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().nexGlass(RoundedCornerShape(22.dp), GlassLevel.Thin).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(NexIcons.Search, null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query, onValueChange = { query = it.take(100) }, singleLine = true,
                    textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp), cursorBrush = SolidColor(colors.textPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) viewModel.search(query.trim()) }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner -> Box { if (query.isEmpty()) Text(S.mubarSearchHint, color = colors.textMuted.copy(alpha = 0.7f), fontSize = 14.sp); inner() } }
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(results, key = { it.id }) { t ->
                    TrackItem(track = t, isPlaying = false, onClick = { onPick(t) }, onFavoriteClick = {})
                }
            }
        }
    }
}


/**
 * Pil mengambang "Kembali ke Musik Bareng": muncul otomatis selama kita masih berada di ruangan
 * (dan lembarnya sedang tertutup) supaya tidak lupa sedang di mubar. Sekali ketuk membuka ruangan.
 */
@Composable
fun MubarReturnPill(modifier: Modifier = Modifier) {
    val mgr = remember { MubarManager.getInstance() }
    val room by mgr.room.collectAsState()
    val open by mgr.sheetOpen.collectAsState()
    val r = room
    if (r == null || open) return
    val colors = NexrifyAppTheme.colors
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.accent.copy(alpha = 0.7f), shape)
            .clickable { mgr.openSheet() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(colors.accent))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                S.mubarBackToRoom,
                style = Typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary
            )
            Text(S.mubarBackSub(r.members.size), style = Typography.labelSmall, color = colors.textMuted)
        }
    }
}


/** Pemicu gelembung "tidak bisa memutar lagu selama di dalam ruang". Dipanggil dari pemutar saat lagu diblokir. */
object MubarBubble {
    val events = kotlinx.coroutines.flow.MutableSharedFlow<Long>(extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    fun show() { events.tryEmit(System.nanoTime()) }
}

/** Gelembung yang meluncur dari kiri ke kanan di atas layar, lalu hilang sendiri. Tidak menangkap sentuhan. */
@Composable
private fun MubarBlockedBubble() {
    val colors = NexrifyAppTheme.colors
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    var bubbleW by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        MubarBubble.events.collect {
            visible = true
            progress.snapTo(0f)
            // Melambat di tengah supaya teksnya sempat terbaca.
            progress.animateTo(1f, androidx.compose.animation.core.tween(4200, easing = androidx.compose.animation.core.CubicBezierEasing(0.3f, 0.35f, 0.7f, 0.65f)))
            visible = false
        }
    }
    if (!visible) return
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = constraints.maxWidth
        val p = progress.value
        val x = ((-bubbleW) + (screenW + bubbleW) * p).toInt()
        val a = minOf(1f, p / 0.08f, (1f - p) / 0.08f).coerceIn(0f, 1f)
        androidx.compose.foundation.layout.Row(
            Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 14.dp)
                .offset { androidx.compose.ui.unit.IntOffset(x, 0) }
                .graphicsLayer { alpha = a }
                .onSizeChanged { bubbleW = it.width }
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xE61C1C1E))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(NexIcons.Headphones, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(currentStrings().mubarCantPlay, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(2.dp))
                Text(currentStrings().mubarCantPlayHint, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
            }
        }
    }
}
